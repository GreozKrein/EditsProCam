package com.editsprocam.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics as CC
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.DynamicRange
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Reads every capability straight from Camera2 + CameraX; nothing is hardcoded as "supported". */
object CapsReader {
    private data class Std(val label: String, val w: Int, val h: Int, val q: Quality?)

    // shortcut: CameraX 1.4 has no Quality for 1440p / 8K, so they are detected but not bindable; upgrade = raw Camera2 + MediaCodec pipeline.
    private val STD = listOf(
        Std("720p", 1280, 720, Quality.HD),
        Std("1080p", 1920, 1080, Quality.FHD),
        Std("1440p", 2560, 1440, null),
        Std("4K", 3840, 2160, Quality.UHD),
        Std("8K", 7680, 4320, null),
    )

    @OptIn(ExperimentalCamera2Interop::class)
    fun read(ctx: Context, info: CameraInfo): CamCaps {
        val id = Camera2CameraInfo.from(info).cameraId
        val mgr = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val ch = mgr.getCameraCharacteristics(id)

        val sizes = ch.get(CC.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        val vc = Recorder.getVideoCapabilities(info)
        val sdrQ = vc.getSupportedQualities(DynamicRange.SDR)
        val hdrQ = vc.getSupportedQualities(DynamicRange.HLG_10_BIT)
        val resolutions = STD.filter { s -> sizes.any { max(it.width, it.height) == s.w && min(it.width, it.height) == s.h } }
            .map { ResOption(it.label, it.w, it.h, it.q, it.q != null && it.q in sdrQ, it.q != null && it.q in hdrQ) }

        val ranges = ch.get(CC.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
        val fps = listOf(24, 30, 60, 120).map { f -> FpsOption(f, ranges.any { f >= it.lower && f <= it.upper }) }

        val caps = ch.get(CC.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val tenBit = Build.VERSION.SDK_INT >= 33 && caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT)
        val hdr = tenBit && vc.supportedDynamicRanges.contains(DynamicRange.HLG_10_BIT)

        val iso = ch.get(CC.SENSOR_INFO_SENSITIVITY_RANGE)
        val exp = ch.get(CC.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val manual = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) && iso != null && exp != null

        return CamCaps(
            cameraId = id,
            front = ch.get(CC.LENS_FACING) == CameraMetadata.LENS_FACING_FRONT,
            resolutions = resolutions,
            fps = fps,
            hdrSupported = hdr,
            mics = mics(ctx),
            lensRatios = lensRatios(mgr, ch),
            manualSupported = manual,
            isoMin = iso?.lower ?: 100,
            isoMax = iso?.upper ?: 100,
            expMinNs = exp?.lower ?: 1_000_000L,
            expMaxNs = exp?.upper ?: 33_000_000L,
            minFocusDiopter = ch.get(CC.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
        )
    }

    private fun mics(ctx: Context): List<MicSource> {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val t = am.getDevices(AudioManager.GET_DEVICES_INPUTS).map { it.type }
        return buildList {
            add(MicSource.DEFAULT)
            if (t.any { it == AudioDeviceInfo.TYPE_USB_DEVICE || it == AudioDeviceInfo.TYPE_USB_HEADSET || it == AudioDeviceInfo.TYPE_WIRED_HEADSET || it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }) add(MicSource.USB)
            if (t.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }) add(MicSource.BLUETOOTH)
        }
    }

    /** Zoom ratios of physical lenses relative to the main one (35mm-equivalent focal length), plus 1x and 2x. */
    private fun lensRatios(mgr: CameraManager, logical: CC): List<Float> {
        fun equiv(c: CC): Float? {
            val f = c.get(CC.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
            val w = c.get(CC.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: return null
            return f * 36f / w
        }
        val ids = if (Build.VERSION.SDK_INT >= 28) logical.physicalCameraIds.toList() else emptyList()
        val eq = ids.mapNotNull { runCatching { equiv(mgr.getCameraCharacteristics(it)) }.getOrNull() }
        val ratios = mutableSetOf(1f, 2f)
        if (eq.size > 1) {
            val main = eq.minByOrNull { kotlin.math.abs(it - 26f) }!!
            eq.forEach { e ->
                val r = e / main
                ratios += if (r < 1f) (r * 10).roundToInt() / 10f else (r * 2).roundToInt() / 2f
            }
        }
        return ratios.filter { it > 0f }.sorted()
    }
}
