package com.editsprocam.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.editsprocam.ExportUi
import com.editsprocam.MainViewModel
import com.editsprocam.editor.*
import kotlinx.coroutines.delay
import java.io.File

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(vm: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val tl by vm.tl.collectAsState()
    val aspect by vm.aspect.collectAsState()
    val sel by vm.selected.collectAsState()
    val export by vm.export.collectAsState()
    val url by vm.transferUrl.collectAsState()
    val total = totalMs(tl)
    var playhead by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var showWifi by remember { mutableStateOf(false) }
    val selClip = tl.firstOrNull { it.uid == sel }

    val exo = remember { ExoPlayer.Builder(ctx).build() }
    DisposableEffect(Unit) { onDispose { exo.release() } }

    fun seek(g: Float) {
        playhead = g.coerceIn(0f, total)
        if (tl.isNotEmpty()) { val (i, p) = locate(tl, playhead); exo.seekTo(i, p) }
    }

    // Rebuild the preview playlist whenever the edit list changes, keeping the playhead.
    LaunchedEffect(tl) {
        exo.setMediaItems(tl.map {
            MediaItem.Builder().setUri(File(it.clip.path).toURI().toString()).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(it.startMs).setEndPositionMs(it.endMs).build()
            ).build()
        })
        exo.prepare()
        seek(playhead)
    }
    LaunchedEffect(playing) { exo.playWhenReady = playing }
    // Free the hardware decoders while exporting, otherwise the export can exhaust codec instances.
    LaunchedEffect(export) {
        if (export is ExportUi.Running) { playing = false; exo.stop() }
        else if (exo.playbackState == androidx.media3.common.Player.STATE_IDLE && exo.mediaItemCount > 0) exo.prepare()
    }
    // Poll the player: update playhead and apply the current clip's speed / volume.
    LaunchedEffect(tl) {
        while (true) {
            delay(33)
            val c = tl.getOrNull(exo.currentMediaItemIndex) ?: continue
            if (exo.playbackParameters.speed != c.speed) exo.playbackParameters = PlaybackParameters(c.speed)
            if (exo.volume != c.volume.coerceAtMost(1f)) exo.volume = c.volume.coerceAtMost(1f)
            if (playing) {
                val before = tl.take(exo.currentMediaItemIndex).sumOf { it.effMs.toDouble() }.toFloat()
                playhead = before + exo.currentPosition / c.speed
                if (exo.playbackState == androidx.media3.common.Player.STATE_ENDED) playing = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(C.bg).statusBarsPadding().navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Timeline", Modifier.weight(1f), fontSize = 18.sp)
            IconButton({ if (url == null) vm.toggleWifi(); showWifi = true }) { Icon(Icons.Default.Wifi, "Wi-Fi transfer", tint = if (url != null) C.accent else Color.White) }
            Button({ vm.runExport() }, enabled = tl.isNotEmpty() && export !is ExportUi.Running, colors = ButtonDefaults.buttonColors(containerColor = C.accent)) { Text("Export") }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val frame = Modifier.fillMaxHeight().aspectRatio(aspect.ratio, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(16.dp))
            AndroidView({ PlayerView(it).apply { this.player = exo; useController = false } }, frame)
        }

        // transport + scrubber
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ playing = !playing }) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause") }
            Slider(playhead, { playing = false; seek(it) }, Modifier.weight(1f), valueRange = 0f..total.coerceAtLeast(1f))
            Text("%.1fs".format(playhead / 1000), fontSize = 12.sp)
        }

        // clip strip with waveforms and playhead
        val density = 0.06f // dp per ms of timeline
        Box(Modifier.horizontalScroll(rememberScrollState()).height(64.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                tl.forEach { c ->
                    val peaks by produceState<FloatArray?>(null, c.clip.path) { value = Waveform.peaks(c.clip.path) }
                    val w = (c.effMs * density).dp.coerceAtLeast(24.dp)
                    Box(
                        Modifier.width(w).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(0.08f))
                            .border(if (c.uid == sel) 2.dp else 1.dp, if (c.uid == sel) C.accent else C.border, RoundedCornerShape(10.dp))
                            .clickable { vm.selected.value = c.uid },
                    ) {
                        Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                            val p = peaks ?: return@Canvas
                            val from = (c.startMs.toFloat() / c.clip.durationMs * p.size).toInt().coerceIn(0, p.size - 1)
                            val to = (c.endMs.toFloat() / c.clip.durationMs * p.size).toInt().coerceIn(from + 1, p.size)
                            val n = to - from
                            val step = size.width / n
                            for (k in 0 until n) {
                                val h = (p[from + k] * c.volume.coerceAtMost(1.5f)).coerceIn(0.04f, 1f) * size.height
                                drawLine(C.accent.copy(0.8f), Offset(k * step, (size.height - h) / 2), Offset(k * step, (size.height + h) / 2), 2f)
                            }
                        }
                    }
                }
            }
            // playhead line
            val x = (playhead * density).dp + (2 * locate(tl, playhead).first).dp
            Box(Modifier.offset(x = x).width(2.dp).fillMaxHeight().background(Color.White))
        }

        // tools for the selected clip
        Column(Modifier.glass().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Split", false) { vm.splitAt(playhead) }
                Pill("Delete", false, selClip != null) { vm.deleteSelected() }
                Spacer(Modifier.weight(1f))
                listOf(0.5f, 1f, 1.5f, 2f).forEach { sp -> Pill("${sp}x".replace(".0x", "x"), selClip?.speed == sp, selClip != null) { vm.updateSelected { it.copy(speed = sp) } } }
            }
            if (selClip != null) {
                val max = selClip.clip.durationMs.toFloat()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Trim", Modifier.width(54.dp), fontSize = 12.sp)
                    RangeSlider(
                        selClip.startMs.toFloat()..selClip.endMs.toFloat(),
                        { r -> if (r.endInclusive - r.start >= 300f) vm.updateSelected { it.copy(startMs = r.start.toLong(), endMs = r.endInclusive.toLong()) } },
                        valueRange = 0f..max, modifier = Modifier.weight(1f).height(28.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VolumeUp, "Volume", Modifier.width(54.dp).size(18.dp))
                    Slider(selClip.volume, { v -> vm.updateSelected { it.copy(volume = v) } }, Modifier.weight(1f).height(28.dp), valueRange = 0f..2f)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Aspect.entries.forEach { a -> Pill(a.label, a == aspect) { vm.aspect.value = a } } }
        }
    }

    when (val e = export) {
        is ExportUi.Running -> AlertDialog({}, confirmButton = {}, containerColor = Color(0xFF141418), title = { Text("Exporting…") },
            text = { LinearProgressIndicator(progress = { e.progress }, Modifier.fillMaxWidth(), color = C.accent) })
        is ExportUi.Done -> AlertDialog(
            { vm.export.value = ExportUi.Idle }, containerColor = Color(0xFF141418), title = { Text("Saved to Movies/EditsProCam") },
            confirmButton = {
                TextButton({
                    e.uri?.let { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, it).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share")) }
                }) { Text("Share") }
            },
            dismissButton = {
                Row {
                    TextButton({ e.uri?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(it, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }) { Text("Open") }
                    TextButton({ vm.export.value = ExportUi.Idle }) { Text("Close") }
                }
            },
        )
        is ExportUi.Failed -> AlertDialog({ vm.export.value = ExportUi.Idle }, confirmButton = { TextButton({ vm.export.value = ExportUi.Idle }) { Text("OK") } },
            containerColor = Color(0xFF141418), title = { Text("Export failed") }, text = { Text(e.msg) })
        ExportUi.Idle -> {}
    }
    if (showWifi && url != null) WifiDialog(url!!, { showWifi = false }) { vm.toggleWifi(); showWifi = false }
}
