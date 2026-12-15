package br.felipe.xmindreader.ui.mindmap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.felipe.xmindreader.model.XmindTopic

private const val MIN_SCALE = 0.12f
private const val MAX_SCALE = 4f

/**
 * Visual (map) navigation mode: the whole sheet as a pannable/zoomable
 * canvas of nodes and connecting curves, instead of the topic outline.
 *
 * - Drag with one finger to pan, pinch to zoom (or use the +/− buttons).
 * - Tap a node to open its details (same dialog as the list mode).
 * - The "⌂" button fits the entire map back into the viewport.
 */
@Composable
fun MindMapView(
    root: XmindTopic,
    selectedTopic: XmindTopic?,
    onTopicClick: (XmindTopic) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val unitPx = with(density) { 1.dp.toPx() }
    val fontScale = density.fontScale

    // Measure every title with the real text layout first, so each node
    // grows to fit its text (wrapped, up to a max width) instead of
    // clipping/ellipsizing it. Sizes feed the layout engine below.
    val textMeasurer = rememberTextMeasurer()
    val depthById = remember(root) {
        val depths = mutableMapOf<String, Int>()
        fun walk(topic: XmindTopic, depth: Int) {
            if (topic.id !in depths) depths[topic.id] = depth
            topic.allChildren.forEach { walk(it, depth + 1) }
        }
        walk(root, 0)
        depths
    }
    val nodeSizesById = remember(root, unitPx, fontScale) {
        root.flatten().distinctBy { it.id }.associate { topic ->
            val measured = textMeasurer.measure(
                text = AnnotatedString(topic.title.ifBlank { "(sem título)" }),
                style = TextStyle(
                    fontSize = 13.sp,
                    color = Color.Black, // color does not affect measured size
                    fontWeight = if ((depthById[topic.id] ?: 0) == 0) FontWeight.Bold else FontWeight.Normal,
                ),
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Clip,
                constraints = Constraints(
                    maxWidth = (260 * unitPx).toInt().coerceAtLeast(1),
                    maxHeight = Int.MAX_VALUE,
                ),
            )
            topic.id to NodeSize(
                width = (measured.size.width / unitPx + 32f).coerceIn(96f, 292f),
                height = (measured.size.height / unitPx + 24f).coerceAtLeast(42f),
            )
        }
    }
    val layout = remember(root, nodeSizesById) {
        MindMapLayoutEngine.layout(root) { topic ->
            nodeSizesById[topic.id] ?: MindMapLayoutEngine.defaultNodeSize(topic)
        }
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(root) { mutableFloatStateOf(1f) }
    var offset by remember(root) { mutableStateOf(Offset.Zero) }
    var fitted by remember(root) { mutableStateOf(false) }

    fun fitTransform(vp: IntSize): Pair<Float, Offset> {
        if (vp.width <= 0 || vp.height <= 0 || layout.width <= 0f) return 1f to Offset.Zero
        val totalWPx = layout.width * unitPx
        val totalHPx = layout.height * unitPx
        val fitScale = (minOf(vp.width / totalWPx, vp.height / totalHPx) * 0.96f)
            .coerceIn(MIN_SCALE, 1.25f)
        return fitScale to Offset(
            x = (vp.width - totalWPx * fitScale) / 2f,
            y = (vp.height - totalHPx * fitScale) / 2f,
        )
    }

    LaunchedEffect(layout, viewportSize) {
        if (!fitted && viewportSize.width > 0 && viewportSize.height > 0) {
            val (fitScale, fitOffset) = fitTransform(viewportSize)
            scale = fitScale
            offset = fitOffset
            fitted = true
        }
    }

    fun zoomBy(factor: Float) {
        val vp = viewportSize
        val center = if (vp.width > 0) Offset(vp.width / 2f, vp.height / 2f) else Offset.Zero
        val newScale = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        if (newScale == scale) return
        offset = center - (center - offset) * (newScale / scale)
        scale = newScale
    }

    // Re-measure labels with their final colors/sizes for drawing.
    // Constraints match the sizing pass above, so text fits by construction.
    val measuredLabels = remember(layout, unitPx, fontScale) {
        layout.nodes.map { node ->
            val (_, textColor) = nodeColors(colorScheme, node)
            textMeasurer.measure(
                text = AnnotatedString(node.topic.title),
                style = TextStyle(
                    fontSize = 13.sp,
                    color = textColor,
                    fontWeight = if (node.depth == 0) FontWeight.Bold else FontWeight.Normal,
                ),
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Clip,
                constraints = Constraints(
                    maxWidth = (node.width * unitPx - 32 * unitPx).toInt().coerceAtLeast(1),
                    maxHeight = (node.height * unitPx - 24 * unitPx).toInt().coerceAtLeast(1),
                ),
            )
        }
    }

    Box(
        modifier
            .background(colorScheme.background)
            .onSizeChanged { viewportSize = it },
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                        offset = centroid - (centroid - offset) * (newScale / scale) + pan
                        scale = newScale
                    }
                }
                .pointerInput(layout, unitPx) {
                    detectTapGestures { tap ->
                        val mapX = (tap.x - offset.x) / scale / unitPx
                        val mapY = (tap.y - offset.y) / scale / unitPx
                        val hit = layout.nodes.lastOrNull { node ->
                            mapX in node.x..(node.x + node.width) &&
                                mapY in node.y..(node.y + node.height)
                        }
                        hit?.let { onTopicClick(it.topic) }
                    }
                },
        ) {
            withTransform({
                translate(offset.x, offset.y)
                scale(scale, scale, Offset.Zero)
            }) {
                // Edges first, underneath the nodes.
                layout.edges.forEach { (fromIndex, toIndex) ->
                    val from = layout.nodes[fromIndex]
                    val to = layout.nodes[toIndex]
                    val fromX = (if (to.centerX >= from.centerX) from.x + from.width else from.x) * unitPx
                    val fromY = from.centerY * unitPx
                    val toX = (if (to.centerX >= from.centerX) to.x else to.x + to.width) * unitPx
                    val toY = to.centerY * unitPx
                    val midX = (fromX + toX) / 2f
                    val path = Path().apply {
                        moveTo(fromX, fromY)
                        cubicTo(midX, fromY, midX, toY, toX, toY)
                    }
                    drawPath(
                        path = path,
                        color = colorScheme.outline,
                        style = Stroke(width = 2f * unitPx),
                    )
                }

                // Nodes.
                layout.nodes.forEachIndexed { index, node ->
                    val (fill, _) = nodeColors(colorScheme, node)
                    val topLeft = Offset(node.x * unitPx, node.y * unitPx)
                    val size = Size(node.width * unitPx, node.height * unitPx)
                    val corner = CornerRadius(10 * unitPx, 10 * unitPx)
                    drawRoundRect(fill, topLeft, size, corner)
                    val isSelected = node.topic.id == selectedTopic?.id
                    drawRoundRect(
                        color = when {
                            isSelected -> colorScheme.primary
                            node.depth == 0 -> colorScheme.primary
                            else -> colorScheme.outlineVariant
                        },
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = corner,
                        style = Stroke(width = (if (isSelected) 3f else 1.25f) * unitPx),
                    )

                    val textLayout = measuredLabels[index]
                    drawText(
                        textLayoutResult = textLayout,
                        topLeft = Offset(
                            x = node.centerX * unitPx - textLayout.size.width / 2f,
                            y = node.centerY * unitPx - textLayout.size.height / 2f,
                        ),
                    )
                }
            }
        }

        Card(
            Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
        ) {
            Text(
                "Arraste para mover • pinça ou +/− para zoom • toque no tópico para detalhes",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Card(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = { zoomBy(1.25f) }) { Text("+", fontSize = 20.sp) }
                TextButton(onClick = { zoomBy(0.8f) }) { Text("−", fontSize = 20.sp) }
                TextButton(
                    onClick = {
                        val (fitScale, fitOffset) = fitTransform(viewportSize)
                        scale = fitScale
                        offset = fitOffset
                    },
                ) { Text("⌂", fontSize = 18.sp) }
            }
        }
    }
}

private fun nodeColors(scheme: ColorScheme, node: PositionedTopic): Pair<Color, Color> =
    when {
        node.depth == 0 -> scheme.primary to scheme.onPrimary
        node.kind == NodeKind.DETACHED -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        node.kind == NodeKind.SUMMARY -> scheme.secondaryContainer to scheme.onSecondaryContainer
        node.depth == 1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.surface to scheme.onSurface
    }
