package br.felipe.xmindreader.ui.mindmap

import br.felipe.xmindreader.model.XmindTopic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapLayoutTest {

    private fun topic(id: String, title: String, vararg children: XmindTopic) =
        XmindTopic(id = id, title = title, children = children.toList())

    private fun assertNoOverlaps(layout: MindMapLayout) {
        val nodes = layout.nodes
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                val a = nodes[i]
                val b = nodes[j]
                val overlapX = a.x < b.x + b.width && b.x < a.x + a.width
                val overlapY = a.y < b.y + b.height && b.y < a.y + a.height
                assertTrue("nós ${a.topic.id} e ${b.topic.id} se sobrepõem", !(overlapX && overlapY))
            }
        }
    }

    @Test
    fun singleRoot() {
        val layout = MindMapLayoutEngine.layout(topic("r", "Raiz"))
        assertEquals(1, layout.nodes.size)
        assertEquals(0, layout.edges.size)
        assertEquals(MindMapLayoutEngine.nodeWidth(topic("r", "Raiz")), layout.width, 0.001f)
        assertEquals(MindMapLayoutEngine.NODE_HEIGHT, layout.height, 0.001f)
    }

    @Test
    fun branchesFlowLeftAndRightWithoutOverlap() {
        val root = topic(
            "root", "Central",
            topic("a", "Ramo A", topic("a1", "Filho de A com título bem longo para ocupar largura")),
            topic("b", "Ramo B"),
            topic("c", "Ramo C", topic("c1", "Filho de C"), topic("c2", "Outro filho de C")),
            topic("d", "Ramo D"),
        )
        val layout = MindMapLayoutEngine.layout(root)
        assertEquals(8, layout.nodes.size)
        assertEquals(7, layout.edges.size)
        assertNoOverlaps(layout)

        val rootNode = layout.nodes.first()
        assertEquals("root", rootNode.topic.id)
        val leftOfRoot = layout.nodes.filter { it.depth == 1 && it.centerX < rootNode.centerX }
        val rightOfRoot = layout.nodes.filter { it.depth == 1 && it.centerX > rootNode.centerX }
        assertTrue("esperava ramos dos dois lados", leftOfRoot.isNotEmpty() && rightOfRoot.isNotEmpty())

        // Grandchildren stay on the same side as their parent branch.
        val nodeA = layout.nodes.single { it.topic.id == "a" }
        val nodeA1 = layout.nodes.single { it.topic.id == "a1" }
        if (nodeA.centerX < rootNode.centerX) {
            assertTrue(nodeA1.centerX < nodeA.centerX)
        } else {
            assertTrue(nodeA1.centerX > nodeA.centerX)
        }

        // Everything inside the declared canvas bounds.
        layout.nodes.forEach { node ->
            assertTrue(node.x >= 0f && node.y >= 0f)
            assertTrue(node.x + node.width <= layout.width + 0.01f)
            assertTrue(node.y + node.height <= layout.height + 0.01f)
        }
    }

    @Test
    fun usesMeasuredNodeSizes() {
        // Simulates MindMapView measuring real text: variable widths/heights,
        // e.g. a long title wrapping onto three lines (taller node).
        val sizes = mapOf(
            "root" to NodeSize(150f, 48f),
            "long" to NodeSize(280f, 84f),
            "short" to NodeSize(100f, 40f),
        )
        val root = topic(
            "root", "Central",
            topic("long", "Um título muito longo que quebra em várias linhas no mapa"),
            topic("short", "Curto"),
        )
        val layout = MindMapLayoutEngine.layout(root) { sizes.getValue(it.id) }
        assertEquals(3, layout.nodes.size)
        layout.nodes.forEach { node ->
            val expected = sizes.getValue(node.topic.id)
            assertEquals(expected.width, node.width, 0.001f)
            assertEquals(expected.height, node.height, 0.001f)
        }
        assertNoOverlaps(layout)
    }

    @Test
    fun detachedAndSummaryHangOnTheRight() {
        val root = XmindTopic(
            id = "root",
            title = "Central",
            children = listOf(topic("a", "Ramo A")),
            detachedChildren = listOf(topic("flut", "Flutuante")),
            summaryChildren = listOf(topic("sum", "Resumo")),
        )
        val layout = MindMapLayoutEngine.layout(root)
        val rootNode = layout.nodes.first()

        val floating = layout.nodes.single { it.topic.id == "flut" }
        assertEquals(NodeKind.DETACHED, floating.kind)
        assertTrue(floating.centerX > rootNode.centerX)

        val summary = layout.nodes.single { it.topic.id == "sum" }
        assertEquals(NodeKind.SUMMARY, summary.kind)
        assertTrue(summary.centerX > rootNode.centerX)
        assertNoOverlaps(layout)
    }
}
