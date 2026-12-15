package br.felipe.xmindreader

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import br.felipe.xmindreader.prefs.AppPreferences
import br.felipe.xmindreader.prefs.ThemeMode
import br.felipe.xmindreader.ui.XmindReaderApp

/**
 * Single-activity app.
 *
 * Entry points:
 *  - launcher icon
 *  - "Open with" / VIEW intent for .xmind files (see AndroidManifest.xml),
 *    passed in as [initialUri]
 *
 * The theme mode (system/light/dark) is persisted in SharedPreferences and
 * applied here so the whole activity — including dialogs — follows it.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialUri: Uri? = intent?.takeIf { it.action == android.content.Intent.ACTION_VIEW }?.data

        setContent {
            var themeMode by remember {
                mutableStateOf(AppPreferences.loadThemeMode(this@MainActivity))
            }
            val useDarkTheme = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val colorScheme = if (useDarkTheme) {
                    darkColorScheme(
                        primary = Color(0xFF90CAF9),
                        onPrimary = Color(0xFF0D47A1),
                        secondary = Color(0xFF80CBC4),
                        background = Color(0xFF131313),
                        surface = Color(0xFF1E1E1E),
                    )
                } else {
                    lightColorScheme(
                        primary = Color(0xFF1565C0),
                        onPrimary = Color.White,
                        secondary = Color(0xFF00897B),
                        background = Color(0xFFF7F9FC),
                        surface = Color.White,
                    )
                }

            // Paint the system bars with the theme background instead of the
            // platform theme's default white, and match icon tint to the theme.
            val view = LocalView.current
            SideEffect {
                val window = (view.context as Activity).window
                window.statusBarColor = colorScheme.background.toArgb()
                window.navigationBarColor = colorScheme.background.toArgb()
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !useDarkTheme
                    isAppearanceLightNavigationBars = !useDarkTheme
                }
            }

            MaterialTheme(colorScheme = colorScheme) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    XmindReaderApp(
                        initialUri = initialUri,
                        themeMode = themeMode,
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            AppPreferences.saveThemeMode(this@MainActivity, mode)
                        },
                    )
                }
            }
        }
    }
}
