package gr.mt.instaface

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Μπροστινή κάμερα + MediaPipe Face Landmarker, όλα τοπικά στο κινητό.
 * Γρήγορο: μικρή ανάλυση, κρατά μόνο το πιο πρόσφατο καρέ, GPU με εφεδρεία CPU,
 * και ποτέ δεύτερο καρέ πριν τελειώσει το προηγούμενο.
 */
class FaceTracker(
    private val ctx: Context,
    private val owner: LifecycleOwner,
    private val onFrame: (Signals?, Long) -> Unit,
) {
    /** Προαιρετική προεπισκόπηση (μόνο στη βαθμονόμηση). */
    var preview: androidx.camera.view.PreviewView? = null
    /** Ελάχιστο διάστημα ανάμεσα σε καρέ (εξοικονόμηση μπαταρίας όταν δεν κουνιέσαι). */
    @Volatile var minIntervalMs = 0L
    private var lastProcessed = 0L
    private val exec = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    @Volatile private var landmarker: FaceLandmarker? = null
    private var provider: ProcessCameraProvider? = null
    private var lastTs = 0L
    private var errors = 0
    @Volatile var usingGpu = false; private set
    @Volatile var running = false; private set

    fun init() = exec.execute {
        landmarker = create(Delegate.GPU) ?: create(Delegate.CPU)
    }

    private fun create(d: Delegate): FaceLandmarker? = try {
        val base = BaseOptions.builder()
            .setModelAssetPath("face_landmarker.task")
            .setDelegate(d)
            .build()
        val opts = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumFaces(1)
            .setOutputFaceBlendshapes(true)
            .setOutputFacialTransformationMatrixes(true)
            .setMinFaceDetectionConfidence(0.5f)
            .setMinFacePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setResultListener { r: FaceLandmarkerResult, _ ->
                busy.set(false)
                errors = 0
                onFrame(toSignals(r), r.timestampMs())
            }
            .setErrorListener { e ->
                busy.set(false)
                Log.w(TAG, "mediapipe error", e)
                if (++errors > 5 && usingGpu) exec.execute { switchToCpu() }
            }
            .build()
        FaceLandmarker.createFromOptions(ctx, opts).also { usingGpu = d == Delegate.GPU }
    } catch (t: Throwable) {
        Log.w(TAG, "create $d failed", t); null
    }

    private fun switchToCpu() {
        landmarker?.close()
        landmarker = create(Delegate.CPU)
        errors = 0
    }

    fun start() {
        if (running) return
        running = true
        val f = ProcessCameraProvider.getInstance(ctx)
        f.addListener({
            try {
                if (!running) return@addListener
                val p = f.get(); provider = p
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setResolutionStrategy(
                            ResolutionStrategy(Size(480, 360), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                        ).build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                analysis.setAnalyzer(exec, ::analyze)
                p.unbindAll()
                val pv = preview
                if (pv != null) {
                    val prev = androidx.camera.core.Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, prev, analysis)
                } else {
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "camera start failed", t); running = false
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun stop() {
        running = false
        try { provider?.unbindAll() } catch (_: Throwable) {}
        busy.set(false)
    }

    fun release() {
        stop()
        exec.execute { landmarker?.close(); landmarker = null }
        exec.shutdown()
    }

    private fun analyze(img: ImageProxy) {
        val lm = landmarker
        val now = SystemClock.uptimeMillis()
        if (!running || lm == null || now - lastProcessed < minIntervalMs || !busy.compareAndSet(false, true)) { img.close(); return }
        lastProcessed = now
        try {
            val bmp = img.toBitmap()
            val rot = img.imageInfo.rotationDegrees
            img.close()
            var ts = SystemClock.uptimeMillis()
            if (ts <= lastTs) ts = lastTs + 1
            lastTs = ts
            lm.detectAsync(
                BitmapImageBuilder(bmp).build(),
                ImageProcessingOptions.builder().setRotationDegrees(rot).build(),
                ts,
            )
        } catch (t: Throwable) {
            busy.set(false)
            try { img.close() } catch (_: Throwable) {}
            Log.w(TAG, "analyze failed", t)
        }
    }

    private fun toSignals(r: FaceLandmarkerResult): Signals? {
        val shapes = r.faceBlendshapes().orElse(null)?.firstOrNull() ?: return null
        val mats = r.facialTransformationMatrixes().orElse(null)?.firstOrNull()
        val map = HashMap<String, Float>(64)
        for (c in shapes) map[c.categoryName()] = c.score()
        val lms = r.faceLandmarks().firstOrNull()
        val iris = if (lms != null) FaceMath.iris({ lms[it].x() }, { lms[it].y() }, lms.size) else null
        val size = if (lms != null) FaceMath.faceSize({ lms[it].x() }, lms.size) else 0.4f
        return FaceMath.signals(map, mats, iris, size)
    }

    companion object { private const val TAG = "FaceTracker" }
}
