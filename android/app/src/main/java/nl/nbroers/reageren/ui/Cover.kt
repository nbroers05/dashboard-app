package nl.nbroers.reageren.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Loads a cover; the tests put nothing here, so no picture is fetched. */
val LocalCovers = staticCompositionLocalOf<(suspend (android.content.Context, String) -> ImageBitmap?)?> { { context, url -> Covers.load(context, url) } }

/** The posters, kept on the phone so the list also looks right without a connection. */
object Covers {
    private val memory = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }

    suspend fun load(context: android.content.Context, url: String): ImageBitmap? = memory.get(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(context.cacheDir, "covers").apply { mkdirs() }
            val file = File(folder, "%08x-%d".format(url.hashCode(), url.length))
            if (!file.exists()) {
                val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 15000
                val tmp = File(folder, file.name + ".new")
                try { c.inputStream.use { from -> tmp.outputStream().use { from.copyTo(it) } } } finally { c.disconnect() }
                tmp.renameTo(file)
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 240) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()?.also { memory.put(url, it) }
        }.getOrNull()
    }
}

@Composable
fun Cover(url: String?, width: Dp = 52.dp) {
    val context = LocalContext.current
    val load = LocalCovers.current
    val well = LocalPaint.current.line
    var image by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { if (url != null && load != null) image = load(context, url) }
    val shape = Modifier.width(width).height(width * 1.45f).clip(RoundedCornerShape(6.dp))
    image?.let { Image(it, null, shape, contentScale = ContentScale.Crop) } ?: Box(shape.drawBehind { drawRect(well) })
}
