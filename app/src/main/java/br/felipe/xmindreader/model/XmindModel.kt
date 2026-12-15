package br.felipe.xmindreader.model

/**
 * Unified in-memory representation of an .xmind file.
 *
 * Both on-disk formats (legacy `content.xml` and current `content.json`)
 * are parsed into these classes so the UI never cares which version the
 * file came from.
 */
data class XmindDocument(
    val sheets: List<MindMapSheet>,
    /** Raw PNG bytes of a preview thumbnail, if the file has one. */
    val thumbnailPng: ByteArray? = null,
    /**
     * Embedded images keyed by normalized reference (see `Topic.imageRef`):
     * usually the zip entry name, plus its basename as an alias.
     */
    val resources: Map<String, ByteArray> = emptyMap(),
) {
    // ByteArray breaks data-class equals/hashCode; files are compared by
    // sheet structure in tests, so keep identity semantics for the bytes.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is XmindDocument) return false
        return sheets == other.sheets &&
            resources.keys == other.resources.keys &&
            (thumbnailPng?.contentEquals(other.thumbnailPng) ?: (other.thumbnailPng == null))
    }

    override fun hashCode(): Int {
        var result = sheets.hashCode()
        result = 31 * result + (thumbnailPng?.contentHashCode() ?: 0)
        result = 31 * result + resources.keys.hashCode()
        return result
    }
}

data class MindMapSheet(
    val id: String,
    val title: String,
    val root: XmindTopic,
)

data class XmindTopic(
    val id: String,
    val title: String,
    /** Attached child topics (the normal mind-map branches). */
    val children: List<XmindTopic> = emptyList(),
    /** Floating/detached topics: shown under the root, not in the main flow. */
    val detachedChildren: List<XmindTopic> = emptyList(),
    /** Summary topics grouping a range of siblings. */
    val summaryChildren: List<XmindTopic> = emptyList(),
    val notes: String? = null,
    val labels: List<String> = emptyList(),
    /** XMind marker ids, e.g. "task-done", "priority-1", "flag-red". */
    val markers: List<String> = emptyList(),
    val hyperlink: String? = null,
    /** Normalized key into [XmindDocument.resources], when the topic has an image. */
    val imageRef: String? = null,
) {
    val allChildren: List<XmindTopic> get() = children + detachedChildren + summaryChildren
    val hasChildren: Boolean get() = allChildren.isNotEmpty()

    /** Depth-first walk including this topic. */
    fun flatten(): List<XmindTopic> =
        listOf(this) + allChildren.flatMap { it.flatten() }

    fun countTopics(): Int = flatten().size
}
