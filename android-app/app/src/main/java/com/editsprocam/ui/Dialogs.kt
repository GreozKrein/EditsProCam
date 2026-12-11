package com.editsprocam.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.editsprocam.MainViewModel
import com.editsprocam.data.ClipEntity
import com.editsprocam.net.Wifi
import java.io.File

@UnstableApi
@Composable
fun ClipPreviewDialog(c: ClipEntity, onDismiss: () -> Unit, onSave: () -> Unit) {
    val ctx = LocalContext.current
    val exo = remember { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(Uri.fromFile(File(c.path)))); prepare(); playWhenReady = true } }
    DisposableEffect(Unit) { onDispose { exo.release() } }
    Dialog(onDismiss) {
        Column(Modifier.glass().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AndroidView({ PlayerView(it).apply { this.player = exo } }, Modifier.fillMaxWidth().aspectRatio(9f / 16f, matchHeightConstraintsFirst = false).heightIn(max = 460.dp))
            Spacer(Modifier.height(10.dp))
            Button(onSave, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = C.accent)) { Text("Save Single Take to Gallery") }
        }
    }
}

@Composable
fun WifiDialog(url: String, onDismiss: () -> Unit, onStop: () -> Unit) {
    val qr = remember(url) { Wifi.qr(url).asImageBitmap() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141418),
        title = { Text("Wi-Fi PC Transfer") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Image(qr, "QR", Modifier.size(200.dp))
                Spacer(Modifier.height(8.dp))
                Text(url, fontSize = 18.sp, color = C.accent)
                Text("Open on a PC in the same Wi-Fi network", fontSize = 12.sp, color = Color.White.copy(0.6f))
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onStop) { Text("Stop sharing") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(vm: MainViewModel) {
    val info by vm.update.collectAsState()
    val progress by vm.updateProgress.collectAsState()
    val i = info ?: return
    ModalBottomSheet(
        onDismissRequest = { if (progress == null) vm.dismissUpdate() },
        containerColor = Color(0xFF141418),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Update available · v${i.versionName}", fontSize = 20.sp)
            if (i.changelog.isNotBlank()) Text(i.changelog.take(1200), fontSize = 13.sp, color = Color.White.copy(0.7f))
            progress?.let { LinearProgressIndicator(progress = { it }, Modifier.fillMaxWidth(), color = C.accent) }
            Button({ vm.downloadUpdate() }, Modifier.fillMaxWidth(), enabled = progress == null, colors = ButtonDefaults.buttonColors(containerColor = C.accent)) {
                Text(if (progress == null) "Update Now" else "Downloading…")
            }
        }
    }
}
