package nl.nbroers.reageren.ui

import android.graphics.BlurMaskFilter
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.res.ResourcesCompat
import nl.nbroers.reageren.R

/**
 * The Painted style for the phone. Colours and shadows: design-language/system/project/tokens.json; the look of the
 * parts: docs/design/painted.css. Change a colour there first.
 */
data class Palette(
    val evening: Boolean, val paint: Color, val paintLight: Color, val paintDeep: Color, val accent: Color, val number: Color,
    val page: Color, val tileTop: Color, val tileBottom: Color, val well: Color, val ink: Color, val muted: Color, val line: Color,
    val border: Color, val edge: Color, val buttonTop: Color, val buttonBottom: Color, val buttonSide: Color, val late: Color,
    val bar: Color, val veil: Color, val tileShade: Color,
) {
    val onPaint = Color.White
    val ah = Color(0xFF00ADE6); val ahLight = Color(0xFF4FD0F8); val ahDark = Color(0xFF0093C6); val onAh = Color(0xFF001B26)
    val dockTop = Color(0xFF33343C); val dockBottom = Color(0xFF121217); val onDock = Color.White; val backdrop = Color(0x9905070F)
}
val Day = Palette(false, Color(0xFF1746C4), Color(0xFF3D6EE6), Color(0xFF0B2670), Color(0xFF1746C4), Color(0xFF1746C4),
    Color(0xFFDFE2E6), Color.White, Color(0xFFECEEF1), Color.White, Color(0xFF0C0C10), Color(0xFF4F555E), Color(0xFFC3C8CE),
    Color(0xFFA4ABB4), Color.White, Color.White, Color(0xFFD9DCE1), Color(0xFF9AA0A8), Color(0xFFB90D12),
    Color(0xFF8F97A1), Color.Transparent, Color(0x55000000))
val Evening = Palette(true, Color(0xFFC4161C), Color(0xFFD63A2E), Color(0xFF6D070B), Color(0xFFFFB21A), Color(0xFFFFB21A),
    Color(0xFF0B0B0E), Color(0xFF24262D), Color(0xFF17181D), Color(0xFF0C0D10), Color.White, Color(0xFFB3B8C2), Color(0xFF3A3D46),
    Color(0xFF3F434D), Color(0x2EFFFFFF), Color(0xFF42454F), Color(0xFF2A2C34), Color(0xFF0B0B0E), Color(0xFFFF7468),
    Color(0xFF7B818C), Color(0xA6070B26), Color.Black)

val LocalPaint = staticCompositionLocalOf { Day }

val Words = FontFamily(Font(R.font.words_regular, FontWeight.Normal), Font(R.font.words_bold, FontWeight.Bold))
val Numbers = FontFamily(Font(R.font.numbers))
val Sentence = FontFamily(Font(R.font.sentence))

/** Text grows with the phone's font size, up to 1.3. */
@Composable
fun PaintedTheme(evening: Boolean, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalPaint provides if (evening) Evening else Day, LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f)), content = content)
}

// ---------- Text ----------
fun textStyle(size: Float, bold: Boolean, color: Color, family: FontFamily = Words, line: Float = 1.3f) = TextStyle(
    color = color, fontSize = size.sp, fontFamily = family, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, lineHeight = (size * line).sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None), platformStyle = PlatformTextStyle(includeFontPadding = false), fontFeatureSettings = "tnum",
)

@Composable
fun Txt(text: String, modifier: Modifier = Modifier, size: Float = 16f, bold: Boolean = false, color: Color = LocalPaint.current.ink, strike: Boolean = false, underline: Boolean = false, align: TextAlign = TextAlign.Start, maxLines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, textStyle(size, bold, color).copy(textAlign = align, textDecoration = if (strike) TextDecoration.LineThrough else if (underline) TextDecoration.Underline else null), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

@Composable
fun Note(text: String, modifier: Modifier = Modifier, size: Float = 15.2f, align: TextAlign = TextAlign.Start) = Txt(text, modifier, size, color = LocalPaint.current.muted, align = align)

@Composable
fun TileTitle(text: String, modifier: Modifier = Modifier) = Txt(text, modifier.semantics { heading() }, 17.4f, true)

/** "16:35 leave home" */
@Composable
fun BigNumber(text: String, unit: String = "", size: Float = 58f, modifier: Modifier = Modifier, color: Color = LocalPaint.current.number, unitSize: Float = 17f, unitBold: Boolean = false, unitColor: Color = LocalPaint.current.muted) =
    BasicText(buildAnnotatedString {
        append(text)
        if (unit.isNotEmpty()) withStyle(SpanStyle(unitColor, unitSize.sp, fontFamily = Words, fontWeight = if (unitBold) FontWeight.Bold else FontWeight.Normal, letterSpacing = 0.sp)) { append(" $unit") }
    }, modifier.layout { m, c ->
        // One line takes 0.95 of the letter size, like in the design; Android keeps more room above and below
        val t = m.measure(c); val full = size.sp.toPx()
        val h = if (t.height < full * 1.6f) minOf(t.height, (full * 0.95f).toInt()) else t.height
        layout(t.width, h) { t.place(0, (h - t.height) / 2) }
    }, textStyle(size, false, color, Numbers, 0.95f).copy(letterSpacing = (-0.01).em))

// ---------- Drawing ----------
private val shadowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

/** CSS box-shadow: 0 [dy] [blur] [spread] [color]. */
internal fun DrawScope.boxShadow(radius: Dp, dy: Dp, blur: Dp, color: Color, spread: Dp = 0.dp) = drawIntoCanvas {
    val s = spread.toPx(); val y = dy.toPx(); val r = (radius.toPx() + s).coerceAtLeast(0f)
    shadowPaint.color = color.toArgb()
    shadowPaint.maskFilter = if (blur > 0.dp) BlurMaskFilter(blur.toPx() * 0.866f, BlurMaskFilter.Blur.NORMAL) else null
    it.nativeCanvas.drawRoundRect(-s, y - s, size.width + s, size.height + y + s, r, r, shadowPaint)
}

/** A filled shape with a light line on top and a border, as every Painted part has. */
internal fun DrawScope.plate(radius: Dp, fill: Brush, border: Color?, edge: Color?) {
    val r = CornerRadius(radius.toPx()); val one = 1.dp.toPx()
    drawRoundRect(fill, cornerRadius = r)
    if (edge != null) {
        val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, r)) }
        clipPath(shape) { drawRoundRect(edge, Offset(0f, one), Size(size.width, size.height + 10 * one), r, Stroke(one * 2)) }
    }
    if (border != null) drawRoundRect(border, Offset(one / 2, one / 2), Size(size.width - one, size.height - one), CornerRadius(radius.toPx() - one / 2), Stroke(one))
}

/** linear-gradient(160deg, light, ah 45%, dark) */
private fun ahBrush(p: Palette, size: Size): Brush {
    val sin = 0.342f; val cos = 0.94f; val half = (size.width * sin + size.height * cos) / 2; val c = Offset(size.width / 2, size.height / 2)
    return Brush.linearGradient(0f to p.ahLight, 0.45f to p.ah, 1f to p.ahDark, start = c - Offset(sin, cos) * half, end = c + Offset(sin, cos) * half)
}
fun paintBrush(p: Palette) = Brush.verticalGradient(listOf(p.paintLight, p.paint))
internal fun buttonBrush(p: Palette) = Brush.verticalGradient(listOf(p.buttonTop, p.buttonBottom))

fun Modifier.tile(p: Palette, ah: Boolean = false, radius: Dp = 10.dp, chosen: Boolean = false) = drawBehind {
    boxShadow(radius, 14.dp, 24.dp, p.tileShade, (-12).dp)
    boxShadow(radius, 2.dp, 3.dp, Color(0x33000000))
    if (ah) plate(radius, ahBrush(p, size), Color(0xFF007BA6), Color(0x80FFFFFF)) else plate(radius, Brush.verticalGradient(listOf(p.tileTop, p.tileBottom)), p.border, p.edge)
    if (chosen) 3.dp.toPx().let { drawRoundRect(p.accent, Offset(it / 2, it / 2), Size(size.width - it, size.height - it), CornerRadius(radius.toPx() - it / 2), Stroke(it)) }
}

private val parsed = HashMap<String, Path>()
/** An icon from its SVG path on a 24 x 24 field. [stroke] = 0 fills it. */
@Composable
fun PathIcon(d: String, color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp, stroke: Float = 2.6f) = Canvas(modifier.size(size)) {
    val path = parsed.getOrPut(d) { PathParser().parsePathString(d).toPath() }
    scale(this.size.width / 24f, Offset.Zero) { if (stroke > 0) drawPath(path, color, style = Stroke(stroke, join = StrokeJoin.Round)) else drawPath(path, color) }
}
object Icons {
    const val TODAY = "M4 11l8-7 8 7v9h-5v-6H9v6H4z"
    const val PLANNER = "M4 6h16v14H4zM4 10.5h16M8 3v5M16 3v5"
    const val DATA = "M5 20v-8M12 20V5M19 20v-11"
    const val HANGER = "M9.5 7.5a2.5 2.5 0 1 1 3.4 2.3c-.6.3-.9.7-.9 1.4M12 11.2L3.5 17.5v1.5h17v-1.5z"
    const val STOCK = "M4 8l8-4 8 4v9l-8 4-8-4zM4 8l8 4 8-4M12 12v9"
    const val MONEY = "M12 3.5a8.5 8.5 0 1 1 0 17a8.5 8.5 0 0 1 0-17zM15.5 8.6a4.4 4.4 0 1 0 0 6.8M7 10.8h5.5M7 13.2h5.5"
    const val LIST = "M9 6h11M9 12h11M9 18h11M4 6h1M4 12h1M4 18h1"
    const val SEASON = "M4 5h7v7H4zM13 5h7v7h-7zM4 14h7v5H4zM13 14h7v5h-7z"
    const val MORE = "M5 11h2v2H5zM11 11h2v2h-2zM17 11h2v2h-2z"
    const val RIGHT = "M9 6l6 6-6 6"; const val LEFT = "M15 6l-6 6 6 6"; const val DOWN = "M6 9l6 6 6-6"; const val UP = "M6 15l6-6 6 6"
    const val GEAR = "M19.14 12.94c.04-.3.06-.61.06-.94s-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96a7 7 0 0 0-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.47.47 0 0 0-.47.41l-.36 2.54a7.4 7.4 0 0 0-1.62.94l-2.39-.96a.48.48 0 0 0-.59.22L2.74 8.87a.47.47 0 0 0 .12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54a7 7 0 0 0 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.48.48 0 0 0-.12-.61l-2.01-1.58zM12 15.6a3.6 3.6 0 1 1 0-7.2 3.6 3.6 0 0 1 0 7.2z"
    const val CHECK = "M5.5 12.5l4.3 4.3 8.7-9"
}

// ---------- Painting with the title ----------
enum class Art(@DrawableRes val image: Int, val glow: Color, val ink: Color = Color.White, val veil: Boolean = true, val dim: Color = Color.Transparent) {
    CLOUDS(R.drawable.clouds, Color(0xCC06286B)), FIELD(R.drawable.field, Color(0xD0FFF7CF), Color(0xFF1A2410)), WATER(R.drawable.water, Color(0xFF020D14), veil = false),
    SHADE(R.drawable.shade, Color(0xE015352F)), SEA(R.drawable.sea, Color(0xD904283F)), MARKET(R.drawable.market, Color(0xE60A2A1E), dim = Color(0x590A2A1E)),
}

/** A whole screen: the painting on top, the tiles over its lower edge. Scrolls as one. [menu]: the button top left, above the title. */
@Composable
fun Page(title: String, sentence: String, art: Art, height: Dp = 188.dp, corner: @Composable () -> Unit = {}, menu: (@Composable () -> Unit)? = null, scroll: androidx.compose.foundation.ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPaint.current
    val top = max(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp)
    val row = if (menu == null) 0.dp else 54.dp
    val all = height + top - 40.dp + row
    Box(Modifier.fillMaxSize().drawBehind { drawRect(p.page) }.verticalScroll(scroll)) {
        Box(Modifier.fillMaxWidth().height(all).clip(RectangleShape)) {
            Image(painterResource(art.image), null, Modifier.fillMaxSize(), Alignment.TopCenter, ContentScale.Crop)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.horizontalGradient(listOf(art.dim, Color.Transparent))) })
            if (art.veil && p.veil.alpha > 0) Box(Modifier.fillMaxSize().drawBehind { drawRect(p.veil) })
            Image(painterResource(R.drawable.walker), null, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 19.dp).size(128.dp, 66.dp), colorFilter = ColorFilter.tint(Color(0x38000000)))
            Image(painterResource(R.drawable.walker), null, Modifier.align(Alignment.BottomEnd).padding(end = 26.dp, bottom = 23.dp).size(128.dp, 66.dp))
            if (menu != null) Box(Modifier.padding(start = 16.dp, top = top)) { menu() }
            Column(Modifier.padding(start = 18.dp, top = top + row)) {
                Letters(title, art)
                val glow = with(LocalDensity.current) { Shadow(art.glow, Offset(0f, 3.dp.toPx()), 9.dp.toPx()) }
                val size = if (height > 190.dp) 23f else 21f
                BasicText(sentence, Modifier.padding(top = 10.dp).widthIn(max = if (height > 190.dp) 250.dp else 220.dp), textStyle(size, false, art.ink, Sentence, 1.12f).copy(shadow = glow), overflow = TextOverflow.Ellipsis, maxLines = 3)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = top, end = 16.dp)) { corner() }
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = all - 26.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

/** The title in painted capitals: every letter gets 31 dp, so the width of the word decides how far it is squeezed. */
@Composable
private fun Letters(title: String, art: Art) {
    val context = LocalContext.current
    val face = remember { ResourcesCompat.getFont(context, R.font.title) ?: Typeface.SERIF }
    val text = title.uppercase()
    Canvas(Modifier.size((31 * text.length).dp, 48.dp).semantics { contentDescription = title; heading() }) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 62.dp.toPx(); color = art.ink.toArgb() }
        paint.textScaleX = size.width / paint.measureText(text)
        drawIntoCanvas {
            for ((dy, blur) in listOf(3.dp to 9.dp, 0.dp to 2.dp)) { paint.setShadowLayer(blur.toPx(), 0f, dy.toPx(), art.glow.toArgb()); it.nativeCanvas.drawText(text, 0f, 46.dp.toPx(), paint) }
        }
    }
}

// ---------- Tiles and rows ----------
@Composable
fun Tile(modifier: Modifier = Modifier, ah: Boolean = false, chosen: Boolean = false, onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(18.dp, 16.dp), content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPaint.current
    val colours = if (ah) p.copy(ink = p.onAh, muted = p.onAh, number = p.onAh, accent = p.onAh, line = Color(0x40001B26)) else p
    CompositionLocalProvider(LocalPaint provides colours) {
        Column(modifier.fillMaxWidth().tile(p, ah, chosen = chosen).then(if (onClick == null) Modifier else Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick)).padding(padding), content = content)
    }
}

@Composable
fun Line() { val p = LocalPaint.current; Box(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(p.line) }) }

@Composable
fun TickRow(name: String, sub: String, late: Boolean, done: Boolean, onToggle: (Boolean) -> Unit) {
    val p = LocalPaint.current
    Line()
    Row(Modifier.fillMaxWidth().toggleable(done, role = Role.Checkbox, onValueChange = onToggle).heightIn(min = 62.dp).padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(27.dp)) {
            val r = size.width / 2; val w = 2.dp.toPx()
            if (done) drawCircle(paintBrush(p), r) else { drawCircle(p.well, r); drawCircle(Color(0x18000000), r - w, Offset(r, r + w * 0.6f), style = Stroke(w)) }
            drawCircle(if (done) p.paintDeep else p.border, r - w / 2, style = Stroke(w))
            if (done) scale(20f / 27f) { scale(size.width / 24f, Offset.Zero) { drawPath(parsed.getOrPut(Icons.CHECK) { PathParser().parsePathString(Icons.CHECK).toPath() }, Color.White, style = Stroke(3.4f)) } }
        }
        Column(Modifier.weight(1f)) {
            Txt(name, bold = !done, color = if (done) p.muted else p.ink, strike = done)
            if (sub.isNotEmpty()) Txt(sub, size = 15f, bold = late && !done, color = if (late && !done) p.late else p.muted)
        }
    }
}

/** Two texts with a value on the right. */
@Composable
fun ValueRow(name: String, sub: String, value: String, modifier: Modifier = Modifier, bold: Boolean = false, valueColor: Color = LocalPaint.current.ink, extra: String = "", boldValue: Boolean = true) {
    Line()
    Row(modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(name, bold = bold)
            if (sub.isNotEmpty()) Note(sub, size = 15f)
            if (extra.isNotEmpty()) Txt(extra, size = 15f, bold = true, color = LocalPaint.current.accent)
        }
        Txt(value, bold = boldValue, color = valueColor)
    }
}

// ---------- Buttons and fields ----------
@Composable
fun PaintButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, height: Dp = 44.dp, size: Float = 14.7f, enabled: Boolean = true, label: String? = null, selected: Boolean? = null, padding: Dp = 14.dp, icon: (@Composable (Color) -> Unit)? = null, onClick: () -> Unit) {
    val p = LocalPaint.current.let { if (it.evening) Evening else Day }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val color = if (main) p.onPaint else p.ink
    val act = if (selected == null) Modifier.clickable(source, null, enabled, role = Role.Button, onClick = onClick) else Modifier.selectable(selected, source, null, enabled, Role.RadioButton, onClick)
    Box(
        modifier.then(act).then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }).alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer { translationY = if (pressed) 2.dp.toPx() else 0f }
            .drawBehind {
                boxShadow(7.dp, if (pressed) 1.dp else 3.dp, 0.dp, if (main) p.paintDeep else p.buttonSide)
                plate(7.dp, if (main) paintBrush(p) else buttonBrush(p), if (main) p.paintDeep else p.border, if (main) Color(0x66FFFFFF) else p.edge)
            }.heightIn(min = height).padding(horizontal = padding), Alignment.Center,
    ) { if (icon != null) icon(color) else Txt(text, size = size, bold = true, color = color, align = TextAlign.Center) }
}

@Composable
fun IconButton(icon: String, label: String, enabled: Boolean = true, stroke: Float = 2.6f, onClick: () -> Unit) =
    PaintButton("", Modifier.size(44.dp), enabled = enabled, label = label, padding = 0.dp, icon = { PathIcon(icon, it, stroke = stroke) }, onClick = onClick)

@Composable
fun TextButton(text: String, modifier: Modifier = Modifier, color: Color = LocalPaint.current.muted, bold: Boolean = false, onClick: () -> Unit) =
    Box(modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick), Alignment.CenterStart) { Txt(text, size = if (bold) 16f else 15.2f, color = color, bold = bold, underline = true) }

/** Buttons of which one is on. */
@Composable
fun Segments(options: List<String>, selected: Int?, modifier: Modifier = Modifier, height: Dp = 44.dp, size: Float = 16f, enabled: (Int) -> Boolean = { true }, label: (Int) -> String? = { null }, onSelect: (Int) -> Unit) =
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 3.dp), Arrangement.spacedBy(7.dp)) {
        options.forEachIndexed { i, o -> PaintButton(o, Modifier.weight(1f).fillMaxHeight(), i == selected, height, size, enabled(i), label(i), i == selected, 4.dp) { onSelect(i) } }
    }

@Composable
fun PaintField(value: String, onChange: (String) -> Unit, hint: String, label: String, modifier: Modifier = Modifier, height: Dp = 50.dp, password: Boolean = false, lines: Int = 1, type: KeyboardType = KeyboardType.Text, onDone: (() -> Unit)? = null) {
    val p = LocalPaint.current
    BasicTextField(
        value, onChange, modifier.semantics { contentDescription = label }, singleLine = lines == 1, minLines = lines, textStyle = textStyle(16f, false, p.ink, line = 1.35f), cursorBrush = SolidColor(p.accent),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(if (password) KeyboardCapitalization.None else KeyboardCapitalization.Sentences, keyboardType = if (password) KeyboardType.Password else type, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    ) { inner ->
        Box(Modifier.drawBehind { plate(7.dp, SolidColor(p.well), p.border, Color(0x1F000000)) }.heightIn(min = height).padding(horizontal = 12.dp, vertical = if (lines > 1) 11.dp else 0.dp), if (lines > 1) Alignment.TopStart else Alignment.CenterStart) {
            if (value.isEmpty()) Txt(hint, color = p.muted, maxLines = 1)
            inner()
        }
    }
}

// ---------- Bar at the bottom and pop-up ----------
@Composable
fun DockArea(content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPaint.current
    Column(Modifier.fillMaxWidth().drawBehind {
        boxShadow(0.dp, (-6).dp, 18.dp, Color(0x55000000))
        drawRect(Brush.verticalGradient(listOf(p.dockTop, p.dockBottom)))
        drawRect(Color(0x55FFFFFF), size = Size(size.width, 1.dp.toPx()))
    }.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(14.dp, 12.dp, 14.dp, 14.dp), content = content)
}

/** The tabs of one space, each a name and an icon. */
@Composable
fun Dock(tabs: List<Pair<String, String>>, selected: Int, onSelect: (Int) -> Unit) {
    val p = LocalPaint.current
    // With more than three, the name goes under the icon
    val stacked = tabs.size > 3
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        tabs.forEachIndexed { i, (name, icon) ->
            val on = i == selected
            val inside = @Composable {
                PathIcon(icon, p.onDock, stroke = 2.2f)
                Txt(name, bold = true, size = if (stacked) 14f else 16f, color = p.onDock, maxLines = 1)
            }
            Box(Modifier.weight(1f).fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(i) }
                .drawBehind { if (on) { boxShadow(10.dp, 2.dp, 5.dp, Color.Black); plate(10.dp, paintBrush(p), null, Color(0x66FFFFFF)) } }
                .heightIn(min = 48.dp), Alignment.Center) {
                if (stacked) Column(Modifier.padding(vertical = 5.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) { inside() }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { inside() }
            }
        }
    }
}

/** A pop-up at the bottom, over everything. The caller handles the back key. */
@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPaint.current
    Box(Modifier.fillMaxSize().drawBehind { drawRect(p.backdrop) }.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose)
        .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime)).padding(12.dp), Alignment.BottomCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().tile(p).clickable(remember { MutableInteractionSource() }, null) { }.semantics { paneTitle = title }) {
            Row(Modifier.fillMaxWidth().padding(18.dp, 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Txt(title, Modifier.weight(1f).semantics { heading() }, 18.4f, true, maxLines = 3)
                PaintButton("Close", onClick = onClose)
            }
            Line()
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp, 16.dp, 18.dp, 20.dp), content = content)
        }
    }
}
