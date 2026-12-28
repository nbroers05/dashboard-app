package nl.nbroers.reageren

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.sqrt

/** The camera behind Shoot item. The tests have a made-up one. */
interface Camera {
    /** What the camera sees. [onLight]: the average brightness, 0 to 255. */
    @Composable fun Finder(modifier: Modifier, onLight: (Double) -> Unit, onError: (String) -> Unit)
    suspend fun take(to: File)
}
val LocalCamera = staticCompositionLocalOf<(Context) -> Camera> { { PhoneCamera(it) } }

class PhoneCamera(private val context: Context) : Camera {
    private val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()

    @Composable
    override fun Finder(modifier: Modifier, onLight: (Double) -> Unit, onError: (String) -> Unit) {
        val owner = LocalLifecycleOwner.current
        val here = LocalContext.current
        val view = remember { PreviewView(here).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
        DisposableEffect(owner) {
            val analyzer = Executors.newSingleThreadExecutor()
            var gone = false
            var provider: ProcessCameraProvider? = null
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (!gone) try {
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    analysis.setAnalyzer(analyzer) { img ->
                        val buf = img.planes[0].buffer
                        var sum = 0L; var n = 0; var i = 0
                        while (i < buf.remaining()) { sum += (buf.get(i).toInt() and 0xff); n++; i += 97 }
                        if (n > 0) onLight(sum.toDouble() / n)
                        img.close()
                    }
                    provider = future.get().apply { unbindAll(); bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis) }
                } catch (e: Exception) { onError("The camera didn't start. Close other apps that use it and try again.") }
            }, ContextCompat.getMainExecutor(context))
            // The camera goes off as soon as you leave this screen
            onDispose { gone = true; provider?.unbindAll(); analyzer.shutdown() }
        }
        AndroidView({ view }, modifier)
    }

    override suspend fun take(to: File) = suspendCancellableCoroutine<Unit> { cont ->
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(to).build(), ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) { cont.resume(Unit) }
            override fun onError(e: ImageCaptureException) { cont.resumeWithException(e) }
        })
    }
}

/** true while the phone lies flat, with the camera pointing down. */
@Composable
fun rememberLevel(): State<Boolean> {
    val context = LocalContext.current
    val flat = remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { val (x, y, z) = e.values; flat.value = z > 8.5f && sqrt(x * x + y * y) < 1.1f }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensors.unregisterListener(listener) }
    }
    return flat
}
