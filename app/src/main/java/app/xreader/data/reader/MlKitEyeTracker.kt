package app.xreader.data.reader

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import app.xreader.domain.reader.EyeState
import app.xreader.domain.reader.EyeTrackingController
import app.xreader.domain.reader.EyeTurnDetector
import app.xreader.domain.reader.FaceEvent
import app.xreader.domain.reader.TurnCommand
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The on-device eye-tracking source (PLAN §6 Labs): CameraX front-camera
 * analysis → ML Kit face classification (eye-open probabilities + head
 * pitch) → the pure [EyeTurnDetector]. Everything is on-device; no
 * frame ever leaves the phone, and no preview is shown while reading.
 *
 * A3 SIZE DIET (Dec 7 update, owner Q3 + Goldfish C-10): the face
 * model is NOT bundled any more. This class links the UNBUNDLED
 * Play Services client (`play-services-mlkit-face-detection` — the
 * same `com.google.mlkit.vision.face` API as the old bundled
 * artifact); the model itself is a Play services module that
 * downloads on demand. [ensureModel] drives that download through
 * the ModuleInstall API and mirrors it into [modelState]:
 * NOT_DOWNLOADED → DOWNLOADING → READY, or UNAVAILABLE_NO_GMS on a
 * device without Google Play services. The camera pipeline only ever
 * starts once the model is READY; before that the controller stays
 * in STARTING and [message] carries the plain-words reason (the
 * download, the missing connection, or the missing Play services) —
 * the feature never silently spins and never crashes.
 *
 * FAILS CLOSED (the state machine's contract): no front camera, a
 * camera-provider failure, or repeated detector errors all land the
 * [controller] in UNAVAILABLE/FAILED with a plain-words message, and
 * this class simply stops — normal reading is never touched.
 */
class MlKitEyeTracker(private val context: Context) {

    val controller = EyeTrackingController()
    private val detector = EyeTurnDetector()

    private val _state = MutableStateFlow(controller.state)
    val state: StateFlow<EyeState> = _state

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _modelState = MutableStateFlow(EyeModelState.UNKNOWN)

    /** The one-time model pack's state (A3) — see [EyeModelState]. */
    val modelState: StateFlow<EyeModelState> = _modelState

    /** Set by the reader: a detected gesture turns the page. */
    var onTurnCommand: ((TurnCommand) -> Unit)? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var faceDetector: FaceDetector? = null
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var consecutiveErrors = 0
    private var running = false

    /** The lifecycle owner passed to the latest [start] call, kept so
     * the camera can bind as soon as the model lands without the UI
     * having to call start again. */
    private var pendingLifecycleOwner: LifecycleOwner? = null

    private val installListener = InstallStatusListener { update ->
        when (update.installState) {
            ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING,
            ModuleInstallStatusUpdate.InstallState.STATE_INSTALLING,
            ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOAD_PAUSED,
            ModuleInstallStatusUpdate.InstallState.STATE_PENDING -> {
                _modelState.value = EyeModelState.DOWNLOADING
                postMessage(
                    "Downloading the eye-tracking pack (one time only)…"
                )
            }
            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                onModelReady()
            }
            ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
                onModelDownloadFailed(
                    "The eye-tracking pack download was cancelled. " +
                        "Turn eye tracking off and on to try again."
                )
            }
            ModuleInstallStatusUpdate.InstallState.STATE_FAILED -> {
                // A failed install gets plain words, never a
                // silent spin.
                onModelDownloadFailed(
                    if (isOnline()) {
                        "The eye-tracking pack couldn't be downloaded. " +
                            "Turn eye tracking off and on to try again."
                    } else {
                        OFFLINE_MESSAGE
                    }
                )
            }
            else -> {
                // STATE_UNKNOWN: no information — keep waiting.
            }
        }
    }

    /** Toggle from the Labs setting / reader sheet. Permission handling
     * stays with the UI (Activity Result API); call
     * [onPermissionResult] with the outcome. */
    fun toggle(on: Boolean) {
        controller.toggle(on)
        if (!on) stopPipeline()
        syncState()
    }

    fun onPermissionResult(granted: Boolean) {
        controller.onPermissionResult(granted)
        syncState()
    }

    /**
     * Starts camera + detector. Only valid after permission granted.
     *
     * With the unbundled model (A3), "starting" is two steps: first
     * [ensureModel] makes sure the one-time pack is on the device
     * (downloading it via Play services if not), and only then does
     * the camera bind — see [bindCamera]. While the pack is missing
     * the controller simply stays in STARTING with the download (or
     * the plain-words blocker) on [message].
     */
    fun start(lifecycleOwner: LifecycleOwner) {
        if (controller.state != EyeState.STARTING && controller.state != EyeState.ACTIVE) {
            return
        }
        if (running) return
        pendingLifecycleOwner = lifecycleOwner
        if (_modelState.value == EyeModelState.READY) {
            bindCamera(lifecycleOwner)
        } else {
            ensureModel()
        }
    }

    /**
     * Makes sure the face model pack is on the device, downloading it
     * through Play services' ModuleInstall API when it is not. Safe
     * to call repeatedly: a READY model returns at once, and a
     * download already in flight is not re-requested.
     */
    fun ensureModel() {
        if (_modelState.value == EyeModelState.READY ||
            _modelState.value == EyeModelState.DOWNLOADING
        ) {
            return
        }
        if (!hasPlayServices()) {
            _modelState.value = EyeModelState.UNAVAILABLE_NO_GMS
            failUnavailable(NO_GMS_MESSAGE)
            return
        }
        val client = try {
            FaceDetection.getClient(faceDetectorOptions())
        } catch (e: Exception) {
            _modelState.value = EyeModelState.UNAVAILABLE_NO_GMS
            failUnavailable(NO_GMS_MESSAGE)
            return
        }
        val moduleInstallClient = ModuleInstall.getClient(context)
        moduleInstallClient.areModulesAvailable(client)
            .addOnSuccessListener { response ->
                if (response.areModulesAvailable()) {
                    onModelReady()
                } else {
                    _modelState.value = EyeModelState.NOT_DOWNLOADED
                    requestModelDownload(client)
                }
            }
            .addOnFailureListener {
                // The availability check itself couldn't run — the
                // likeliest cause is Play services being absent or
                // too old to serve modules. Say so plainly.
                _modelState.value = EyeModelState.UNAVAILABLE_NO_GMS
                failUnavailable(NO_GMS_MESSAGE)
            }
    }

    private fun requestModelDownload(client: FaceDetector) {
        if (!isOnline()) {
            // First use with no connection: plain words, and the
            // state stays NOT_DOWNLOADED so the next start (or the
            // next toggle) retries the request.
            postMessage(OFFLINE_MESSAGE)
            return
        }
        _modelState.value = EyeModelState.DOWNLOADING
        postMessage("Downloading the eye-tracking pack (one time only)…")
        val request = ModuleInstallRequest.newBuilder()
            .addApi(client)
            .setListener(installListener)
            .build()
        ModuleInstall.getClient(context).installModules(request)
            .addOnSuccessListener { response ->
                if (response.areModulesAlreadyInstalled()) {
                    onModelReady()
                }
                // Otherwise the listener reports progress and the
                // terminal state; nothing more to do here.
            }
            .addOnFailureListener {
                onModelDownloadFailed(
                    if (isOnline()) {
                        "The eye-tracking pack couldn't be downloaded. " +
                            "Turn eye tracking off and on to try again."
                    } else {
                        OFFLINE_MESSAGE
                    }
                )
            }
    }

    private fun onModelReady() {
        val wasReady = _modelState.value == EyeModelState.READY
        _modelState.value = EyeModelState.READY
        try {
            ModuleInstall.getClient(context)
                .unregisterListener(installListener)
        } catch (_: Exception) {
        }
        val owner = pendingLifecycleOwner
        if (!wasReady && owner != null &&
            (controller.state == EyeState.STARTING ||
                controller.state == EyeState.ACTIVE) && !running
        ) {
            // The pack just landed while the reader is waiting on it:
            // finish the start the UI already asked for.
            postMessage(null)
            bindCamera(owner)
        }
    }

    private fun onModelDownloadFailed(reason: String) {
        // Back to NOT_DOWNLOADED (not a terminal state): a later
        // toggle/start retries. The controller fails closed for this
        // attempt with the plain-words reason on the message.
        _modelState.value = EyeModelState.NOT_DOWNLOADED
        try {
            ModuleInstall.getClient(context)
                .unregisterListener(installListener)
        } catch (_: Exception) {
        }
        controller.onFailure(reason)
        stopPipeline()
        syncState()
    }

    private fun bindCamera(lifecycleOwner: LifecycleOwner) {
        if (running) return
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                if (!provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    failUnavailable("This device has no front camera for eye tracking.")
                    return@addListener
                }
                faceDetector = FaceDetection.getClient(faceDetectorOptions())
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy -> analyze(proxy) }
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    analysis
                )
                running = true
                controller.onDetectorReady()
                syncState()
            } catch (e: Exception) {
                failUnavailable(
                    "The camera couldn't be started for eye tracking. " +
                        "Tap and swipe page turns still work as always."
                )
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        controller.toggle(false)
        stopPipeline()
        syncState()
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyze(proxy: ImageProxy) {
        val mediaImage = proxy.image
        val mlDetector = faceDetector
        if (mediaImage == null || mlDetector == null) {
            proxy.close()
            return
        }
        val image = InputImage.fromMediaImage(
            mediaImage, proxy.imageInfo.rotationDegrees
        )
        mlDetector.process(image)
            .addOnSuccessListener { faces ->
                consecutiveErrors = 0
                val face = faces.maxByOrNull {
                    it.boundingBox.width() * it.boundingBox.height()
                } ?: return@addOnSuccessListener
                val now = SystemClock.uptimeMillis()
                val command = detector.onEvent(
                    FaceEvent.Eyes(
                        leftOpen = face.leftEyeOpenProbability,
                        rightOpen = face.rightEyeOpenProbability,
                        atMs = now
                    )
                ) ?: detector.onEvent(
                    // ML Kit euler X is positive looking UP; the pure
                    // detector wants degrees looking DOWN.
                    FaceEvent.Pitch(
                        degreesDown = -face.headEulerAngleX,
                        atMs = now
                    )
                )
                if (command != null) onTurnCommand?.invoke(command)
            }
            .addOnFailureListener {
                consecutiveErrors++
                if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                    controller.onFailure(
                        "Eye tracking stopped — the face detector kept failing. " +
                            "Normal page turns are unaffected."
                    )
                    stopPipeline()
                    syncState()
                }
            }
            .addOnCompleteListener { proxy.close() }
    }

    private fun faceDetectorOptions(): FaceDetectorOptions =
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setMinFaceSize(0.25f)
            .build()

    private fun hasPlayServices(): Boolean =
        try {
            GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        } catch (e: Exception) {
            false
        }

    private fun isOnline(): Boolean {
        val connectivity = context.getSystemService(
            Context.CONNECTIVITY_SERVICE
        ) as? ConnectivityManager ?: return true
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network)
            ?: return false
        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        )
    }

    /** Posts a plain-words status onto the message flow WITHOUT
     * moving the controller's state machine (used while STARTING,
     * where the controller itself has no message of its own). */
    private fun postMessage(text: String?) {
        _message.value = text
    }

    private fun failUnavailable(reason: String) {
        controller.onUnavailable(reason)
        stopPipeline()
        syncState()
    }

    private fun stopPipeline() {
        running = false
        pendingLifecycleOwner = null
        detector.reset()
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        try {
            faceDetector?.close()
        } catch (_: Exception) {
        }
        faceDetector = null
    }

    private fun syncState() {
        _state.value = controller.state
        _message.value = controller.message
    }

    companion object {
        const val MAX_CONSECUTIVE_ERRORS = 12

        /** The GMS-absent answer (A3): plain words, no retry offered. */
        const val NO_GMS_MESSAGE =
            "Eye tracking needs Google Play services to download its " +
                "one-time pack; this device doesn't have it."

        /** First use with no connection (A3): plain words. */
        const val OFFLINE_MESSAGE =
            "Eye tracking needs a connection once to download its " +
                "one-time pack. Connect and turn it off and on again."
    }
}
