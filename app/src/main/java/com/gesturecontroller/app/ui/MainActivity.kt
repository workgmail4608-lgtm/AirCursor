package com.gesturecontroller.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.gesturecontroller.app.data.GestureBus
import com.gesturecontroller.app.vision.CameraGestureService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ControllerDashboard()
                }
            }
        }
    }
}

@Composable
fun ControllerDashboard() {
    val context = LocalContext.current
    val cameraRunning by GestureBus.isCameraServiceRunning.collectAsState()
    val accessibilityRunning by GestureBus.isAccessibilityRunning.collectAsState()
    val currentMode by GestureBus.currentMode.collectAsState()
    val lastAction by GestureBus.lastActionLabel.collectAsState()
    val settings by GestureBus.settings.collectAsState()
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPerm = results[Manifest.permission.CAMERA] == true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "AirCursor",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mode: $currentMode", fontWeight = FontWeight.SemiBold)
                Text("Last Action: $lastAction", style = MaterialTheme.typography.bodyMedium)
            }
        }
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("1. Camera Permission", fontWeight = FontWeight.SemiBold)
                    Text(if (hasCameraPerm) "Granted" else "Required for hand tracking")
                }
                if (!hasCameraPerm) {
                    Button(onClick = {
                        val perms = buildList {
                            add(Manifest.permission.CAMERA)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        permissionLauncher.launch(perms)
                    }) { Text("Grant") }
                }
            }
        }
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("2. System Control Service", fontWeight = FontWeight.SemiBold)
                    Text(if (accessibilityRunning) "Enabled" else "Enable in Accessibility Settings")
                }
                Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text(if (accessibilityRunning) "Settings" else "Enable") }
            }
        }
        Button(
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = hasCameraPerm,
            onClick = {
                val intent = Intent(context, CameraGestureService::class.java)
                if (cameraRunning) context.stopService(intent)
                else ContextCompat.startForegroundService(context, intent)
            }
        ) {
            Text(if (cameraRunning) "Stop Gesture Controller" else "Start Gesture Controller")
        }
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Cursor Sensitivity: ${"%.1f".format(settings.sensitivity)}x",
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = settings.sensitivity,
                    onValueChange = { v ->
                        GestureBus.updateSettings { it.copy(sensitivity = v) }
                    },
                    valueRange = 0.7f..1.6f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mirror X (Front Camera)")
                    Switch(
                        checked = settings.mirrorX,
                        onCheckedChange = { m ->
                            GestureBus.updateSettings { it.copy(mirrorX = m) }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Wave Swipes")
                    Switch(
                        checked = settings.enableSwipes,
                        onCheckedChange = { s ->
                            GestureBus.updateSettings { it.copy(enableSwipes = s) }
                        }
                    )
                }
            }
        }
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Gesture Guide", fontWeight = FontWeight.SemiBold)
                Text("• Open Palm (hold 1s): Toggle Standby / Active")
                Text("• Index Finger: Move floating cursor")
                Text("• Thumb + Index Pinch: Tap")
                Text("• Thumb + Middle Pinch: System Back")
                Text("• Peace Sign (hold 0.7s): System Home")
                Text("• Closed Fist (hold 0.7s): Play / Pause Media")
                Text("• Fast Wave (Up/Down/Left/Right): Scroll / Swipe")
            }
        }
    }
}
