package br.felipe.xmindreader.parser

import br.felipe.xmindreader.model.MindMapSheet
import br.felipe.xmindreader.model.XmindDocument
import br.felipe.xmindreader.model.XmindTopic
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Parser for the current .xmind format (`content.json`, XMind Zen / 2020+).
 *
 * Shape (simplified):
 * ```
 * [ { "id": "...", "title": "Sheet 1",
 *     "rootTopic": { "id": "...", "title": "Central topic",
 *       "children": { "attached": [ { "title": "Branch", ... } ],
 *                     "detached": [ ... ], "summary": [ ... ] },
 *       "notes": { "plain": { "content": "..." } },
 *       "labels": ["..."], "markers": [ { "markerId": "task-done" } ],
 *       "image": { "src": "resources/abc.png" } } } ]
 * ```
 * The parser is intentionally tolerant: field names and nesting vary a
 * little between XMind releases, so missing/extra fields never fail.
 */
object JsonTopicParser {

    fun parseSheets(contentJson: ByteArray): XmindDocument {
        val text = contentJson.toString(Charsets.UTF_8)
        val sheets = try {
            parseSheetsFromText(text)
        } catch (e: InvalidXmindException) {
            throw e
        } catch (e: Exception) {
            throw InvalidXmindException("content.json inválido: ${e.message}", e)
        }
        if (sheets.isEmpty()) {
            throw InvalidXmindException("content.json sem nenhuma planilha (sheet) com rootTopic.")
        }
        return XmindDocument(sheets = sheets)
    }

    private fun parseSheetsFromText(text: String): List<MindMapSheet> {
        val trimmed = text.trim()
        return when {
            trimmed.startsWith("[") -> parseSheetArray(JSONArray(trimmed))
            trimmed.startsWith("{") -> parseSheetObject(JSONObject(trimmed))
            else -> throw InvalidXmindException("content.json não é um array/objeto JSON reconhecível.")
        }
    }

    /** Root-as-object variants seen in the wild: {"sheets": [...]} or a bare sheet. */
    private fun parseSheetObject(root: JSONObject): List<MindMapSheet> {
        val sheetsArray = root.optJSONArray("sheets")
        if (sheetsArray != null) return parseSheetArray(sheetsArray)
        // A single sheet/topic object used as the root.
        val asSheet = parseSheet(root, index = 0)
        return if (asSheet != null) listOf(asSheet) else emptyList()
    }

    private fun parseSheetArray(array: JSONArray): List<MindMapSheet> =
        (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let { parseSheet(it, i) }
        }

    private fun parseSheet(obj: JSONObject, index: Int): MindMapSheet? {
        val rootObj = obj.optJSONObject("rootTopic")
            ?: obj.optJSONObject("root_topic")
            ?: obj.takeIf { it.has("children") || it.has("title") } // bare topic as sheet
            ?: return null
        return MindMapSheet(
            id = obj.optString("id").ifBlank { "sheet-$index" },
            title = obj.optString("title").ifBlank { "Planilha ${index + 1}" },
            root = parseTopic(rootObj),
        )
    }

    fun parseTopic(obj: JSONObject): XmindTopic {
        val childrenObj = obj.optJSONObject("children")
        return XmindTopic(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = parseTitle(obj),
            children = parseTopicList(childrenObj?.optJSONArray("attached")),
            detachedChildren = parseTopicList(childrenObj?.optJSONArray("detached")),
            summaryChildren = parseTopicList(childrenObj?.optJSONArray("summary")),
            notes = parseNotes(obj.opt("notes")),
            labels = parseStringListOrObjects(obj.optJSONArray("labels")),
            markers = parseMarkers(obj.optJSONArray("markers")),
            hyperlink = firstString(obj, "hyperlink", "link", "url", "href"),
            imageRef = parseImageRef(obj),
        )
    }

    private fun parseTopicList(array: JSONArray?): List<XmindTopic> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let(::parseTopic)
        }
    }

    private fun parseTitle(obj: JSONObject): String {
        obj.optString("title").takeIf { it.isNotBlank() }?.let { return it }
        // Rich-text titles: "attributedTitle": [{"text": "..."}, ...]
        val attributed = obj.optJSONArray("attributedTitle") ?: return "(sem título)"
        val sb = StringBuilder()
        for (i in 0 until attributed.length()) {
            sb.append(attributed.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().ifBlank { "(sem título)" }
    }

    private fun parseNotes(raw: Any?): String? {
        if (raw == null || raw == JSONObject.NULL) return null
        return when (raw) {
            is String -> raw.takeIf { it.isNotBlank() }
            is JSONObject -> {
                val plain = raw.optJSONObject("plain")?.optString("content")
                val html = raw.optJSONObject("html")?.optString("content")
                (plain?.takeIf { it.isNotBlank() } ?: html?.let(::stripHtml))?.takeIf { it.isNotBlank() }
            }
            else -> raw.toString().takeIf { it.isNotBlank() }
        }
    }

    private fun parseImageRef(obj: JSONObject): String? {
        val raw: String? = when (val image = obj.opt("image")) {
            is String -> image
            is JSONObject -> firstString(image, "src", "href", "url", "path")
            else -> firstString(obj, "imageSrc", "imageHref")
        }
        return XmindParser.normalizeImageRef(raw)
    }

    private fun parseMarkers(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.opt(i)
            when (item) {
                is String -> item.takeIf { it.isNotBlank() }
                is JSONObject -> firstString(item, "markerId", "marker_id", "id", "name")
                else -> null
            }
        }
    }

    private fun parseStringListOrObjects(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            when (val item = array.opt(i)) {
                is String -> item.takeIf { it.isNotBlank() }
                is JSONObject -> firstString(item, "title", "name", "text", "label")
                else -> null
            }
        }
    }

    private fun firstString(obj: JSONObject, vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            obj.optString(key).takeIf { it.isNotBlank() }
        }

    /** Minimal HTML-to-text for notes stored as XHTML. */
    internal fun stripHtml(html: String): String =
        html.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|div|li)>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")
}
