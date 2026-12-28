package nl.nbroers.reageren

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** What kind of item: decides the shot list and the outline in the camera. */
enum class ItemKind(val label: String, val shots: List<String>, val outline: String) {
    Top("Top", listOf("Front", "Back", "Brand label", "Size label", "Detail", "Flaws"), "top"),
    Jacket("Jacket", listOf("Front", "Back", "Brand label", "Size label", "Detail", "Flaws"), "top"),
    Trousers("Trousers", listOf("Front", "Back", "Brand label", "Size label", "Detail", "Flaws"), "trousers"),
    Shoes("Shoes", listOf("Side", "Other side", "Top", "Sole", "Heel", "Size label", "Flaws"), "shoes"),
    Other("Other", listOf("Front", "Back", "Label", "Detail", "Flaws"), "box");

    /** How to take this shot, shown over the camera. */
    fun hint(shot: String): String = when (shot) {
        "Front", "Back" -> "$shot, flat on the floor in daylight, whole item inside the outline"
        "Side", "Other side" -> "$shot, shoe on the floor, camera at shoe height"
        "Top" -> "From above, both shoes side by side"
        "Sole" -> "Sole up, show the wear honestly"
        "Heel" -> "From behind, both heels"
        "Brand label", "Label" -> "Close-up: the brand label fills the square, sharp"
        "Size label" -> "Close-up: the size label fills the square, readable"
        "Detail" -> "Close-up of the fabric, print or pockets"
        "Flaws" -> "Close-up of any stain, hole or wear. Nothing? Tap Skip"
        else -> "Extra photo"
    }

    /** Close-ups get a square instead of the garment outline. */
    fun closeUp(shot: String) = shot.contains("label", true) || shot == "Detail" || shot == "Flaws"
    /** Shots from above, where the phone has to be flat. */
    fun fromAbove(shot: String) = if (this == Shoes) shot == "Top" else !closeUp(shot)
}

/** One photo of an item. */
data class Shot(val label: String, val file: File, val blurry: Boolean, val dark: Boolean)
const val EXTRA = "Extra"

/**
 * An item being photographed, kept on the phone until it's sent (files/shoot/<folder>/).
 * meta.json holds the order, labels, warnings and the notes; the photos are 1.jpg, 2.jpg, ...
 */
class Draft(val dir: File) {
    val folder: String get() = dir.name
    var kind = ItemKind.Top
    var size = ""
    var minPrice = ""
    var notes = ""
    var reshootFor: String? = null
    val shots = mutableListOf<Shot>()

    fun save() {
        // Already sent or thrown away: nothing to keep
        if (!dir.isDirectory) return
        val list = JSONArray()
        shots.forEach { list.put(JSONObject().put("label", it.label).put("file", it.file.name).put("blurry", it.blurry).put("dark", it.dark)) }
        File(dir, "meta.json").replaceText(
            JSONObject().put("kind", kind.name).put("size", size).put("minPrice", minPrice).put("notes", notes).put("reshootFor", reshootFor ?: JSONObject.NULL).put("shots", list).toString())
    }

    /** The file for the next photo. */
    fun nextFile() = File(dir, "${(dir.listFiles()?.mapNotNull { it.nameWithoutExtension.toIntOrNull() }?.maxOrNull() ?: 0) + 1}.jpg")

    /** A second photo of the same shot replaces the first; a new one goes where it belongs in the list. */
    fun add(s: Shot) {
        val old = if (s.label == EXTRA) -1 else shots.indexOfFirst { it.label == s.label }
        val place = kind.shots.indexOf(s.label)
        if (old >= 0) { shots[old].file.delete(); shots[old] = s }
        else shots.add(if (place < 0) shots.size else shots.count { kind.shots.indexOf(it.label) in 0 until place }, s)
        save()
    }

    companion object {
        private fun root(context: Context) = File(context.filesDir, "shoot").apply { mkdirs() }

        fun create(context: Context, kind: ItemKind, reshootFor: String? = null): Draft {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
            return Draft(File(root(context), "${kind.name.lowercase()}-$stamp").apply { mkdirs() }).also { it.kind = kind; it.reshootFor = reshootFor; it.save() }
        }

        fun load(dir: File): Draft? = try {
            val j = JSONObject(File(dir, "meta.json").readText())
            Draft(dir).apply {
                kind = runCatching { ItemKind.valueOf(j.optString("kind")) }.getOrDefault(ItemKind.Other)
                size = j.optString("size"); minPrice = j.optString("minPrice"); notes = j.optString("notes")
                reshootFor = if (j.isNull("reshootFor")) null else j.optString("reshootFor")
                val list = j.optJSONArray("shots") ?: JSONArray()
                for (i in 0 until list.length()) {
                    val s = list.getJSONObject(i)
                    val f = File(dir, s.getString("file"))
                    if (f.exists()) shots.add(Shot(s.getString("label"), f, s.optBoolean("blurry"), s.optBoolean("dark")))
                }
            }
        } catch (e: Exception) { null }

        /** What isn't sent yet, newest first. Ones without a photo are cleaned up. */
        fun unsent(context: Context): List<Draft> = (root(context).listFiles() ?: emptyArray()).filter { it.isDirectory }
            .mapNotNull { load(it) }.filter { d -> if (d.shots.isEmpty()) { d.dir.deleteRecursively(); false } else true }
            .sortedByDescending { it.folder.substringAfter('-') }
    }
}

object Photos {
    /**
     * Turns the camera's file into a photo for Vinted: upright, longest side 1600 px, JPEG 85.
     * Says whether it is (blurry, too dark).
     */
    fun process(raw: File, out: File): Pair<Boolean, Boolean> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(raw.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
        var bmp = BitmapFactory.decodeFile(raw.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: throw IllegalStateException("the photo can't be read")
        val rotation = when (ExifInterface(raw.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = minOf(1f, 1600f / maxOf(bmp.width, bmp.height))
        if (rotation != 0f || scale < 1f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postScale(scale, scale); postRotate(rotation) }, true)
        out.writeBytes(ByteArrayOutputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() })
        raw.delete()
        return quality(bmp)
    }

    /** (blurry, dark) on a small grey copy: few sharp edges, or a low average. */
    private fun quality(src: Bitmap): Pair<Boolean, Boolean> {
        val w = 256
        val h = maxOf(1, src.height * w / src.width)
        val px = IntArray(w * h)
        Bitmap.createScaledBitmap(src, w, h, true).getPixels(px, 0, w, 0, 0, w, h)
        val g = DoubleArray(px.size) { i -> val c = px[i]; 0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255) }
        var sum = 0.0; var sq = 0.0; var n = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val lap = g[i - w] + g[i + w] + g[i - 1] + g[i + 1] - 4 * g[i]
            sum += lap; sq += lap * lap; n++
        }
        val variance = if (n > 0) sq / n - (sum / n) * (sum / n) else 0.0
        return (variance < 40.0) to (g.average() < 55.0)
    }

    fun thumb(file: File, size: Int = 360): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= size) s *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    /** What the PC gets to know about the photos (`newitem`). */
    fun command(d: Draft): JSONObject = JSONObject().put("folder", d.folder).put("files", JSONArray(d.shots.indices.map { "${it + 1}.jpg" })).put("kind", d.kind.label)
        .put("size", d.size).put("minPrice", d.minPrice).put("shots", JSONArray(d.shots.map { it.label }))
        .put("notes", listOfNotNull(d.notes.trim().ifEmpty { null }, d.reshootFor?.let { "Reshoot for item $it" }).joinToString("\n"))

    /** Uploads the photos in the chosen order and then tells the PC. Only after both worked the draft goes; else it stays to try again. */
    fun send(d: Draft, upload: (folder: String, name: String, jpeg: ByteArray) -> Unit, tell: (JSONObject) -> Unit, progress: (Int, Int) -> Unit) {
        val shots = d.shots.toList()
        shots.forEachIndexed { i, s -> progress(i, shots.size); upload(d.folder, "${i + 1}.jpg", s.file.readBytes()) }
        progress(shots.size, shots.size)
        tell(command(d))
        d.dir.deleteRecursively()
    }
}
