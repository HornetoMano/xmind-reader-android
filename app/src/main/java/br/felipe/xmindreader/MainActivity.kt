package br.felipe.xmindreader

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import br.felipe.xmindreader.ui.XmindReaderApp

/**
 * Single-activity app.
 *
 * Entry points:
 *  - launcher icon
 *  - "Open with" / VIEW intent for .xmind files (see AndroidManifest.xml),
 *    passed in as [initialUri]
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialUri: Uri? = intent?.takeIf { it.action == android.content.Intent.ACTION_VIEW }?.data

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1565C0),
                    onPrimary = Color.White,
                    secondary = Color(0xFF00897B),
                    background = Color(0xFFF7F9FC),
                    surface = Color.White,
                ),
            ) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    XmindReaderApp(initialUri = initialUri)
                }
            }
        }
    }
}
