package br.felipe.xmindreader.parser

import br.felipe.xmindreader.model.XmindDocument
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Thrown for any file that is not a readable .xmind archive. */
class InvalidXmindException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Entry point of the reader.
 *
 * An .xmind file is a ZIP. Two layouts exist in the wild:
 *  - current (XMind Zen / 2020+): `content.json` at the zip root
 *  - legacy  (XMind ≤ 8):          `content.xml`  at the zip root
 *
 * This object only unpacks the archive (with safety limits against zip
 * bombs / zip-slip) and delegates the actual parsing to
 * [JsonTopicParser] or [XmlTopicParser].
 */
object XmindParser {

    private const val MAX_ENTRIES = 1_000
    private const val MAX_ENTRY_BYTES = 32 * 1024 * 1024      // 32 MiB per entry
    private const val MAX_TOTAL_BYTES = 128 * 1024 * 1024     // 128 MiB uncompressed

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "svg")

    /**
     * Parse an .xmind stream. The caller keeps ownership of [input]
     * (it is not closed here), which plays well with `ContentResolver`
     * streams from the Storage Access Framework.
     */
    fun parse(input: InputStream): XmindDocument {
        var jsonBytes: ByteArray? = null
        var xmlBytes: ByteArray? = null
        var thumbnail: ByteArray? = null
        val resources = mutableMapOf<String, ByteArray>()
        var totalBytes = 0L
        var entries = 0

        try {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    entries++
                    if (entries > MAX_ENTRIES) {
                        throw InvalidXmindException("Arquivo .xmind com entradas demais ($MAX_ENTRIES+).")
                    }
                    val name = entry.name
                    rejectUnsafeEntryName(name)

                    if (!entry.isDirectory) {
                        val bytes = zip.readEntryBytes(name, MAX_ENTRY_BYTES)
                        totalBytes += bytes.size
                        if (totalBytes > MAX_TOTAL_BYTES) {
                            throw InvalidXmindException("Arquivo .xmind grande demais após descompactar.")
                        }
                        val baseName = name.substringAfterLast('/').lowercase()
                        when {
                            baseName == "content.json" -> jsonBytes = bytes
                            baseName == "content.xml" -> xmlBytes = bytes
                            baseName == "thumbnail.png" -> thumbnail = bytes
                            isResourceEntry(name, baseName) -> registerResource(resources, name, bytes)
                            // meta.json / styles.xml / markings etc. are not needed to render the tree.
                        }
                    }
                    entry = zip.nextEntry
                }
            }
        } catch (e: InvalidXmindException) {
            throw e
        } catch (e: Exception) {
            // ZipInputStream is lenient: a non-zip file yields zero entries
            // rather than an exception, so only real I/O failures land here.
            if (jsonBytes == null && xmlBytes == null) {
                throw InvalidXmindException("Não foi possível ler o arquivo (não é um ZIP válido?): ${e.message}", e)
            }
            throw InvalidXmindException("Erro ao ler o arquivo .xmind: ${e.message}", e)
        }

        val document = when {
            jsonBytes != null -> JsonTopicParser.parseSheets(jsonBytes)
            xmlBytes != null -> XmlTopicParser.parseSheets(xmlBytes)
            else -> throw InvalidXmindException(
                "content.json/content.xml não encontrado — este arquivo não parece ser um .xmind válido " +
                    "(entradas: $entries).",
            )
        }
        return document.copy(
            thumbnailPng = thumbnail ?: document.thumbnailPng,
            resources = resources,
        )
    }

    private fun isResourceEntry(name: String, baseName: String): Boolean {
        val lower = name.lowercase()
        if (lower.startsWith("resources/") || lower.startsWith("attachments/") || lower.startsWith("attachment/")) {
            return true
        }
        val ext = baseName.substringAfterLast('.', "")
        return ext in IMAGE_EXTENSIONS && !lower.startsWith("thumbnails/")
    }

    /** Registers an image under both its full entry name and its basename. */
    private fun registerResource(target: MutableMap<String, ByteArray>, entryName: String, bytes: ByteArray) {
        target[entryName] = bytes
        target[entryName.substringAfterLast('/')] = bytes
    }

    private fun rejectUnsafeEntryName(name: String) {
        val segments = name.split('/', '\\')
        if (name.startsWith("/") || name.startsWith("\\") || ".." in segments) {
            throw InvalidXmindException("Entrada insegura no arquivo .xmind: \"$name\".")
        }
    }

    /** Reads the current zip entry, failing if it expands past [maxBytes]. */
    private fun ZipInputStream.readEntryBytes(entryName: String, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8 * 1024)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        var read = read(buffer) // -1 at end of entry
        while (read >= 0) {
            total += read
            if (total > maxBytes) {
                throw InvalidXmindException("Entrada \"$entryName\" excede o limite de ${maxBytes / 1024 / 1024} MiB.")
            }
            out.write(buffer, 0, read)
            read = read(buffer)
        }
        return out.toByteArray()
    }

    /**
     * Normalizes an image reference found inside content.json/content.xml
     * to a key of [XmindDocument.resources]:
     *  - `"resources/abc.png"`        -> `"resources/abc.png"` (full entry name)
     *  - `"xap:attachment/abc.png"`   -> `"abc.png"` (basename alias)
     */
    fun normalizeImageRef(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        var value = trimmed.removePrefix("xap:")
        for (prefix in listOf("attachment/", "attachments/")) {
            if (value.startsWith(prefix)) {
                value = value.removePrefix(prefix)
                break
            }
        }
        return value.removePrefix("./").removePrefix("/")
    }
}

/** Helper used by parsers/tests to build/lookup resources consistently. */
object XmindResources {
    fun lookup(resources: Map<String, ByteArray>, ref: String?): ByteArray? =
        ref?.let { resources[it] ?: resources[it.substringAfterLast('/')] }

    /** Convenience for tests and demos that build archives in memory. */
    fun zipBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
