package dev.wearhub

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wearhub.bridge.Bridge
import dev.wearhub.bridge.BridgeCard

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so ask for light status icons whatever the phone's theme is
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val app = application as WearApp
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF5FE0C8),
                    onPrimary = Color(0xFF00382F),
                    background = Color(0xFF0E1416),
                    surface = Color(0xFF0E1416),
                    surfaceContainerHighest = Color(0xFF1A2326),
                ),
            ) {
                Surface(Modifier.fillMaxSize()) { HubScreen(app.hub, app.bridge) }
            }
        }
    }
}

@Composable
private fun HubScreen(vm: Hub, bridge: Bridge) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) pending?.invoke()
        pending = null
    }
    fun withBluetooth(action: () -> Unit) {
        val granted = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pending = action
            ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        item {
            Text("Wearables Hub", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        }
        if (denied) {
            item {
                Text(
                    "Bluetooth access is needed. Allow Nearby devices for this app in Settings.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item {
            DeviceCard(
                "Ring", "R04", vm.ringStatus, vm.ringMessage,
                onConnect = { withBluetooth(vm::connectRing) }, onDisconnect = vm::disconnectRing,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Metric(
                        "Battery", vm.ringBattery?.let { "${it.percent}%" },
                        if (vm.ringBattery?.charging == true) "charging" else "",
                    )
                    Metric(
                        "Steps today", vm.steps?.steps?.toString(),
                        vm.steps?.let { "%.2f km".format(it.metres / 1000.0) } ?: "",
                    )
                    Metric(
                        "Heart rate", vm.heartRate?.toString(),
                        if (vm.measuring && vm.heartRate == null) "measuring…" else "bpm",
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { if (vm.measuring) vm.stopHeartRate() else vm.startHeartRate() },
                        enabled = vm.ringStatus == Status.ON,
                    ) { Text(if (vm.measuring) "Stop" else "Measure heart rate") }
                    OutlinedButton(onClick = vm::refreshRing, enabled = vm.ringStatus == Status.ON) { Text("Refresh") }
                }
            }
        }
        item {
            DeviceCard(
                "Band", "ACTIV FIT", vm.bandStatus, vm.bandMessage,
                onConnect = { withBluetooth(vm::connectBand) }, onDisconnect = vm::disconnectBand,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    Metric("Battery", vm.bandBattery?.let { "$it%" }, "")
                    Metric("Captured", vm.bandPackets.toString(), "messages")
                }
                Button(onClick = vm::startCapture, enabled = vm.bandStatus == Status.ON && !vm.capturing) {
                    Text(if (vm.capturing) "Listening…" else "Start capture")
                }
                Text(
                    "Capture only listens. While it runs, open FitPro and sync, then come back here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { BridgeCard(bridge) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Log (${vm.log.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = vm::clearLog, enabled = vm.log.isNotEmpty()) { Text("Clear") }
                TextButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, vm.logText())
                        context.startActivity(Intent.createChooser(send, "Share log"))
                    },
                    enabled = vm.log.isNotEmpty(),
                ) { Text("Share") }
            }
        }
        items(vm.log.takeLast(100).asReversed()) {
            Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
        }
        item {
            Text(
                "Not a medical device. Readings stay on this phone unless you share the log or open a bridge session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceCard(
    title: String,
    model: String,
    status: Status,
    message: String?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        model,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (status) {
                    Status.OFF -> Button(onClick = onConnect) { Text("Connect") }
                    Status.CONNECTING -> OutlinedButton(onClick = onDisconnect) { Text("Cancel") }
                    Status.ON -> OutlinedButton(onClick = onDisconnect) { Text("Disconnect") }
                }
            }
            if (status == Status.CONNECTING) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            content()
        }
    }
}

@Composable
private fun Metric(label: String, value: String?, unit: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "–", style = MaterialTheme.typography.headlineSmall)
        Text(unit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
