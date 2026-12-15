package br.felipe.xmindreader.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XmindParserTest {

    private fun parse(entries: Map<String, ByteArray>) =
        XmindParser.parse(ByteArrayInputStream(XmindResources.zipBytes(entries)))

    private fun parseExpectingFailure(bytes: ByteArray): InvalidXmindException {
        try {
            XmindParser.parse(ByteArrayInputStream(bytes))
        } catch (e: InvalidXmindException) {
            return e
        }
        fail("Esperava InvalidXmindException")
        throw AssertionError("unreachable")
    }

    @Test
    fun parsesCurrentJsonFormat() {
        val contentJson = """
            [{
              "id": "sheet-1",
              "title": "Planilha 1",
              "rootTopic": {
                "id": "root",
                "title": "Tópico central",
                "children": {
                  "attached": [
                    { "id": "a", "title": "Ramo A",
                      "notes": { "plain": { "content": "nota do ramo A" } },
                      "labels": ["alta"],
                      "markers": [{ "markerId": "task-done" }],
                      "hyperlink": "https://example.com" },
                    { "id": "b", "title": "Ramo B",
                      "image": { "src": "resources/foto.png" },
                      "children": { "attached": [ { "id": "b1", "title": "Filho de B" } ] } }
                  ],
                  "detached": [ { "id": "flut", "title": "Flutuante" } ],
                  "summary": [ { "id": "sum", "title": "Resumo" } ]
                }
              }
            }]
        """.trimIndent().toByteArray()

        val doc = parse(
            mapOf(
                "content.json" to contentJson,
                "meta.json" to "{}".toByteArray(),
                "Thumbnails/thumbnail.png" to byteArrayOf(1, 2, 3),
                "resources/foto.png" to byteArrayOf(9, 9),
            ),
        )

        assertEquals(1, doc.sheets.size)
        assertEquals("Planilha 1", doc.sheets[0].title)
        val root = doc.sheets[0].root
        assertEquals("Tópico central", root.title)
        assertEquals(listOf("Ramo A", "Ramo B"), root.children.map { it.title })

        val ramoA = root.children[0]
        assertEquals("nota do ramo A", ramoA.notes)
        assertEquals(listOf("alta"), ramoA.labels)
        assertEquals(listOf("task-done"), ramoA.markers)
        assertEquals("https://example.com", ramoA.hyperlink)

        assertEquals("resources/foto.png", root.children[1].imageRef)
        assertEquals("Filho de B", root.children[1].children.single().title)
        assertNotNull(XmindResources.lookup(doc.resources, root.children[1].imageRef))

        assertEquals(listOf("Flutuante"), root.detachedChildren.map { it.title })
        assertEquals(listOf("Resumo"), root.summaryChildren.map { it.title })
        assertTrue(doc.thumbnailPng.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals(6, root.countTopics())
    }

    @Test
    fun parsesLegacyXmlFormat() {
        val contentXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <xmap-content>
              <sheet id="s1">
                <topic id="root">
                  <title>Raiz legada</title>
                  <children>
                    <topics type="attached">
                      <topic id="a">
                        <title>Filho A</title>
                        <notes><plain>nota XML</plain></notes>
                        <labels><label>legado</label></labels>
                        <markers><marker marker-id="priority-1"/></markers>
                      </topic>
                      <topic id="b">
                        <title>Filho B</title>
                        <image href="xap:attachment/diagrama.png"/>
                      </topic>
                    </topics>
                  </children>
                </topic>
                <topic id="flut"><title>Flutuante da planilha</title></topic>
                <relationships/>
              </sheet>
            </xmap-content>
        """.trimIndent().toByteArray()

        val doc = parse(
            mapOf(
                "content.xml" to contentXml,
                "attachments/diagrama.png" to byteArrayOf(7),
            ),
        )

        val root = doc.sheets.single().root
        assertEquals("Raiz legada", root.title)
        assertEquals(listOf("Filho A", "Filho B"), root.children.map { it.title })

        val filhoA = root.children[0]
        assertEquals("nota XML", filhoA.notes)
        assertEquals(listOf("legado"), filhoA.labels)
        assertEquals(listOf("priority-1"), filhoA.markers)

        // "xap:attachment/..." normalizes to the basename registered from attachments/
        assertEquals("diagrama.png", root.children[1].imageRef)
        assertNotNull(XmindResources.lookup(doc.resources, root.children[1].imageRef))

        assertEquals(listOf("Flutuante da planilha"), root.detachedChildren.map { it.title })
    }

    @Test
    fun parsesBundledSampleFiles() {
        // samples/ gerados por tools/make_sample_xmind.py (cwd do teste = app/)
        val root = java.io.File("../samples")
        val novo = java.io.File(root, "exemplo-novo.xmind").inputStream()
        val docNovo = XmindParser.parse(novo)
        assertEquals(listOf("Projeto", "Backlog"), docNovo.sheets.map { it.title })
        val rootNovo = docNovo.sheets[0].root
        assertEquals("Projeto: Aplicativo Android", rootNovo.title)
        assertEquals(3, rootNovo.children.size)
        assertEquals("Lembrete flutuante", rootNovo.detachedChildren.single().title)
        assertEquals("Resumo: começar pelo MVP", rootNovo.summaryChildren.single().title)
        val mapa = rootNovo.children[1].children.first { it.title == "Mapa de tópicos" }
        assertEquals("resources/diagrama.png", mapa.imageRef)
        assertNotNull(XmindResources.lookup(docNovo.resources, mapa.imageRef))
        assertNotNull(docNovo.thumbnailPng)

        val legado = java.io.File(root, "exemplo-legado.xmind").inputStream()
        val docLegado = XmindParser.parse(legado)
        val rootLegado = docLegado.sheets.single().root
        assertEquals("Mapa legado (XMind 8)", rootLegado.title)
        assertEquals(listOf("Primeiro ramo", "Segundo ramo com imagem"), rootLegado.children.map { it.title })
        assertEquals("Tópico flutuante da planilha", rootLegado.detachedChildren.single().title)
        assertNotNull(XmindResources.lookup(docLegado.resources, rootLegado.children[1].imageRef))
    }

    @Test
    fun rejectsNonZipAndMissingContent() {
        parseExpectingFailure("isto não é um zip".toByteArray())
        parseExpectingFailure(
            XmindResources.zipBytes(mapOf("meta.json" to "{}".toByteArray())),
        )
    }

    @Test
    fun rejectsUnsafeEntryNames() {
        val bytes = XmindResources.zipBytes(
            mapOf(
                "content.json" to "[]".toByteArray(),
                "../fora.png" to byteArrayOf(1),
            ),
        )
        val error = parseExpectingFailure(bytes)
        assertTrue(error.message.orEmpty().contains("insegura"))
    }
}
