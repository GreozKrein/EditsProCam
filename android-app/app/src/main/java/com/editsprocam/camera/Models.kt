package com.editsprocam.camera

import androidx.camera.video.Quality

enum class MicSource(val label: String) { DEFAULT("Internal"), USB("USB-C"), BLUETOOTH("Bluetooth") }

data class ResOption(val label: String, val w: Int, val h: Int, val quality: Quality?, val sdr: Boolean, val hdr: Boolean) {
    fun enabled(hdrOn: Boolean) = if (hdrOn) hdr else sdr
}

data class FpsOption(val fps: Int, val supported: Boolean)

data class CamCaps(
    val cameraId: String,
    val front: Boolean,
    val resolutions: List<ResOption>,
    val fps: List<FpsOption>,
    val hdrSupported: Boolean,
    val mics: List<MicSource>,
    val lensRatios: List<Float>,
    val manualSupported: Boolean,
    val isoMin: Int,
    val isoMax: Int,
    val expMinNs: Long,
    val expMaxNs: Long,
    val minFocusDiopter: Float,
)

data class Manual(
    val aeOn: Boolean = false,
    val iso: Int = 100,
    val shutterNs: Long = 16_666_666L,
    val afOn: Boolean = false,
    val focus: Float = 0f,
    val wbOn: Boolean = false,
    val kelvin: Int = 5500,
)

data class CamSettings(
    val front: Boolean = false,
    val res: String = "1080p",
    val fps: Int = 30,
    val hdr: Boolean = false,
    val bitrateMbps: Int = 50,
    val mic: MicSource = MicSource.DEFAULT,
    val torch: Boolean = false,
    val zoom: Float = 1f,
    val manual: Manual = Manual(),
) {
    val formatLabel get() = "$res $fps${if (hdr) " HDR" else ""}"
}

/** Picks the nearest valid settings for freshly read caps (never overrides a still-valid choice). */
fun CamSettings.coerce(c: CamCaps): CamSettings {
    var s = this
    if (s.hdr && !c.hdrSupported) s = s.copy(hdr = false)
    if (c.resolutions.none { it.label == s.res && it.enabled(s.hdr) }) {
        val ok = c.resolutions.filter { it.enabled(s.hdr) }
        val pick = ok.firstOrNull { it.label == "1080p" } ?: ok.lastOrNull()
        if (pick != null) s = s.copy(res = pick.label)
    }
    if (c.fps.none { it.fps == s.fps && it.supported }) {
        s = s.copy(fps = c.fps.firstOrNull { it.fps == 30 && it.supported }?.fps ?: c.fps.firstOrNull { it.supported }?.fps ?: 30)
    }
    if (s.mic !in c.mics) s = s.copy(mic = MicSource.DEFAULT)
    return s
}
