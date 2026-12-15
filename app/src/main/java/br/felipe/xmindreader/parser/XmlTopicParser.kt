package br.felipe.xmindreader.parser

import br.felipe.xmindreader.model.MindMapSheet
import br.felipe.xmindreader.model.XmindDocument
import br.felipe.xmindreader.model.XmindTopic
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.UUID

/**
 * Parser for the legacy .xmind format (`content.xml`, XMind ≤ 8).
 *
 * Shape (simplified):
 * ```xml
 * <xmap-content>
 *   <sheet id="..." timestamp="...">
 *     <topic id="..." structure-class="org.xmind.ui.logic.right">
 *       <title>Central topic</title>
 *       <children><topics type="attached">
 *         <topic id="..."><title>Branch</title>...</topic>
 *       </topics></children>
 *       <notes><plain>text</plain></notes>
 *       <labels><label>...</label></labels>
 *       <image href="xap:attachment/abc.png"/>
 *       <markers><marker marker-id="task-done"/></markers>
 *     </topic>
 *     <relationships>...</relationships>
 *   </sheet>
 * </xmap-content>
 * ```
 * Implemented as a small recursive-descent reader over [XmlPullParser];
 * unknown elements are skipped by subtree so newer/older files degrade
 * gracefully instead of failing.
 */
object XmlTopicParser {

    fun parseSheets(contentXml: ByteArray): XmindDocument {
        val parser = try {
            XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
                .newPullParser()
                .apply { setInput(contentXml.inputStream(), null) }
        } catch (e: Exception) {
            throw InvalidXmindException("content.xml inválido: ${e.message}", e)
        }
        val sheets = mutableListOf<MindMapSheet>()
        try {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.localName() == "sheet") {
                    parseSheet(parser)?.let(sheets::add)
                }
                event = parser.next()
            }
        } catch (e: InvalidXmindException) {
            throw e
        } catch (e: Exception) {
            throw InvalidXmindException("Erro ao ler content.xml: ${e.message}", e)
        }
        if (sheets.isEmpty()) {
            throw InvalidXmindException("content.xml sem nenhuma planilha (sheet) com tópico raiz.")
        }
        return XmindDocument(sheets = sheets)
    }

    /** Parses one `<sheet>`; the parser must be positioned on its START_TAG. */
    private fun parseSheet(parser: XmlPullParser): MindMapSheet? {
        val sheetId = parser.attr("id").ifBlank { UUID.randomUUID().toString() }
        var title = ""
        var root: XmindTopic? = null
        val floating = mutableListOf<XmindTopic>()

        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (parser.localName()) {
                    "title" -> title = parser.collectText()
                    "topic" -> {
                        val topic = parseTopic(parser)
                        if (root == null) root = topic else floating += topic
                    }
                    else -> parser.skipSubtree()
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }

        val rootTopic = root ?: return null
        return MindMapSheet(
            id = sheetId,
            title = title.ifBlank { rootTopic.title.ifBlank { "Planilha" } },
            root = if (floating.isEmpty()) rootTopic
            else rootTopic.copy(detachedChildren = rootTopic.detachedChildren + floating),
        )
    }

    /** Parses one `<topic>`; the parser must be positioned on its START_TAG. */
    private fun parseTopic(parser: XmlPullParser): XmindTopic {
        val id = parser.attr("id").ifBlank { UUID.randomUUID().toString() }
        var title = ""
        var attributedTitle = ""
        var notes: String? = null
        val children = mutableListOf<XmindTopic>()
        val detached = mutableListOf<XmindTopic>()
        val summary = mutableListOf<XmindTopic>()
        val labels = mutableListOf<String>()
        val markers = mutableListOf<String>()
        var hyperlink: String? = null
        var imageRef: String? = null

        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (parser.localName()) {
                    "title" -> title = parser.collectText()
                    "attributed-title" -> attributedTitle = parser.collectText()
                    "children" -> parseChildren(parser, children, detached, summary)
                    "notes" -> notes = parseNotes(parser)
                    "labels" -> labels += parseTextList(parser, "label")
                    "markers" -> markers += parseMarkers(parser)
                    "image" -> {
                        imageRef = XmindParser.normalizeImageRef(
                            parser.attr("href").ifBlank { parser.attr("src") },
                        )
                        parser.skipSubtree()
                    }
                    "hyperlink", "link" -> {
                        val href = parser.attr("href")
                        hyperlink = href.ifBlank { parser.collectText() }
                            .takeIf { it.isNotBlank() } ?: hyperlink
                        if (href.isNotBlank()) parser.skipSubtree()
                    }
                    // Some legacy writers omit the <children> wrapper.
                    "topics" -> parseTopics(
                        parser,
                        when (parser.attr("type").lowercase()) {
                            "detached", "floating" -> detached
                            "summary" -> summary
                            else -> children
                        },
                    )
                    else -> parser.skipSubtree()
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }

        return XmindTopic(
            id = id,
            title = title.ifBlank { attributedTitle }.ifBlank { "(sem título)" },
            children = children,
            detachedChildren = detached,
            summaryChildren = summary,
            notes = notes,
            labels = labels,
            markers = markers,
            hyperlink = hyperlink,
            imageRef = imageRef,
        )
    }

    /** `<children><topics type="attached|detached|summary|floating">...` */
    private fun parseChildren(
        parser: XmlPullParser,
        attached: MutableList<XmindTopic>,
        detached: MutableList<XmindTopic>,
        summary: MutableList<XmindTopic>,
    ) {
        var depth = 1 // positioned on <children>
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (parser.localName()) {
                    "topics" -> {
                        val target = when (parser.attr("type").lowercase()) {
                            "detached", "floating" -> detached
                            "summary" -> summary
                            else -> attached // "attached" and anything unknown
                        }
                        parseTopics(parser, target)
                    }
                    else -> parser.skipSubtree()
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
    }

    private fun parseTopics(parser: XmlPullParser, target: MutableList<XmindTopic>) {
        var depth = 1 // positioned on <topics>
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> {
                    if (parser.localName() == "topic") target += parseTopic(parser)
                    else parser.skipSubtree()
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
    }

    /** `<notes><plain>...</plain></notes>` or `<notes><html>...</html></notes>`. */
    private fun parseNotes(parser: XmlPullParser): String? {
        var plain: String? = null
        var html: String? = null
        var depth = 1 // positioned on <notes>
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (parser.localName()) {
                    "plain" -> plain = parser.collectText()
                    "html" -> html = parser.collectText()
                    else -> parser.skipSubtree()
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
        return (plain?.takeIf { it.isNotBlank() } ?: html)
            ?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?.joinToString("\n")?.takeIf { it.isNotBlank() }
    }

    /** Reads `<label>text</label>` items until the parent element closes. */
    private fun parseTextList(parser: XmlPullParser, itemName: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> {
                    if (parser.localName() == itemName) {
                        parser.collectText().takeIf { it.isNotBlank() }?.let(result::add)
                    } else {
                        parser.skipSubtree()
                    }
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
        return result
    }

    private fun parseMarkers(parser: XmlPullParser): List<String> {
        val result = mutableListOf<String>()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> {
                    if (parser.localName() == "marker") {
                        parser.attr("marker-id").ifBlank { parser.attr("id") }
                            .takeIf { it.isNotBlank() }?.let(result::add)
                    }
                    parser.skipSubtree()
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
        return result
    }

    // -- XmlPullParser helpers -------------------------------------------------

    /** Local tag name, tolerant to parsers reporting a prefix (`xhtml:p`). */
    private fun XmlPullParser.localName(): String =
        name?.substringAfterLast(':')?.lowercase().orEmpty()

    /** Attribute by local name; returns "" when absent. */
    private fun XmlPullParser.attr(localName: String): String {
        for (i in 0 until attributeCount) {
            if (getAttributeName(i).substringAfterLast(':') == localName) {
                return getAttributeValue(i).orEmpty()
            }
        }
        return ""
    }

    /**
     * Collects all character data of the current element (including nested
     * elements). Leaves the parser on the matching END_TAG.
     */
    private fun XmlPullParser.collectText(): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.TEXT -> sb.append(text.orEmpty())
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
        return sb.toString().trim()
    }

    /** Skips the current element's whole subtree. Leaves parser on its END_TAG. */
    private fun XmlPullParser.skipSubtree() {
        var depth = 1
        while (depth > 0) {
            when (next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
    }
}
