package com.localnote.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsDialog(settings: Settings, update: ((Settings) -> Settings) -> Unit, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("App theme")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppTheme.entries.forEach { theme ->
                        FilterChip(
                            selected = settings.theme == theme,
                            onClick = { update { it.copy(theme = theme) } },
                            label = { Text(theme.name) },
                        )
                    }
                }
                SettingToggle("Dark paper", settings.darkPaper) { enabled -> update { it.copy(darkPaper = enabled) } }
                SettingToggle("Invert PDF artwork", settings.invertPdf) { enabled -> update { it.copy(invertPdf = enabled) } }
                SettingToggle("Palm rejection", settings.palmRejection) { enabled -> update { it.copy(palmRejection = enabled) } }
                SettingToggle("Finger drawing", settings.fingerDraw) { enabled -> update { it.copy(fingerDraw = enabled) } }
                SettingToggle("Two- and three-finger undo and redo", settings.historyGestures) { enabled ->
                    update { it.copy(historyGestures = enabled) }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Done") } },
    )
}

@Composable
private fun SettingToggle(label: String, enabled: Boolean, update: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = update),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = null)
    }
}
