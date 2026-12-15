package br.felipe.xmindreader.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.felipe.xmindreader.model.XmindTopic
import br.felipe.xmindreader.parser.XmindResources

/** Detail view for a single topic: notes, labels, markers, link and image. */
@Composable
fun TopicDetailDialog(
    topic: XmindTopic,
    resources: Map<String, ByteArray>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val imageBytes = remember(topic.id, resources) {
        XmindResources.lookup(resources, topic.imageRef)
    }
    val bitmap = remember(imageBytes) {
        imageBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(topic.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Imagem do tópico",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.height(12.dp))
                }

                DetailSection("Notas", topic.notes)
                if (topic.labels.isNotEmpty()) {
                    DetailSection("Rótulos", topic.labels.joinToString(", "))
                }
                if (topic.markers.isNotEmpty()) {
                    DetailSection("Marcadores", topic.markers.joinToString(", "))
                }
                if (topic.children.isNotEmpty()) {
                    DetailSection("Subtópicos diretos", topic.children.size.toString())
                }
                if (topic.detachedChildren.isNotEmpty()) {
                    DetailSection(
                        "Tópicos flutuantes",
                        topic.detachedChildren.joinToString(", ") { it.title },
                    )
                }
                if (topic.summaryChildren.isNotEmpty()) {
                    DetailSection(
                        "Tópicos de resumo",
                        topic.summaryChildren.joinToString(", ") { it.title },
                    )
                }

                if (topic.notes.isNullOrBlank() && topic.labels.isEmpty() &&
                    topic.markers.isEmpty() && bitmap == null
                ) {
                    Text(
                        "Sem notas, rótulos, marcadores ou imagem neste tópico.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!topic.hyperlink.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(topic.hyperlink)),
                                )
                            }.onFailure {
                                Toast.makeText(context, "Não foi possível abrir o link.", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Text("Abrir link: ${topic.hyperlink}")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

@Composable
private fun DetailSection(title: String, body: String?) {
    if (body.isNullOrBlank()) return
    Spacer(Modifier.height(10.dp))
    Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
    Text(body, style = MaterialTheme.typography.bodyMedium)
}
