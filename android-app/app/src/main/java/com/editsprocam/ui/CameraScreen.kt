package com.editsprocam.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import com.editsprocam.MainViewModel
import com.editsprocam.camera.CamCaps
import com.editsprocam.data.ClipEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

@UnstableApi
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CameraScreen(vm: MainViewModel, onTimeline: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val s by vm.settings.collectAsState()
    val caps by vm.engine.caps.collectAsState()
    val rec by vm.engine.recordingFlow.collectAsState()
    val elapsed by vm.engine.elapsedMs.collectAsState()
    val u by vm.ui.collectAsState()
    val cd by vm.countdown.collectAsState()
    val clips by vm.clips.collectAsState()
    val bound by vm.engine.bound.collectAsState()
    val zr by vm.engine.zoomRange.collectAsState()
    val url by vm.transferUrl.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showWifi by remember { mutableStateOf(false) }
    var previewClip by remember { mutableStateOf<ClipEntity?>(null) }

    val previewView = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE // TextureView: needed for rounded clipping
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(s.front) { runCatching { vm.loadCaps(s.front) }.onFailure { vm.messages.emit("Camera error: ${it.message}") } }
    LaunchedEffect(caps?.cameraId, s.res, s.fps, s.hdr, s.bitrateMbps) {
        if (caps != null && !rec) {
            runCatching { vm.engine.bind(owner, previewView, s) }.onFailure {
                vm.messages.emit("Unsupported combo, reverting: ${it.message}")
                vm.edit { c -> c.copy(res = "1080p", fps = 30, hdr = false) }
            }
        }
    }
    LaunchedEffect(bound, s.zoom) { vm.engine.setZoom(s.zoom) }
    LaunchedEffect(bound, s.torch) { vm.engine.setTorch(s.torch) }
    LaunchedEffect(bound, s.manual, caps) { vm.engine.applyManual(s.manual, caps) }
    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }

    Box(Modifier.fillMaxSize().background(C.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxHeight().aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(20.dp))
                        .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) vm.setZoom(vm.settings.value.zoom * zoom) } },
                ) {
                    AndroidView({ previewView }, Modifier.fillMaxSize())
                    if (u.grid) GridOverlay()
                    if (u.tpOn) TeleprompterCard(vm, Modifier.align(Alignment.TopCenter).padding(8.dp))

                    ToolRail(vm, url != null, Modifier.align(Alignment.CenterStart).padding(start = 8.dp).offset(y = 60.dp)) { showWifi = true }

                    if (rec) Row(
                        Modifier.align(Alignment.BottomStart).padding(12.dp).glass(RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(C.accent)); Spacer(Modifier.width(6.dp))
                        Text("%d:%02d".format(elapsed / 60000, elapsed / 1000 % 60), fontSize = 13.sp)
                    }
                    cd?.let { Text("$it", Modifier.align(Alignment.Center), fontSize = 96.sp, color = Color.White) }

                    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (u.proOpen) caps?.let { ManualDrawer(vm, it) }
                        LensPill(caps, zr, s.zoom) { vm.setZoom(it) }
                    }
                    if (u.formatOpen) caps?.let { c ->
                        Column(Modifier.align(Alignment.BottomEnd).padding(8.dp).width(290.dp).glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Section("Resolution") { c.resolutions.forEach { r -> Pill(r.label, s.res == r.label, r.enabled(s.hdr) && !rec) { vm.edit { it.copy(res = r.label) } } } }
                            Section("Frame rate") { c.fps.forEach { f -> Pill("${f.fps}", s.fps == f.fps, f.supported && !rec) { vm.edit { it.copy(fps = f.fps) } } } }
                            Section("Color") {
                                Pill("SDR", !s.hdr, !rec) { vm.edit { it.copy(hdr = false) } }
                                Pill("HDR", s.hdr, c.hdrSupported && !rec) { vm.edit { it.copy(hdr = true) } }
                            }
                            Section("Bitrate") { listOf(20, 50, 80, 100).forEach { b -> Pill("$b Mbps", s.bitrateMbps == b, !rec) { vm.edit { it.copy(bitrateMbps = b) } } } }
                            Section("Mic input") { com.editsprocam.camera.MicSource.entries.forEach { m -> Pill(m.label, s.mic == m, m in c.mics && !rec) { vm.edit { it.copy(mic = m) } } } }
                        }
                    }
                }
            }

            // Row A: take queue (bottom-left) · format pill · next
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(clips, key = { it.id }) { c ->
                        ClipThumb(c, { previewClip = c }) {
                            vm.deleteClip(c)
                            scope.launch {
                                val r = snack.showSnackbar("Take deleted", "Undo", duration = SnackbarDuration.Short)
                                if (r == SnackbarResult.ActionPerformed) vm.restoreClip(c) else vm.purgeFile(c)
                            }
                        }
                    }
                }
                Box(Modifier.glass(RoundedCornerShape(50)).clickable { vm.editUi { it.copy(formatOpen = !it.formatOpen) } }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(s.formatLabel, fontSize = 13.sp)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (clips.isEmpty()) Color.White.copy(0.1f) else C.accent)
                        .clickable(enabled = clips.isNotEmpty() && !rec) { vm.openTimeline(); onTimeline() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.ChevronRight, "Open timeline") }
            }

            // Row B: flash · pro · shutter · flip
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                GlassIcon(if (s.torch) Icons.Default.FlashOn else Icons.Default.FlashOff, "Flash", s.torch) { if (!s.front) vm.edit { it.copy(torch = !it.torch) } }
                GlassIcon(Icons.Default.Tune, "Pro controls", u.proOpen) { vm.editUi { it.copy(proOpen = !it.proOpen) } }
                Shutter(rec) { vm.toggleRecord() }
                GlassIcon(Icons.Default.Cameraswitch, "Flip") { if (!rec) vm.edit { it.copy(front = !it.front) } }
                Spacer(Modifier.size(44.dp))
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 140.dp))
    }

    previewClip?.let { ClipPreviewDialog(it, { previewClip = null }) { vm.saveTakeToGallery(it) } }
    if (showWifi && url != null) WifiDialog(url!!, { showWifi = false }) { vm.toggleWifi(); showWifi = false }
    UpdateSheet(vm)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, fontSize = 11.sp, color = Color.White.copy(0.6f))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun ToolRail(vm: MainViewModel, wifiOn: Boolean, modifier: Modifier, onWifi: () -> Unit) {
    val u by vm.ui.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassIcon(Icons.Default.Timer, "Timer", u.timerSec > 0, if (u.timerSec == 0) "Off" else "${u.timerSec}s") {
            vm.editUi { it.copy(timerSec = when (it.timerSec) { 0 -> 3; 3 -> 10; else -> 0 }) }
        }
        GlassIcon(Icons.Default.Speed, "Recording speed", u.recSpeed != 1f, "${u.recSpeed}x".replace(".0x", "x")) {
            vm.editUi { it.copy(recSpeed = when (it.recSpeed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f }) }
        }
        GlassIcon(Icons.Default.GridOn, "Grid and safe zone", u.grid) { vm.editUi { it.copy(grid = !it.grid) } }
        GlassIcon(Icons.Default.TextFields, "Teleprompter", u.tpOn) { vm.editUi { it.copy(tpOn = !it.tpOn) } }
        GlassIcon(Icons.Default.Wifi, "Wi-Fi PC transfer", wifiOn) { if (!wifiOn) vm.toggleWifi(); onWifi() }
    }
}

@Composable
private fun GridOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        val line = Color.White.copy(alpha = 0.3f)
        for (i in 1..2) {
            drawLine(line, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.5f)
            drawLine(line, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.5f)
        }
        // Reels / TikTok UI keeps top ~13%, bottom ~24% and right ~14% busy.
        drawRect(
            C.accent.copy(alpha = 0.8f), Offset(size.width * 0.05f, size.height * 0.13f),
            Size(size.width * 0.81f, size.height * 0.63f),
            style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
        )
    }
}

@Composable
private fun LensPill(caps: CamCaps?, zr: Pair<Float, Float>, zoom: Float, onPick: (Float) -> Unit) {
    val list = caps?.lensRatios?.filter { it >= zr.first - 0.01f && it <= zr.second + 0.01f }.orEmpty()
    if (list.size < 2) return
    Row(Modifier.glass(RoundedCornerShape(50)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { r ->
            val label = (if (r % 1f == 0f) "${r.toInt()}" else "%.1f".format(r)) + "x"
            Pill(label, abs(zoom - r) < 0.05f) { onPick(r) }
        }
    }
}

@Composable
private fun Shutter(rec: Boolean, onClick: () -> Unit) {
    val size by animateDpAsState(if (rec) 28.dp else 56.dp, label = "size")
    val corner by animateDpAsState(if (rec) 6.dp else 28.dp, label = "corner")
    Box(Modifier.size(76.dp).border(4.dp, Color.White, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(C.accent))
    }
}

@Composable
private fun ClipThumb(c: ClipEntity, onClick: () -> Unit, onDelete: () -> Unit) {
    val bmp by produceState<Bitmap?>(null, c.path) {
        value = withContext(Dispatchers.IO) {
            val r = MediaMetadataRetriever()
            try { r.setDataSource(c.path); r.getFrameAtTime(0) } catch (_: Exception) { null } finally { r.release() }
        }
    }
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(0.1f)).clickable(onClick = onClick)) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Text("%d:%02d".format(c.durationMs / 60000, c.durationMs / 1000 % 60), Modifier.align(Alignment.BottomStart).background(Color.Black.copy(0.6f)).padding(horizontal = 3.dp), fontSize = 9.sp)
        Icon(Icons.Default.Close, "Delete take", Modifier.align(Alignment.TopEnd).size(18.dp).background(Color.Black.copy(0.6f), CircleShape).clickable(onClick = onDelete).padding(2.dp))
    }
}

@Composable
private fun ManualDrawer(vm: MainViewModel, c: CamCaps) {
    val s by vm.settings.collectAsState()
    val m = s.manual
    if (!c.manualSupported) {
        Text("Manual controls not supported on this sensor", Modifier.glass().padding(10.dp), fontSize = 12.sp)
        return
    }
    val expMax = min(c.expMaxNs.toDouble(), 1e9 / s.fps).coerceAtLeast(c.expMinNs.toDouble() + 1)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).glass().padding(10.dp)) {
        ManualRow("ISO ${m.iso}", m.aeOn, { v -> vm.edit { it.copy(manual = m.copy(aeOn = v)) } }, m.iso.toFloat(), c.isoMin.toFloat()..c.isoMax.toFloat()) { v ->
            vm.edit { it.copy(manual = m.copy(iso = v.toInt())) }
        }
        // shutter on a log scale, capped at 1/fps so video exposure never exceeds a frame
        val lo = ln(c.expMinNs.toDouble()); val hi = ln(expMax)
        ManualRow("1/${(1e9 / m.shutterNs).toInt()}s", m.aeOn, { v -> vm.edit { it.copy(manual = m.copy(aeOn = v)) } },
            ((ln(m.shutterNs.toDouble()) - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f), 0f..1f) { v ->
            vm.edit { it.copy(manual = m.copy(shutterNs = exp(lo + (hi - lo) * v).toLong())) }
        }
        if (c.minFocusDiopter > 0f) ManualRow("Focus", m.afOn, { v -> vm.edit { it.copy(manual = m.copy(afOn = v)) } }, m.focus, 0f..1f) { v ->
            vm.edit { it.copy(manual = m.copy(focus = v)) }
        }
        ManualRow("WB ${m.kelvin}K", m.wbOn, { v -> vm.edit { it.copy(manual = m.copy(wbOn = v)) } }, m.kelvin.toFloat(), 2500f..8000f) { v ->
            vm.edit { it.copy(manual = m.copy(kelvin = v.toInt())) }
        }
    }
}

@Composable
private fun ManualRow(label: String, on: Boolean, onToggle: (Boolean) -> Unit, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(78.dp), fontSize = 12.sp)
        Slider(value, onValue, Modifier.weight(1f).height(28.dp), enabled = on, valueRange = range)
        Switch(on, onToggle, Modifier.padding(start = 6.dp).scale(0.7f))
    }
}
