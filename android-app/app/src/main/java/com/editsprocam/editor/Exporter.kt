package com.editsprocam.editor

import android.content.Context
import androidx.media3.transformer.Effects
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.common.Effect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import java.io.File
import kotlin.math.abs

@UnstableApi
object Exporter {
    /** True when no clip needs re-encoding: same size, untouched speed/volume, no trim, no crop. */
    fun canPassthrough(list: List<TClip>, aspect: Aspect): Boolean {
        val first = list.first().clip
        return list.all {
            it.speed == 1f && it.volume == 1f && it.startMs == 0L && it.endMs >= it.clip.durationMs - 50 &&
                it.clip.width == first.width && it.clip.height == first.height && it.clip.fps == first.fps && it.clip.hdr == first.hdr &&
                !needsCrop(it, aspect)
        }
    }

    private fun needsCrop(c: TClip, aspect: Aspect): Boolean =
        abs(c.clip.width.toFloat() / c.clip.height - aspect.ratio) > 0.01f

    /** Runs on the main thread (Transformer requirement). Returns the exported file. */
    suspend fun export(ctx: Context, list: List<TClip>, aspect: Aspect, out: File, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.Main) {
            val passthrough = canPassthrough(list, aspect)
            val items = list.map { c ->
                val mi = MediaItem.Builder().setUri(File(c.clip.path).toURI().toString())
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
                    ).build()
                val audio = mutableListOf<AudioProcessor>()
                val video = mutableListOf<Effect>()
                if (!passthrough) {
                    if (c.speed != 1f) {
                        audio += SonicAudioProcessor().apply { setSpeed(c.speed) }
                        video += SpeedChangeEffect(c.speed)
                    }
                    if (c.volume != 1f) {
                        audio += ChannelMixingAudioProcessor().apply {
                            for (ch in 1..2) putChannelMixingMatrix(ChannelMixingMatrix.create(ch, 2).scaleBy(c.volume))
                        }
                    }
                    if (needsCrop(c, aspect)) video += Presentation.createForAspectRatio(aspect.ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
                }
                EditedMediaItem.Builder(mi).setEffects(Effects(audio, video)).build()
            }
            val composition = Composition.Builder(listOf(EditedMediaItemSequence(items))).build()
            out.parentFile?.mkdirs()
            out.delete()

            coroutineScope {
                suspendCancellableCoroutine<File> { cont ->
                    val t = Transformer.Builder(ctx).addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resumeWith(Result.success(out))
                        }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            if (cont.isActive) cont.resumeWith(Result.failure(exportException))
                        }
                    }).build()
                    t.start(composition, out.absolutePath)
                    cont.invokeOnCancellation { t.cancel() }
                    val holder = ProgressHolder()
                    launch {
                        while (isActive && cont.isActive) {
                            if (t.getProgress(holder) != Transformer.PROGRESS_STATE_NOT_STARTED) onProgress(holder.progress / 100f)
                            delay(200)
                        }
                    }
                }
            }
        }
}
