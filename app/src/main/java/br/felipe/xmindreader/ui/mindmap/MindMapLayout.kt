package br.felipe.xmindreader.ui.mindmap

import br.felipe.xmindreader.model.XmindTopic

/** Visual kind of a node in the map (mirrors the topic categories in the file). */
enum class NodeKind {
    ATTACHED,
    DETACHED,
    SUMMARY,
}

/** Measured size of one node, in dp units. */
data class NodeSize(val width: Float, val height: Float)

/** A topic placed on the virtual canvas. Coordinates are in dp units. */
data class PositionedTopic(
    val topic: XmindTopic,
    val kind: NodeKind,
    val depth: Int,
    /** Top-left corner. */
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
}

/** Layout of a whole sheet: nodes plus parent→child edges (by node index). */
data class MindMapLayout(
    val nodes: List<PositionedTopic>,
    /** Pairs of node indices (parent, child). */
    val edges: List<Pair<Int, Int>>,
    val width: Float,
    val height: Float,
)

/**
 * Pure layout engine for the visual map mode (no Android types, unit-testable).
 *
 * Classic mind-map distribution: the root sits in the middle, its attached
 * branches are spread left/right (balanced by subtree height), and from
 * there subtrees flow outward. Summary and floating topics hang on the
 * right side of the root.
 *
 * Node sizes come from [nodeSizeFor] so the caller can measure the real
 * rendered text (see MindMapView) and nodes grow/shrink to fit their
 * titles instead of clipping them. The default estimator (title length,
 * fixed height) is used when no measurement is supplied, e.g. in tests.
 */
object MindMapLayoutEngine {

    /** Default/minimum node height used by the estimator. */
    const val NODE_HEIGHT = 42f
    const val H_GAP = 64f
    const val V_GAP = 16f

    fun nodeWidth(topic: XmindTopic): Float =
        (topic.title.length * 7.5f + 36f).coerceIn(96f, 260f)

    fun defaultNodeSize(topic: XmindTopic): NodeSize =
        NodeSize(width = nodeWidth(topic), height = NODE_HEIGHT)

    fun layout(
        root: XmindTopic,
        nodeSizeFor: (XmindTopic) -> NodeSize = { defaultNodeSize(it) },
    ): MindMapLayout {
        val nodes = mutableListOf<PositionedTopic>()
        val edges = mutableListOf<Pair<Int, Int>>()

        val (leftAttached, rightAttached) = balancedSplit(root.children, nodeSizeFor)

        val rightEntries: List<Pair<XmindTopic, NodeKind>> =
            rightAttached.map { it to NodeKind.ATTACHED } +
                root.summaryChildren.map { it to NodeKind.SUMMARY } +
                root.detachedChildren.map { it to NodeKind.DETACHED }
        val leftEntries: List<Pair<XmindTopic, NodeKind>> =
            leftAttached.map { it to NodeKind.ATTACHED }

        val leftSizes = leftEntries.map { (topic, _) -> sizeOf(topic, flowChildren(topic), nodeSizeFor) }
        val rightSizes = rightEntries.map { (topic, _) -> sizeOf(topic, flowChildren(topic), nodeSizeFor) }

        val leftBlockW = leftSizes.maxOfOrNull { it.width } ?: 0f
        val rightBlockW = rightSizes.maxOfOrNull { it.width } ?: 0f
        val leftTotalH = totalHeight(leftSizes)
        val rightTotalH = totalHeight(rightSizes)

        val rootSize = nodeSizeFor(root)
        val rootX = leftBlockW + if (leftEntries.isEmpty()) 0f else H_GAP
        val totalHeight = maxOf(rootSize.height, leftTotalH, rightTotalH)
        val rootIndex = nodes.size
        nodes += PositionedTopic(
            topic = root,
            kind = NodeKind.ATTACHED,
            depth = 0,
            x = rootX,
            y = (totalHeight - rootSize.height) / 2f,
            width = rootSize.width,
            height = rootSize.height,
        )

        // Left side: subtrees flow right-to-left, node right edges aligned.
        var cursorY = (totalHeight - leftTotalH) / 2f
        leftEntries.forEachIndexed { i, (topic, kind) ->
            val size = leftSizes[i]
            val originX = leftBlockW - size.width
            val childIndex = place(
                topic = topic,
                kind = kind,
                depth = 1,
                direction = -1,
                originX = originX,
                originY = cursorY,
                size = size,
                nodeSizeFor = nodeSizeFor,
                nodes = nodes,
                edges = edges,
            )
            edges += rootIndex to childIndex
            cursorY += size.height + V_GAP
        }

        // Right side: subtrees flow left-to-right, node left edges aligned.
        val rightBlockX = rootX + rootSize.width + if (rightEntries.isEmpty()) 0f else H_GAP
        cursorY = (totalHeight - rightTotalH) / 2f
        rightEntries.forEachIndexed { i, (topic, kind) ->
            val size = rightSizes[i]
            val childIndex = place(
                topic = topic,
                kind = kind,
                depth = 1,
                direction = +1,
                originX = rightBlockX,
                originY = cursorY,
                size = size,
                nodeSizeFor = nodeSizeFor,
                nodes = nodes,
                edges = edges,
            )
            edges += rootIndex to childIndex
            cursorY += size.height + V_GAP
        }

        val totalWidth = if (rightEntries.isEmpty()) rootX + rootSize.width else rightBlockX + rightBlockW
        return MindMapLayout(nodes = nodes, edges = edges, width = totalWidth, height = totalHeight)
    }

    /** Children that flow in the same direction as their parent. */
    private fun flowChildren(topic: XmindTopic): List<Pair<XmindTopic, NodeKind>> =
        topic.children.map { it to NodeKind.ATTACHED } +
            topic.summaryChildren.map { it to NodeKind.SUMMARY } +
            topic.detachedChildren.map { it to NodeKind.DETACHED }

    private fun sizeOf(
        topic: XmindTopic,
        children: List<Pair<XmindTopic, NodeKind>>,
        nodeSizeFor: (XmindTopic) -> NodeSize,
    ): NodeSize {
        val own = nodeSizeFor(topic)
        if (children.isEmpty()) return own
        val childSizes = children.map { (child, _) -> sizeOf(child, flowChildren(child), nodeSizeFor) }
        val childrenHeight = totalHeight(childSizes)
        val maxChildWidth = childSizes.maxOf { it.width }
        return NodeSize(
            width = own.width + H_GAP + maxChildWidth,
            height = maxOf(own.height, childrenHeight),
        )
    }

    private fun totalHeight(sizes: List<NodeSize>): Float =
        if (sizes.isEmpty()) 0f
        else sizes.sumOf { it.height.toDouble() }.toFloat() + V_GAP * (sizes.size - 1)

    /**
     * Places [topic]'s subtree inside the bounding box at ([originX], [originY])
     * with the given [size]. [direction] is +1 (flows right) or -1 (flows left).
     * Returns the index of [topic] in [nodes].
     */
    private fun place(
        topic: XmindTopic,
        kind: NodeKind,
        depth: Int,
        direction: Int,
        originX: Float,
        originY: Float,
        size: NodeSize,
        nodeSizeFor: (XmindTopic) -> NodeSize,
        nodes: MutableList<PositionedTopic>,
        edges: MutableList<Pair<Int, Int>>,
    ): Int {
        val own = nodeSizeFor(topic)
        val nodeX = if (direction >= 0) originX else originX + size.width - own.width
        val nodeY = originY + (size.height - own.height) / 2f

        val index = nodes.size
        nodes += PositionedTopic(topic, kind, depth, nodeX, nodeY, own.width, own.height)

        val children = flowChildren(topic)
        if (children.isEmpty()) return index

        val childSizes = children.map { (child, _) -> sizeOf(child, flowChildren(child), nodeSizeFor) }
        val childrenHeight = totalHeight(childSizes)
        val maxChildWidth = childSizes.maxOf { it.width }
        var cursorY = originY + (size.height - childrenHeight) / 2f

        children.forEachIndexed { i, (child, childKind) ->
            val childSize = childSizes[i]
            val childOriginX = if (direction >= 0) {
                originX + own.width + H_GAP
            } else {
                originX + (maxChildWidth - childSize.width)
            }
            val childIndex = place(
                topic = child,
                kind = childKind,
                depth = depth + 1,
                direction = direction,
                originX = childOriginX,
                originY = cursorY,
                size = childSize,
                nodeSizeFor = nodeSizeFor,
                nodes = nodes,
                edges = edges,
            )
            edges += index to childIndex
            cursorY += childSize.height + V_GAP
        }
        return index
    }

    /** Greedily assigns root branches to the currently shorter side. */
    private fun balancedSplit(
        children: List<XmindTopic>,
        nodeSizeFor: (XmindTopic) -> NodeSize,
    ): Pair<List<XmindTopic>, List<XmindTopic>> {
        val left = mutableListOf<XmindTopic>()
        val right = mutableListOf<XmindTopic>()
        var leftHeight = 0f
        var rightHeight = 0f
        children.forEach { child ->
            val h = sizeOf(child, flowChildren(child), nodeSizeFor).height
            if (leftHeight <= rightHeight) {
                left += child
                leftHeight += h + if (left.size > 1) V_GAP else 0f
            } else {
                right += child
                rightHeight += h + if (right.size > 1) V_GAP else 0f
            }
        }
        return left to right
    }
}
