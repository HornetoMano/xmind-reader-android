package br.felipe.xmindreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.felipe.xmindreader.prefs.ThemeMode

private data class ThemeOption(val mode: ThemeMode, val description: String)

private val THEME_OPTIONS = listOf(
    ThemeOption(ThemeMode.SYSTEM, "Usar a configuração do sistema (claro/escuro)"),
    ThemeOption(ThemeMode.LIGHT, "Sempre claro"),
    ThemeOption(ThemeMode.DARK, "Sempre escuro"),
)

/** Picker for the app theme; the choice is persisted by the caller. */
@Composable
fun ThemeModeDialog(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tema do aplicativo") },
        text = {
            Column {
                THEME_OPTIONS.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option.mode) }
                            .padding(vertical = 6.dp),
                    ) {
                        RadioButton(
                            selected = current == option.mode,
                            onClick = { onSelect(option.mode) },
                        )
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(option.mode.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                option.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}
