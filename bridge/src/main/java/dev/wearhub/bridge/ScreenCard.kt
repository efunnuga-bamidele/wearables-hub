package dev.wearhub.bridge

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private class AppChoice(val app: String, val name: String)

/** The apps with an icon on the home screen, apart from the ones Claude may never use. */
private fun choices(context: Context): List<AppChoice> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return context.packageManager.queryIntentActivities(launcher, 0)
        .map { AppChoice(it.activityInfo.packageName, it.loadLabel(context.packageManager).toString()) }
        .filter { ScreenRules.mayAllow(it.app) }.distinctBy { it.app }.sortedBy { it.name.lowercase() }
}

@Composable
fun ScreenCard(bridge: Bridge) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant

    val ready = ScreenService.running && bridge.screenApps.isNotEmpty()
    Panel(
        R.drawable.ic_monitor_smartphone, if (ready) Ink.Good else Ink.Mist, "Screen access",
        if (!ScreenService.running) "Off" else if (ready) "Ready for ${bridge.screenApps.size} apps" else "On, no apps chosen",
    ) {
            Text(
                if (!ScreenService.running) "Off. Claude can't see or use the screen."
                else if (bridge.screenApps.isEmpty()) "Switched on, but no apps are allowed yet, so Claude still can't see anything."
                else "Switched on for ${bridge.screenApps.size} apps. In each session Claude still has to ask before it can look, and again before it can tap or type.",
                style = MaterialTheme.typography.bodyMedium, color = quiet,
            )
            OutlinedButton({ context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                Glyph(R.drawable.ic_settings_2, Ink.Signal, Modifier.padding(end = 8.dp))
                Text(if (ScreenService.running) "Switch off in Accessibility settings" else "Switch on in Accessibility settings")
            }
            OutlinedButton({ picking = true }) {
                Glyph(R.drawable.ic_list_checks, Ink.Signal, Modifier.padding(end = 8.dp))
                Text(if (bridge.screenApps.isEmpty()) "Choose the apps Claude may use" else "Allowed apps: ${bridge.screenApps.size}")
            }
            Text(
                "Choose only apps you are happy for Claude to see, and leave out banking, messages and email. " +
                    "A picture shows the whole screen, including any notification that pops up. " +
                    "If Android says the setting is restricted, open Settings, Apps, Claude Bridge, the menu at the top, then Allow restricted settings.",
                style = MaterialTheme.typography.bodySmall, color = quiet,
            )
    }
    if (picking) {
        val all = remember { choices(context) }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Apps Claude may see and use") },
            text = {
                LazyColumn {
                    items(all, key = { it.app }) { choice ->
                        val on = choice.app in bridge.screenApps
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(on, role = Role.Checkbox) { bridge.allowScreenApp(choice.app, it) },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(on, null)
                            Text(choice.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ picking = false }) { Text("Done") } },
        )
    }
}
