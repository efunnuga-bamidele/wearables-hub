package dev.wearhub

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DevicesScreen(vm: Hub, bluetoothDenied: Boolean, withBluetooth: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    var logOpen by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        if (bluetoothDenied) {
            item { Text("Bluetooth access is needed. Allow Nearby devices for this app in Settings.", color = Ink.Alert) }
        }
        item {
            DevicePanel(
                Source.RING, "R04", vm.ringStatus, vm.ringMessage,
                onConnect = { withBluetooth(vm::connectRing) }, onDisconnect = vm::disconnectRing,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Fact("Battery", vm.ringBattery?.let { "${it.percent}%" + if (it.charging) ", charging" else "" })
                    Fact("Steps today", vm.steps?.steps?.let(::grouped))
                }
                if (vm.syncing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.Ring, trackColor = Ink.Rail)
                    Small("Reading what the ring saved…")
                } else if (vm.ringStatus == Status.ON) {
                    OutlinedButton(vm::refreshRing, Modifier.heightIn(min = 48.dp)) {
                        Glyph(R.drawable.ic_refresh_cw, Ink.Signal, Modifier.padding(end = 8.dp), 18.dp)
                        Text("Read the ring again")
                    }
                }
                Small("The app asks the ring for readings and can start a heart rate measurement. It can't change the ring's settings or software.")
            }
        }
        item {
            DevicePanel(
                Source.BAND, "ACTIV FIT", vm.bandStatus, vm.bandMessage,
                onConnect = { withBluetooth(vm::connectBand) }, onDisconnect = vm::disconnectBand,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Fact("Battery", vm.bandBattery?.let { "$it%" })
                    Fact("Messages heard", grouped(vm.bandPackets))
                }
                Small("The app only listens to the band. To load the band's saved readings and its battery level, connect here, then open FitPro and let it sync.")
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(R.drawable.ic_target, Tone.Steps, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Daily step goal", style = MaterialTheme.typography.titleMedium)
                        Small("${grouped(vm.stepGoal)} steps")
                    }
                    IconButton({ vm.changeStepGoal(-500) }) { Icon(painterResource(R.drawable.ic_minus), "Lower the goal by 500", tint = Ink.Signal) }
                    IconButton({ vm.changeStepGoal(500) }) { Icon(painterResource(R.drawable.ic_plus), "Raise the goal by 500", tint = Ink.Signal) }
                }
            }
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Badge(R.drawable.ic_scroll_text, Ink.Mist, Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Log", style = MaterialTheme.typography.titleMedium)
                        Small("${grouped(vm.log.size)} lines of raw messages, for fault finding")
                    }
                    TextButton({ logOpen = !logOpen }, enabled = vm.log.isNotEmpty()) { Text(if (logOpen) "Hide" else "Show") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.logText())
                            context.startActivity(Intent.createChooser(send, "Share log"))
                        },
                        enabled = vm.log.isNotEmpty(),
                    ) {
                        Glyph(R.drawable.ic_share_2, Ink.Signal, Modifier.padding(end = 8.dp), 18.dp)
                        Text("Share log")
                    }
                    TextButton(vm::clearLog, enabled = vm.log.isNotEmpty()) { Text("Clear log") }
                }
            }
        }
        if (logOpen) {
            items(vm.log.takeLast(100).asReversed()) {
                Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = Ink.Mist)
            }
        }
        item {
            Small("Wearables Hub ${BuildConfig.VERSION_NAME}. Not a medical device. Readings stay on this phone unless you export them, share the log or start a session in Claude Bridge.")
        }
    }
}

@Composable
private fun DevicePanel(
    source: Source, model: String, status: Status, message: String?,
    onConnect: () -> Unit, onDisconnect: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Badge(source.icon, Ink.of(source), Modifier.padding(end = 12.dp), size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text(source.label, style = MaterialTheme.typography.titleLarge)
            Small(
                model + ", " + when (status) {
                    Status.OFF -> "not connected"
                    Status.CONNECTING -> "connecting…"
                    Status.ON -> "connected"
                },
            )
        }
        when (status) {
            Status.OFF -> Button(onConnect, Modifier.heightIn(min = 48.dp)) { Text("Connect") }
            Status.CONNECTING -> OutlinedButton(onDisconnect, Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
            Status.ON -> OutlinedButton(onDisconnect, Modifier.heightIn(min = 48.dp)) { Text("Disconnect") }
        }
    }
    if (status == Status.CONNECTING) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.of(source), trackColor = Ink.Rail)
    message?.let { Small(it, colour = Ink.Alert) }
    content()
}

@Composable
private fun Fact(label: String, value: String?, colour: Color = Ink.Paper) = Column {
    Text(label, style = MaterialTheme.typography.labelMedium, color = Ink.Mist)
    Text(value ?: "–", style = MaterialTheme.typography.headlineSmall, color = if (value == null) Ink.Mist else colour)
}
