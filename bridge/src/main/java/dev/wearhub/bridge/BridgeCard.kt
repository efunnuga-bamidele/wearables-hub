package dev.wearhub.bridge

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun BridgeCard(bridge: Bridge) {
    val context = LocalContext.current
    var setup by remember { mutableStateOf("") }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) bridge.chooseFolder(uri)
    }
    // The session starts either way; without notifications, approvals are answered in the app
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bridge.start() }

    val live = bridge.state == BridgeState.CONNECTED
    Panel(
        R.drawable.ic_link, if (live) Ink.Good else if (bridge.state == BridgeState.OFF) Ink.Mist else Ink.Signal, "Session",
        when (bridge.state) {
            BridgeState.OFF -> "Off"
            BridgeState.STARTING -> "Starting…"
            BridgeState.WAITING -> "Waiting for Claude"
            BridgeState.CONNECTED -> "Connected"
        },
    ) {
            Text(
                when (bridge.state) {
                    BridgeState.OFF -> "Off. Nothing can reach this app until you start one."
                    BridgeState.STARTING -> "Starting…"
                    BridgeState.WAITING -> "Copy the session code and paste it to Claude. Keep it private: it works until this session ends."
                    BridgeState.CONNECTED -> "Connected. It closes by itself after 30 minutes."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            bridge.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            bridge.ask?.let { ask ->
                Text(ask.title, style = MaterialTheme.typography.titleMedium)
                Text(ask.detail)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { bridge.answer(ask.id, true) }) { Text("Approve") }
                    OutlinedButton(onClick = { bridge.answer(ask.id, false) }) { Text("Refuse") }
                }
            }

            if (!bridge.relayReady) {
                OutlinedTextField(
                    setup, { setup = it }, Modifier.fillMaxWidth(),
                    label = { Text("Setup code from Claude") }, singleLine = true,
                )
                Button(onClick = { bridge.saveRelay(setup) }, enabled = setup.isNotBlank()) { Text("Save") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bridge.state == BridgeState.OFF) {
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else bridge.start()
                        }) {
                            Glyph(R.drawable.ic_play, Ink.OnSignal, Modifier.padding(end = 8.dp))
                            Text("Start session")
                        }
                    } else {
                        bridge.code?.let { code -> Button(onClick = { copy(context, code) }) {
                            Glyph(R.drawable.ic_copy, Ink.OnSignal, Modifier.padding(end = 8.dp))
                            Text("Copy code")
                        } }
                        OutlinedButton(onClick = { bridge.stop("You stopped the session") }) {
                            Glyph(R.drawable.ic_square, Ink.Signal, Modifier.padding(end = 8.dp))
                            Text("Stop")
                        }
                    }
                }
                OutlinedButton(onClick = { pickFolder.launch(null) }) {
                    Glyph(R.drawable.ic_folder, Ink.Signal, Modifier.padding(end = 8.dp))
                    Text(bridge.folderName?.let { "Shared folder: $it" } ?: "Choose a shared folder (optional)")
                }
            }
            bridge.activity.takeLast(6).asReversed().forEach {
                Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = Ink.Mist)
            }
            Text(
                "If the phone stops answering during a session, set Claude Bridge to \"No restrictions\" under Settings, Apps, Claude Bridge, Battery saver.",
                style = MaterialTheme.typography.bodySmall, color = Ink.Mist,
            )
    }
}

private fun copy(context: Context, code: String) {
    val clip = ClipData.newPlainText("Session code", code)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}
