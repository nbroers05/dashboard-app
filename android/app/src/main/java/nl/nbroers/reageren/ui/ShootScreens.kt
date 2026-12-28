package nl.nbroers.reageren.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.nbroers.reageren.*
import java.io.File

/** Shoot item, over the whole screen: pick the kind, take the photos, look at them and send. */
@Composable
fun ShootFlow(flow: Flow, data: AppData, state: AppState, act: Actions, scope: CoroutineScope) {
    val ui = state.shop
    fun leave() { ui.flow = when (flow) {
        is Flow.Shoot -> if (flow.draft.shots.isEmpty()) { flow.draft.dir.deleteRecursively(); null } else Flow.Review(flow.draft)
        else -> null
    } }
    BackHandler { leave() }
    key(flow) {
        when (flow) {
            is Flow.Pick -> PickKind(flow, state, act, ::leave)
            is Flow.Shoot -> ShootScreen(flow, act, { ui.sendError = null; ui.flow = Flow.Review(flow.draft) }, ::leave)
            is Flow.Review -> ReviewScreen(flow.draft, state, act, scope, ::leave)
        }
    }
}

// ---------- Choose the kind ----------
@Composable
private fun PickKind(flow: Flow.Pick, state: AppState, act: Actions, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f)) {
        Page("Shoot", if (flow.reshootFor == null) "What is it?" else "New photos. What is it?", Art.MARKET, corner = { PaintButton("Back", onClick = onBack) }) {
            Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
                Note("The camera takes you past the photos that sell best for this kind of item.", Modifier.padding(bottom = 12.dp))
                ItemKind.entries.forEach { kind ->
                    Line()
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { state.shop.flow = Flow.Shoot(act.shop.newDraft(kind, flow.reshootFor)) }.heightIn(min = 62.dp).padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Txt(kind.label, bold = true); Note(kind.shots.joinToString(", "), size = 15f) }
                        PathIcon(Icons.RIGHT, LocalPaint.current.ink)
                    }
                }
            }
        }
    }
    DockArea { PaintButton("Cancel", Modifier.padding(bottom = 3.dp).fillMaxWidth(), height = 48.dp, size = 16f, onClick = onBack) }
}

// ---------- Camera ----------
private val Outline = Color(0xFFBFE6FA)
private val Over = Color(0xD9121217)
private val Good = Color(0xFF1B7F5D)
private val Wrong = Color(0xFFB90D12)

@Composable
private fun ShootScreen(flow: Flow.Shoot, act: Actions, onReview: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaint.current
    val draft = flow.draft
    val scope = rememberCoroutineScope()
    val plan = draft.kind.shots
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var asked by rememberSaveable { mutableLongStateOf(0L) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        granted = yes
        // Android doesn't show the question any more after two times No: then only its own page helps
        if (!yes && System.currentTimeMillis() - asked < 400) act.appInfo()
    }
    fun ask() { asked = System.currentTimeMillis(); ask.launch(Manifest.permission.CAMERA) }
    LaunchedEffect(Unit) { if (!granted && asked == 0L) ask() }
    LifecycleResumeEffect(Unit) { granted = allowed(); onPauseOrDispose { } }

    var taken by remember { mutableStateOf(draft.shots.map { it.label }.toSet()) }
    var busy by remember { mutableStateOf(false) }
    var warn by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf(draft.shots.lastOrNull()?.let { Photos.thumb(it.file, 160) }) }
    var light by remember { mutableDoubleStateOf(128.0) }
    val level by rememberLevel()
    val make = LocalCamera.current
    val camera = remember { make(context) }

    val index = flow.index
    val shot = plan.getOrNull(index) ?: EXTRA
    /** The next shot that isn't taken yet, first further on in the list. */
    fun next(from: Int) = (from until plan.size).firstOrNull { plan[it] !in taken } ?: plan.indices.firstOrNull { plan[it] !in taken } ?: plan.size

    fun shoot() {
        if (!granted || busy) return
        busy = true; warn = null
        scope.launch {
            val raw = File(context.cacheDir, "raw-${System.currentTimeMillis()}.jpg")
            try {
                camera.take(raw)
                val out = draft.nextFile()
                val (blurry, dark) = withContext(Dispatchers.IO) { Photos.process(raw, out) }
                draft.add(Shot(shot, out, blurry, dark))
                taken = draft.shots.map { it.label }.toSet()
                last = withContext(Dispatchers.IO) { Photos.thumb(out, 160) }
                if (blurry || dark) warn = (if (blurry) "This one looks blurry." else "This one is quite dark.") + " Take it again, or go on."
                else if (shot != EXTRA) {
                    val to = next(index + 1)
                    if (to >= plan.size && taken.containsAll(plan.filter { it != "Flaws" })) onReview() else flow.index = to
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { warn = "The photo failed. Try it again."
            } finally { raw.delete(); busy = false }
        }
    }

    Column(Modifier.fillMaxSize().background(p.dockBottom).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Txt(draft.kind.label, Modifier.weight(1f).semantics { heading() }, 18.4f, true, p.onDock)
            PaintButton("Close", onClick = onClose)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (granted) {
                camera.Finder(Modifier.fillMaxSize(), { light = it }, { warn = it })
                Guides(draft.kind, shot)
                Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    if (draft.kind.fromAbove(shot)) Pill(if (level) "Level" else "Hold it flat", if (level) Good else Over)
                    Pill(if (light < 70) "Too dark" else "Light is good", if (light < 70) Wrong else Over)
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    warn?.let { Pill(it, Wrong, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) }
                    Pill((if (index < plan.size) "Shot ${index + 1} of ${plan.size}: " else "Extra: ") + draft.kind.hint(shot), Over, Modifier.fillMaxWidth())
                }
            } else Column(Modifier.align(Alignment.Center).padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                Txt("Taking photos needs the camera. It's only used here.", color = p.onDock, align = TextAlign.Center)
                PaintButton("Allow the camera", main = true, onClick = ::ask)
            }
        }
        DockArea {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 14.dp), Arrangement.spacedBy(7.dp)) {
                (plan + EXTRA).forEachIndexed { i, name ->
                    val done = i < plan.size && name in taken
                    PaintButton(name, main = i == index, size = 15f, padding = 12.dp, selected = i == index, label = if (done) "$name, taken" else name,
                        icon = { c -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { if (done) PathIcon(Icons.CHECK, c, size = 16.dp, stroke = 3.4f); Txt(name, size = 15f, bold = true, color = c) } }) { warn = null; flow.index = i }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    last?.let { Image(it.asImageBitmap(), "Look at the photos", Modifier.size(56.dp).clip(RoundedCornerShape(7.dp)).clickable(role = Role.Button, onClick = onReview), contentScale = ContentScale.Crop) }
                }
                Canvas(Modifier.size(76.dp).clickable(enabled = granted && !busy, role = Role.Button, onClick = ::shoot).semantics { contentDescription = "Take the photo" }) {
                    val r = size.width / 2
                    drawCircle(p.onDock, r - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
                    if (busy || !granted) drawCircle(p.muted, r - 8.dp.toPx()) else drawCircle(paintBrush(p), r - 8.dp.toPx())
                }
                Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (index < plan.size) PaintButton(if (shot in taken) "Next" else "Skip") { warn = null; flow.index = next(index + 1).let { if (it == index) plan.size else it } }
                    PaintButton("Done", main = taken.isNotEmpty(), enabled = taken.isNotEmpty(), onClick = onReview)
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, back: Color, modifier: Modifier = Modifier) = Txt(text, modifier.background(back, RoundedCornerShape(7.dp)).padding(10.dp, 7.dp), 15f, true, Color.White)

/** Thirds and the outline of the garment, or a square for close-ups. */
@Composable
private fun BoxScope.Guides(kind: ItemKind, shot: String) = Canvas(Modifier.matchParentSize()) {
    val w = size.width; val h = size.height
    for (i in 1..2) {
        drawLine(Color(0x33FFFFFF), Offset(w * i / 3, 0f), Offset(w * i / 3, h), 1f)
        drawLine(Color(0x33FFFFFF), Offset(0f, h * i / 3), Offset(w, h * i / 3), 1f)
    }
    val dash = Stroke(5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(28f, 20f)))
    if (kind.closeUp(shot)) {
        val s = minOf(w, h) * 0.6f
        return@Canvas drawRoundRect(Outline, Offset((w - s) / 2, (h - s) / 2), Size(s, s), CornerRadius(20f), dash)
    }
    val above = shot == "Top" || shot == "Sole"
    // The outline in a box from 0 to 1, in the middle
    val points: List<Pair<Float, Float>> = when (kind.outline) {
        "top" -> listOf(.35f to 0f, .5f to .08f, .65f to 0f, .88f to .1f, 1f to .38f, .86f to .43f, .8f to .27f, .8f to 1f, .2f to 1f, .2f to .27f, .14f to .43f, 0f to .38f, .12f to .1f)
        "trousers" -> listOf(.2f to 0f, .8f to 0f, .86f to 1f, .58f to 1f, .5f to .3f, .42f to 1f, .14f to 1f)
        "shoes" -> if (above) listOf(.15f to .05f, .4f to .05f, .43f to .95f, .12f to .95f) else listOf(0f to .7f, .05f to .35f, .35f to .3f, .55f to .5f, 1f to .62f, 1f to .9f, 0f to .9f)
        else -> listOf(.1f to .05f, .9f to .05f, .9f to .95f, .1f to .95f)
    }
    val side = kind.outline == "shoes" && !above
    val bw = if (side) w * .85f else minOf(w, h * .75f) * .8f
    val bh = if (side) bw * .5f else bw / .75f * .95f
    val left = (w - bw) / 2; val top = (h - bh) / 2
    drawPath(Path().apply { points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(left + x * bw, top + y * bh) else lineTo(left + x * bw, top + y * bh) }; close() }, Outline, style = dash)
}

// ---------- Look at the photos and send ----------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewScreen(draft: Draft, state: AppState, act: Actions, scope: CoroutineScope, onBack: () -> Unit) {
    val p = LocalPaint.current
    val ui = state.shop
    var version by remember { mutableIntStateOf(0) }   // up after every change of draft.shots
    var selected by remember { mutableStateOf<Int?>(null) }
    var size by remember { mutableStateOf(draft.size) }
    var lowest by remember { mutableStateOf(draft.minPrice) }
    var notes by remember { mutableStateOf(draft.notes) }
    var kind by remember { mutableStateOf(draft.kind) }
    val shots = remember(version) { draft.shots.toList() }
    val thumbs = remember(version) { shots.map { Photos.thumb(it.file) } }
    val busy = ui.sending != null
    val photos = if (shots.size == 1) "1 photo" else "${shots.size} photos"

    fun send() {
        if (busy || shots.isEmpty()) return
        ui.sendError = null; ui.sending = draft.folder to "Sending"
        scope.launch {
            val error = act.shop.sendDraft(draft) { done, total -> ui.sending = draft.folder to "Sending $done of $total" }
            ui.sending = null
            val here = (ui.flow as? Flow.Review)?.draft?.folder == draft.folder
            if (error == null) { if (here) ui.flow = null; state.say("Photos sent. It's listed on the next run.") } else if (here) ui.sendError = error else state.say(error)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            Page("Photos", if (shots.isEmpty()) "No photos yet." else "$photos of your item.", Art.MARKET, corner = { PaintButton("Back", onClick = onBack) }) {
                Tile {
                    TileTitle("The first one is the cover", Modifier.padding(bottom = 12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shots.chunked(3).forEachIndexed { row, three ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                three.forEachIndexed { col, s ->
                                    val i = row * 3 + col
                                    val fault = if (s.blurry) "blurry" else if (s.dark) "dark" else null
                                    Column(Modifier.weight(1f).selectable(selected == i, enabled = !busy, role = Role.Button) { selected = if (selected == i) null else i }.semantics(mergeDescendants = true) { contentDescription = "Photo ${i + 1}, ${s.label}" + (fault?.let { ", $it" } ?: "") }) {
                                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(7.dp)).background(p.well)) {
                                            thumbs.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                            Box(Modifier.fillMaxSize().drawBehind { val w = (if (selected == i) 4 else 1).dp.toPx(); drawRoundRect(if (selected == i) p.accent else p.border, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), CornerRadius(7.dp.toPx() - w / 2), Stroke(w)) })
                                            if (fault != null) Pill(fault, Wrong, Modifier.align(Alignment.TopEnd).padding(5.dp))
                                        }
                                        Note(s.label, Modifier.padding(top = 3.dp), 14f)
                                    }
                                }
                                repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    val i = selected?.takeIf { it < shots.size }
                    if (i != null) Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                        PaintButton("Take again", enabled = !busy) { ui.flow = Flow.Shoot(draft, draft.kind.shots.indexOf(shots[i].label).let { if (it < 0) draft.kind.shots.size else it }) }
                        if (i > 0) PaintButton("Make cover", enabled = !busy) { draft.shots.add(0, draft.shots.removeAt(i)); draft.save(); selected = 0; version++ }
                        PaintButton("Delete", enabled = !busy) { draft.shots.removeAt(i).file.delete(); draft.save(); selected = null; version++ }
                    } else if (shots.isNotEmpty()) Note("Tap a photo to take it again, delete it or make it the cover.", Modifier.padding(top = 12.dp))
                    PaintButton("More photos", Modifier.padding(top = 12.dp, bottom = 3.dp), enabled = !busy) { ui.flow = Flow.Shoot(draft, draft.kind.shots.size) }
                }
                Tile {
                    TileTitle("About the item", Modifier.padding(bottom = 12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        ItemKind.entries.forEach { k -> PaintButton(k.label, main = k == kind, selected = k == kind, enabled = !busy) { kind = k; draft.kind = k; draft.save() } }
                    }
                    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) { Txt("Size", Modifier.padding(bottom = 6.dp), bold = true); PaintField(size, { size = it; draft.size = it; draft.save() }, "Like M or 43", "Size", Modifier.fillMaxWidth()) }
                        Column(Modifier.weight(1f)) { Txt("Lowest price", Modifier.padding(bottom = 6.dp), bold = true); PaintField(lowest, { t -> lowest = t.filter { it.isDigit() || it == ',' || it == '.' }; draft.minPrice = lowest; draft.save() }, "In euros", "Lowest price", Modifier.fillMaxWidth(), type = KeyboardType.Decimal) }
                    }
                    Txt("Notes", Modifier.padding(top = 14.dp, bottom = 6.dp), bold = true)
                    PaintField(notes, { notes = it; draft.notes = it; draft.save() }, "Flaws, how often you wore it", "Notes", Modifier.fillMaxWidth(), 96.dp, lines = 3)
                    Note("The microphone on your keyboard types what you say.", Modifier.padding(top = 8.dp))
                }
            }
        }
        DockArea {
            ui.sendError?.let { Txt(it, Modifier.padding(start = 2.dp, end = 2.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, bold = true, color = p.onDock) }
            PaintButton(ui.sending?.second ?: "Send $photos to the PC", Modifier.padding(bottom = 3.dp).fillMaxWidth(), true, 50.dp, 16f, enabled = !busy && shots.isNotEmpty(), onClick = ::send)
        }
    }
}
