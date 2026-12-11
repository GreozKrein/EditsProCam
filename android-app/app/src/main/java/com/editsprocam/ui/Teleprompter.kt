package com.editsprocam.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.editsprocam.MainViewModel
import androidx.media3.common.util.UnstableApi

private const val PX_PER_SEC = 60f

@UnstableApi
@Composable
fun TeleprompterCard(vm: MainViewModel, modifier: Modifier = Modifier) {
    val tp by vm.tp.collectAsState()
    val text by vm.tpText.collectAsState()
    val playing by vm.tpPlaying.collectAsState()
    var sliders by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    // 60 fps frame-accurate scroll: advance by elapsed frame time, not by a fixed tick.
    LaunchedEffect(playing, tp.speed) {
        if (!playing) return@LaunchedEffect
        scroll.scrollTo(0)
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            scroll.scrollBy(tp.speed * PX_PER_SEC * (now - last) / 1_000_000_000f)
            last = now
        }
    }

    Box(modifier.fillMaxWidth().glass().background(Color.Black.copy(alpha = tp.opacity))) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(150.dp)) {
                Text(
                    text,
                    Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 40.dp)
                        .graphicsLayer { scaleX = if (tp.mirror) -1f else 1f },
                    fontSize = tp.textSp.sp, lineHeight = (tp.textSp * 1.35f).sp,
                    color = Color.White, textAlign = TextAlign.Center,
                )
                IconButton({ vm.editUi { it.copy(tpOn = false) } }, Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Default.Close, "Hide teleprompter", tint = Color.White)
                }
            }
            if (sliders) Column(Modifier.padding(horizontal = 16.dp)) {
                LabeledSlider("Speed ${"%.1f".format(tp.speed)}x", tp.speed, 0.5f..3f) { v -> vm.editTp { it.copy(speed = v) } }
                LabeledSlider("Size ${tp.textSp}sp", tp.textSp.toFloat(), 16f..36f) { v -> vm.editTp { it.copy(textSp = v.toInt()) } }
                LabeledSlider("Opacity", tp.opacity, 0f..1f) { v -> vm.editTp { it.copy(opacity = v) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mirror", Modifier.weight(1f), fontSize = 13.sp)
                    Switch(tp.mirror, { v -> vm.editTp { it.copy(mirror = v) } })
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton({ sliders = !sliders }) { Icon(Icons.Default.Tune, "Settings", tint = if (sliders) C.accent else Color.White) }
                IconButton({ editor = true }) { Icon(Icons.Default.Edit, "Edit script", tint = Color.White) }
            }
        }
    }
    if (editor) ScriptEditor(vm) { editor = false }
}

@Composable
private fun LabeledSlider(label: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(92.dp), fontSize = 12.sp)
        Slider(v, onChange, valueRange = range, modifier = Modifier.weight(1f).height(28.dp))
    }
}

@Composable
fun ScriptEditor(vm: MainViewModel, onClose: () -> Unit) {
    val scripts by vm.scripts.collectAsState()
    val text by vm.tpText.collectAsState()
    var title by remember { mutableStateOf("") }
    var curId by remember { mutableLongStateOf(0L) }
    var drawer by remember { mutableStateOf(false) }
    var pinDialog by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf(vm.portalPin) }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = C.bg) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ drawer = !drawer }) { Icon(Icons.Default.Menu, "Saved scripts") }
                    BasicTextField(
                        title, { title = it }, Modifier.weight(1f),
                        textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                        cursorBrush = SolidColor(C.accent),
                        decorationBox = { inner -> if (title.isEmpty()) Text("Title", color = Color.White.copy(0.4f), fontSize = 18.sp); inner() },
                    )
                    TextButton({ vm.saveScript(curId, title.ifBlank { "Untitled" }, text) }) { Text("Save") }
                    IconButton(onClose) { Icon(Icons.Default.Close, "Close") }
                }
                Row(Modifier.weight(1f)) {
                    if (drawer) LazyColumn(Modifier.width(150.dp).glass().padding(8.dp)) {
                        items(scripts, key = { it.id }) { s ->
                            Row(Modifier.fillMaxWidth().clickable { curId = s.id; title = s.title; vm.tpText.value = s.body }.padding(vertical = 8.dp)) {
                                Text(s.title.ifBlank { "Untitled" }, Modifier.weight(1f), maxLines = 1, fontSize = 14.sp)
                                Icon(Icons.Default.Delete, "Delete", Modifier.size(16.dp).clickable { vm.deleteScript(s) }, tint = Color.White.copy(0.5f))
                            }
                        }
                    }
                    BasicTextField(
                        text, { vm.tpText.value = it },
                        Modifier.weight(1f).fillMaxHeight().padding(start = if (drawer) 8.dp else 0.dp),
                        textStyle = TextStyle(color = Color.White, fontSize = 20.sp, lineHeight = 28.sp),
                        cursorBrush = SolidColor(C.accent),
                    )
                }
                Button({ if (vm.portalPin.isBlank()) pinDialog = true else vm.syncScripts(vm.portalPin) }, Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = C.accent)) {
                    Icon(Icons.Default.Sync, null); Spacer(Modifier.width(8.dp)); Text("Sync from Web Portal")
                }
                TextButton({ pinDialog = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("Change portal PIN", fontSize = 12.sp) }
            }
        }
    }
    if (pinDialog) AlertDialog(
        onDismissRequest = { pinDialog = false },
        title = { Text("Portal PIN") },
        text = { OutlinedTextField(pin, { pin = it }, singleLine = true) },
        confirmButton = { TextButton({ pinDialog = false; vm.syncScripts(pin) }) { Text("Sync") } },
    )
}
