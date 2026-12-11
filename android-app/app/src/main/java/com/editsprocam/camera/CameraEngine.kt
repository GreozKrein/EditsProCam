package com.editsprocam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CameraMetadata
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

class CameraEngine(private val ctx: Context) {
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private val exec = ContextCompat.getMainExecutor(ctx)

    val caps = MutableStateFlow<CamCaps?>(null)
    val zoomRange = MutableStateFlow(1f to 1f)
    val recordingFlow = MutableStateFlow(false)
    val elapsedMs = MutableStateFlow(0L)
    /** Incremented after each successful bind so UI can re-apply zoom / torch / manual. */
    val bound = MutableStateFlow(0)
    var onTake: ((File, Long) -> Unit)? = null

    private suspend fun provider(): ProcessCameraProvider = provider ?: suspendCoroutine { c ->
        val f = ProcessCameraProvider.getInstance(ctx)
        f.addListener({ runCatching { f.get() }.fold({ provider = it; c.resume(it) }, { e -> c.resumeWithException(e) }) }, exec)
    }

    private fun selector(front: Boolean) = CameraSelector.Builder()
        .requireLensFacing(if (front) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK).build()

    /** Reads caps for the requested lens without binding. Returns null if the device has no such camera. */
    suspend fun loadCaps(front: Boolean): CamCaps? {
        val p = provider()
        val info = selector(front).filter(p.availableCameraInfos).firstOrNull() ?: return null
        return CapsReader.read(ctx, info).also { caps.value = it }
    }

    suspend fun bind(owner: LifecycleOwner, view: PreviewView, s: CamSettings) {
        val p = provider()
        val q = caps.value?.resolutions?.firstOrNull { it.label == s.res }?.quality ?: Quality.HIGHEST
        val dr = if (s.hdr) DynamicRange.HLG_10_BIT else DynamicRange.SDR
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q)))
            .setTargetVideoEncodingBitRate(s.bitrateMbps * 1_000_000)
            .build()
        val vc = VideoCapture.Builder(recorder).setDynamicRange(dr).setTargetFrameRate(Range(s.fps, s.fps)).build()
        val preview = Preview.Builder().setDynamicRange(dr).build().also { it.surfaceProvider = view.surfaceProvider }
        p.unbindAll()
        val cam = p.bindToLifecycle(owner, selector(s.front), preview, vc)
        camera = cam
        videoCapture = vc
        cam.cameraInfo.zoomState.value?.let { zoomRange.value = it.minZoomRatio to it.maxZoomRatio }
        bound.value++
    }

    fun setZoom(r: Float) { camera?.cameraControl?.setZoomRatio(r) }
    fun setTorch(on: Boolean) { camera?.cameraControl?.enableTorch(on) }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyManual(m: Manual, c: CamCaps?) {
        val cam = camera ?: return
        val b = CaptureRequestOptions.Builder()
        if (m.aeOn) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, m.iso)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, m.shutterNs)
        }
        if (m.afOn) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, m.focus * (c?.minFocusDiopter ?: 0f))
        }
        if (m.wbOn) {
            // Kelvin slider snaps to the nearest Camera2 AWB preset (raw gains are not portable across sensors).
            val mode = when {
                m.kelvin < 3500 -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
                m.kelvin < 4500 -> CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT
                m.kelvin < 5800 -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
                m.kelvin < 7000 -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                else -> CameraMetadata.CONTROL_AWB_MODE_SHADE
            }
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, mode)
        }
        val ctl = Camera2CameraControl.from(cam.cameraControl)
        ctl.clearCaptureRequestOptions()
        ctl.setCaptureRequestOptions(b.build())
    }

    fun applyMic(m: MicSource) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 31) {
            if (m == MicSource.BLUETOOTH) {
                am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }?.let { am.setCommunicationDevice(it) }
            } else am.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            if (m == MicSource.BLUETOOTH) { am.startBluetoothSco(); am.isBluetoothScoOn = true } else { am.stopBluetoothSco(); am.isBluetoothScoOn = false }
        }
        // USB / wired mics are routed by the OS as soon as they are plugged in.
    }

    @SuppressLint("MissingPermission")
    fun start(file: File) {
        val vc = videoCapture ?: return
        var pending = vc.output.prepareRecording(ctx, FileOutputOptions.Builder(file).build())
        if (ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        recording = pending.start(exec) { ev ->
            when (ev) {
                is VideoRecordEvent.Start -> { elapsedMs.value = 0; recordingFlow.value = true }
                is VideoRecordEvent.Status -> elapsedMs.value = ev.recordingStats.recordedDurationNanos / 1_000_000
                is VideoRecordEvent.Finalize -> {
                    recordingFlow.value = false
                    recording = null
                    if (!ev.hasError()) onTake?.invoke(file, ev.recordingStats.recordedDurationNanos / 1_000_000) else file.delete()
                }
                else -> {}
            }
        }
    }

    fun stop() { recording?.stop() }
}
