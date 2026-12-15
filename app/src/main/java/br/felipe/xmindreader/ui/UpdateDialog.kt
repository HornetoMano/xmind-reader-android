package br.felipe.xmindreader.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import br.felipe.xmindreader.update.UpdateCheckResult

/**
 * Shows the outcome of a GitHub Releases update check:
 * available update (with download / release links), up-to-date, or failure.
 */
@Composable
fun UpdateResultDialog(
    result: UpdateCheckResult,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "Não foi possível abrir o link.", Toast.LENGTH_SHORT).show()
        }
        onDismiss()
    }

    when (result) {
        is UpdateCheckResult.Available -> {
            val update = result.update
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Atualização disponível") },
                text = {
                    Text(
                        buildString {
                            appendLine("Nova versão ${update.versionName} (${update.tagName}) disponível no GitHub.")
                            appendLine()
                            if (update.releaseName.isNotBlank()) appendLine(update.releaseName)
                            appendLine("Sua versão atual: ${result.currentVersion}")
                            if (update.publishedAt.isNotBlank()) {
                                appendLine("Publicada em: ${update.publishedAt}")
                            }
                        }.trim(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { openUrl(update.apkUrl ?: update.releaseUrl) }) {
                        Text(if (update.apkUrl != null) "Baixar APK" else "Ver release")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Agora não") }
                },
            )
        }

        is UpdateCheckResult.UpToDate -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Tudo atualizado") },
            text = {
                Text(
                    "Nenhuma versão mais nova encontrada no GitHub.\n" +
                        "Sua versão: ${result.currentVersion}" +
                        (result.latestTag?.let { "\nÚltima no GitHub: $it" } ?: ""),
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("OK") }
            },
        )

        is UpdateCheckResult.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Não foi possível verificar") },
            text = { Text(result.message) },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Fechar") }
            },
        )
    }
}
