package br.felipe.xmindreader.ui

import android.app.Activity
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.felipe.xmindreader.BuildConfig
import br.felipe.xmindreader.model.XmindDocument
import br.felipe.xmindreader.model.XmindTopic
import br.felipe.xmindreader.parser.XmindParser
import br.felipe.xmindreader.prefs.AppPreferences
import br.felipe.xmindreader.prefs.ThemeMode
import br.felipe.xmindreader.prefs.ViewMode
import br.felipe.xmindreader.ui.mindmap.MindMapView
import br.felipe.xmindreader.update.UpdateCheckResult
import br.felipe.xmindreader.update.UpdateChecker
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

private const val SAMPLE_ASSET = "samples/exemplo-novo.xmind"
private const val SAMPLE_NAME = "exemplo-novo.xmind (exemplo incluído)"

/**
 * Root screen: pick (or VIEW-intent) an .xmind file, parse it off the main
 * thread, and show the topic tree as an expandable outline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XmindReaderApp(
    initialUri: Uri? = null,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var document by remember { mutableStateOf<XmindDocument?>(null) }
    var fileName by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedTopic by remember { mutableStateOf<XmindTopic?>(null) }

    var viewMode by remember { mutableStateOf(AppPreferences.loadViewMode(context)) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }

    /** Map mode takes the whole screen: no app bar, no controls, no system bars. */
    val isMapFullscreen = viewMode == ViewMode.MAP && document != null

    fun selectViewMode(mode: ViewMode) {
        viewMode = mode
        AppPreferences.saveViewMode(context, mode)
    }

    var sheetIndex by remember(document) { mutableIntStateOf(0) }
    var query by remember(document) { mutableStateOf("") }

    val sheet = document?.sheets?.getOrNull(sheetIndex)
    var expandedIds by remember(document, sheetIndex) {
        mutableStateOf(sheet?.root?.let(::initialExpandedIds) ?: emptySet())
    }

    fun parseInBackground(open: () -> InputStream?, displayName: String) {
        scope.launch {
            isLoading = true
            error = null
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val stream = open()
                        ?: throw IllegalStateException("Não foi possível abrir o arquivo selecionado.")
                    stream.use { XmindParser.parse(it) }
                }
                document = parsed
                fileName = displayName
                sheetIndex = 0
                selectedTopic = null
            } catch (e: Exception) {
                document = null
                fileName = displayName
                error = e.message ?: "Erro inesperado ao ler o arquivo .xmind."
            } finally {
                isLoading = false
            }
        }
    }

    /**
     * Checks GitHub Releases for a newer version.
     * Manual checks always show the result dialog; the automatic (launch)
     * check only interrupts the user when an update is actually available.
     */
    fun checkUpdates(manual: Boolean) {
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                UpdateChecker.checkLatest(BuildConfig.VERSION_NAME)
            }
            checkingUpdate = false
            if (result !is UpdateCheckResult.Failed) {
                AppPreferences.saveLastUpdateCheck(context)
            }
            if (manual || result is UpdateCheckResult.Available) {
                updateResult = result
            }
        }
    }

    fun openUri(uri: Uri): InputStream? =
        if (uri.scheme == "file") {
            uri.path?.let { FileInputStream(File(it)) }
        } else {
            context.contentResolver.openInputStream(uri)
        }

    fun displayNameOf(uri: Uri): String {
        var name: String? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
            }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "arquivo.xmind"
    }

    // .xmind has no standard Android mime type (often application/octet-stream),
    // so accept any file here and let the parser validate the content.
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) parseInBackground({ openUri(uri) }, displayNameOf(uri))
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null) parseInBackground({ openUri(initialUri) }, displayNameOf(initialUri))
    }

    // Automatic update check: at most once a day, silent unless something new exists.
    LaunchedEffect(Unit) {
        if (AppPreferences.shouldAutoCheck(context)) checkUpdates(manual = false)
    }

    // Fullscreen map: hide the system bars (swipe temporarily reveals them).
    DisposableEffect(isMapFullscreen) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isMapFullscreen) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (isMapFullscreen) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // System back in fullscreen map returns to the outline instead of leaving the app.
    BackHandler(enabled = isMapFullscreen) {
        selectViewMode(ViewMode.LIST)
    }

    Scaffold(
        topBar = {
            if (!isMapFullscreen) {
                TopAppBar(title = { Text("Leitor XMind") })
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(
                    horizontal = if (isMapFullscreen) 0.dp else 16.dp,
                    vertical = if (isMapFullscreen) 0.dp else 12.dp,
                ),
        ) {
          if (!isMapFullscreen) {
            Row {
                Button(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                    Text("Abrir .xmind")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { parseInBackground({ context.assets.open(SAMPLE_ASSET) }, SAMPLE_NAME) },
                ) {
                    Text("Abrir exemplo")
                }
                if (isLoading) {
                    Spacer(Modifier.width(16.dp))
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
            }

            Row {
                androidx.compose.material3.TextButton(onClick = { showThemeDialog = true }) {
                    Text("Tema: ${themeMode.label}")
                }
                androidx.compose.material3.TextButton(
                    onClick = { checkUpdates(manual = true) },
                    enabled = !checkingUpdate,
                ) {
                    Text(if (checkingUpdate) "Verificando…" else "Verificar atualizações")
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Aceita o formato atual (content.json) e o legado do XMind ≤ 8 (content.xml).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            error?.let { message ->
                Spacer(Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(message, Modifier.padding(12.dp))
                }
            }
          } // if (!isMapFullscreen) — header controls

            val doc = document
            if (doc != null && sheet != null) {
              if (!isMapFullscreen) {
                Spacer(Modifier.height(14.dp))
                Text(fileName.orEmpty(), style = MaterialTheme.typography.titleSmall)
                Text(
                    "${doc.sheets.size} planilha(s) • ${sheet.root.countTopics()} tópico(s) nesta planilha",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ThumbnailPreview(doc.thumbnailPng)

                if (doc.sheets.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow {
                        itemsIndexed(doc.sheets) { index, s ->
                            FilterChip(
                                selected = index == sheetIndex,
                                onClick = { sheetIndex = index },
                                label = { Text(s.title) },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row {
                    FilterChip(
                        selected = viewMode == ViewMode.LIST,
                        onClick = {
                            viewMode = ViewMode.LIST
                            AppPreferences.saveViewMode(context, ViewMode.LIST)
                        },
                        label = { Text("Lista") },
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = viewMode == ViewMode.MAP,
                        onClick = {
                            viewMode = ViewMode.MAP
                            AppPreferences.saveViewMode(context, ViewMode.MAP)
                        },
                        label = { Text("Mapa") },
                    )
                }
              } // if (!isMapFullscreen) — file header, thumbnail, sheet chips, mode toggle

                if (viewMode == ViewMode.LIST) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Buscar nos tópicos...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()

                    val searching = query.isNotBlank()
                    // While searching, matching topics and their ancestors are
                    // shown fully expanded regardless of the collapse state.
                    val rows = flattenVisible(sheet.root, expandedIds, query)
                    if (rows.isEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Text("Nenhum tópico encontrado para \"$query\".")
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            items(rows, key = { it.topic.id }) { row ->
                                TopicRow(
                                    row = row,
                                    expanded = searching || row.topic.id in expandedIds,
                                    onToggle = {
                                        expandedIds = if (row.topic.id in expandedIds) {
                                            expandedIds - row.topic.id
                                        } else {
                                            expandedIds + row.topic.id
                                        }
                                    },
                                    onClick = { selectedTopic = row.topic },
                                )
                            }
                        }
                    }
                } else {
                    // Fullscreen visual map: pan/zoom canvas filling the screen,
                    // with back-to-list and sheet switching overlaid on top.
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        MindMapView(
                            root = sheet.root,
                            selectedTopic = selectedTopic,
                            onTopicClick = { selectedTopic = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .padding(8.dp),
                        ) {
                            Button(onClick = { selectViewMode(ViewMode.LIST) }) {
                                Text("← Lista")
                            }
                            if (doc.sheets.size > 1) {
                                Spacer(Modifier.width(8.dp))
                                LazyRow(Modifier.weight(1f)) {
                                    itemsIndexed(doc.sheets) { index, s ->
                                        FilterChip(
                                            selected = index == sheetIndex,
                                            onClick = { sheetIndex = index },
                                            label = { Text(s.title) },
                                            modifier = Modifier.padding(end = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (!isLoading && error == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "Abra um arquivo .xmind para ver a árvore de tópicos aqui.\n" +
                            "Toque em um tópico para ver notas, rótulos, marcadores e imagem.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    selectedTopic?.let { topic ->
        TopicDetailDialog(
            topic = topic,
            resources = document?.resources.orEmpty(),
            onDismiss = { selectedTopic = null },
        )
    }

    if (showThemeDialog) {
        ThemeModeDialog(
            current = themeMode,
            onSelect = { mode ->
                onThemeModeChange(mode)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    updateResult?.let { result ->
        UpdateResultDialog(result = result, onDismiss = { updateResult = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThumbnailPreview(thumbnailPng: ByteArray?) {
    if (thumbnailPng == null) return
    var expanded by remember(thumbnailPng) { mutableStateOf(false) }
    val bitmap = remember(thumbnailPng) {
        runCatching { BitmapFactory.decodeByteArray(thumbnailPng, 0, thumbnailPng.size) }.getOrNull()
    } ?: return

    Spacer(Modifier.height(10.dp))
    Card(onClick = { expanded = !expanded }) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Miniatura do mapa mental",
            modifier = Modifier
                .fillMaxWidth()
                .height(if (expanded) 320.dp else 150.dp),
            contentScale = ContentScale.Crop,
        )
    }
    Text(
        if (expanded) "Miniatura do arquivo (toque para reduzir)" else "Miniatura do arquivo (toque para ampliar)",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopicRow(
    row: VisibleTopicRow,
    expanded: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    val topic = row.topic
    val indent = 4.dp + (row.depth * 20).dp
    Surface(
        onClick = onClick,
        color = if (row.depth == 0) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = indent, end = 8.dp, top = 4.dp, bottom = 4.dp),
        ) {
            if (topic.hasChildren) {
                androidx.compose.material3.TextButton(
                    onClick = onToggle,
                    modifier = Modifier.size(36.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) {
                    Text(if (expanded) "▾" else "▸", fontSize = 18.sp)
                }
            } else {
                Spacer(Modifier.size(36.dp))
            }

            Column(Modifier.weight(1f)) {
                Text(
                    topic.title,
                    fontWeight = if (row.depth == 0) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val badges = buildList {
                    row.kind.label?.let(::add)
                    if (!topic.notes.isNullOrBlank()) add("com nota")
                    if (topic.labels.isNotEmpty()) add(topic.labels.joinToString(" • "))
                    if (topic.markers.isNotEmpty()) add(topic.markers.joinToString(", "))
                    if (topic.imageRef != null) add("imagem")
                    if (!topic.hyperlink.isNullOrBlank()) add("link")
                }
                if (badges.isNotEmpty()) {
                    Text(
                        badges.joinToString("  •  "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// -- Tree flattening -----------------------------------------------------------

internal enum class TopicKind(val label: String?) {
    ATTACHED(null),
    DETACHED("flutuante"),
    SUMMARY("resumo"),
}

internal data class VisibleTopicRow(
    val topic: XmindTopic,
    val depth: Int,
    val kind: TopicKind,
)

/** Root and its first level start expanded so the structure is visible at once. */
internal fun initialExpandedIds(root: XmindTopic): Set<String> {
    val ids = mutableSetOf<String>()
    fun walk(topic: XmindTopic, depth: Int) {
        if (depth < 2) ids += topic.id
        topic.allChildren.forEach { walk(it, depth + 1) }
    }
    walk(root, 0)
    return ids
}

/**
 * Flattens the tree to the rows currently visible: children of collapsed
 * topics are hidden. With a non-blank [query], only matches and their
 * ancestors are returned (fully expanded).
 */
internal fun flattenVisible(
    root: XmindTopic,
    expandedIds: Set<String>,
    query: String,
): List<VisibleTopicRow> {
    val needle = query.trim().lowercase()
    val forcedVisible: Set<String>? = if (needle.isEmpty()) {
        null
    } else {
        val visible = mutableSetOf<String>()
        fun collect(topic: XmindTopic, path: List<XmindTopic>) {
            val haystacks = listOf(topic.title, topic.notes.orEmpty()) + topic.labels + topic.markers
            if (haystacks.any { it.contains(needle, ignoreCase = true) }) {
                visible += topic.id
                path.forEach { visible += it.id }
            }
            topic.allChildren.forEach { collect(it, path + topic) }
        }
        collect(root, emptyList())
        visible
    }

    val rows = mutableListOf<VisibleTopicRow>()
    fun walk(topic: XmindTopic, depth: Int, kind: TopicKind) {
        if (forcedVisible != null && topic.id !in forcedVisible) return
        rows += VisibleTopicRow(topic, depth, kind)
        if (forcedVisible != null || topic.id in expandedIds) {
            topic.children.forEach { walk(it, depth + 1, TopicKind.ATTACHED) }
            topic.summaryChildren.forEach { walk(it, depth + 1, TopicKind.SUMMARY) }
            topic.detachedChildren.forEach { walk(it, depth + 1, TopicKind.DETACHED) }
        }
    }
    walk(root, 0, TopicKind.ATTACHED)
    return rows
}
