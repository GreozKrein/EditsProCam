package com.editsprocam

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.editsprocam.ui.*

@UnstableApi
class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            EditsTheme {
                val perms = buildList {
                    add(Manifest.permission.CAMERA)
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }.toTypedArray()
                var granted by remember {
                    mutableStateOf(perms.take(2).all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED })
                }
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
                    granted = r[Manifest.permission.CAMERA] == true
                }
                LaunchedEffect(Unit) { if (!granted) launcher.launch(perms) }

                var screen by remember { mutableStateOf("camera") }
                if (!granted) {
                    Column(Modifier.fillMaxSize().background(C.bg), Arrangement.Center, Alignment.CenterHorizontally) {
                        Text("Camera and microphone access is required")
                        Button({ launcher.launch(perms) }, Modifier.padding(16.dp), colors = ButtonDefaults.buttonColors(containerColor = C.accent)) { Text("Grant access") }
                    }
                } else if (screen == "camera") {
                    CameraScreen(vm) { screen = "timeline" }
                } else {
                    TimelineScreen(vm) { screen = "camera" }
                }
            }
        }
    }
}
