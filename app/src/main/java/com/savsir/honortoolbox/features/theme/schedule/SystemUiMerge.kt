package com.savsir.honortoolbox.features.theme.schedule

import com.savsir.honortoolbox.features.theme.putDirectory
import com.savsir.honortoolbox.features.theme.putEntry
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

private const val SYSTEM_UI = "com.android.systemui"
private const val STATUS = "$SYSTEM_UI.status"

/** The modules Theme Manager merges into [SYSTEM_UI], in its order: a later one wins. */
private val PARTS = listOf("$SYSTEM_UI.control", "$SYSTEM_UI.notification", "$SYSTEM_UI.gestures", STATUS)

/** Battery icons that come from [STATUS], never from [SYSTEM_UI] itself, when a theme has both. */
private const val BATTERY_ICON = "ic_statusbar_battery"

/**
 * Writes [source] (an Honor theme, .hnt) to [target] with its [PARTS] merged into its
 * `com.android.systemui` module, as Theme Manager does before it installs a theme
 * (`ResourceMergerUtils`): the system never reads those modules themselves, so without this the
 * theme's status bar icons are left out. Everything else is copied as it is.
 *
 * Returns false, writing nothing, when the theme has none of [PARTS].
 */
internal fun mergeSystemUi(source: File, target: File): Boolean = ZipFile(source).use { theme ->
    val parts = PARTS.mapNotNull { name -> theme.getEntry(name)?.takeUnless { it.isDirectory } }
    if (parts.isEmpty()) return false
    val hasStatus = parts.any { it.name == STATUS }

    val files = LinkedHashMap<String, ByteArray>()
    theme.getEntry(SYSTEM_UI)?.let { base ->
        files += readFiles(theme, base).filterKeys { !hasStatus || !it.substringAfterLast('/').startsWith(BATTERY_ICON) }
    }
    for (part in parts) {
        for ((path, data) in readFiles(theme, part)) {
            val existing = files[path]
            files[path] = if (existing != null && path.endsWith("theme.xml")) mergeValues(existing, data) else data
        }
    }

    ZipOutputStream(target.outputStream().buffered()).use { out ->
        for (entry in theme.entries()) {
            if (entry.name != SYSTEM_UI) out.copyEntry(theme, entry)
        }
        out.putEntry(SYSTEM_UI, zipOf(files))
    }
    true
}

/** The files in the nested zip [module], by path. */
private fun readFiles(theme: ZipFile, module: ZipEntry): Map<String, ByteArray> {
    val files = LinkedHashMap<String, ByteArray>()
    ZipInputStream(theme.getInputStream(module).buffered()).use { zip ->
        generateSequence { zip.nextEntry }.forEach { if (!it.isDirectory) files[it.name] = zip.readBytes() }
    }
    return files
}

/** Module zips list each folder before the files in it, so these do too. */
private fun zipOf(files: Map<String, ByteArray>): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        val folders = HashSet<String>()
        for ((path, data) in files) {
            path.indices.filter { path[it] == '/' }.map { path.substring(0, it + 1) }
                .filter(folders::add).forEach(zip::putDirectory)
            zip.putEntry(path, data)
        }
    }
    return bytes.toByteArray()
}

/** Copies [entry] keeping its method: themes hold their large `icons` zip uncompressed. */
private fun ZipOutputStream.copyEntry(from: ZipFile, entry: ZipEntry) {
    putNextEntry(ZipEntry(entry.name).apply {
        if (entry.method == ZipEntry.STORED) {
            method = ZipEntry.STORED
            size = entry.size
            compressedSize = entry.size
            crc = entry.crc
        }
    })
    from.getInputStream(entry).use { it.copyTo(this) }
    closeEntry()
}

/** The `<resources>` in [base] with the values of [over] added, replacing those of the same type and name. */
private fun mergeValues(base: ByteArray, over: ByteArray): ByteArray {
    val result = parse(base)
    val root = result.documentElement
    val byKey = root.values().associateByTo(HashMap()) { it.tagName to it.getAttribute("name") }
    for (value in parse(over).documentElement.values()) {
        val added = result.importNode(value, true) as Element
        val old = byKey.put(value.tagName to value.getAttribute("name"), added)
        if (old != null) root.replaceChild(added, old) else root.appendChild(added)
    }
    val bytes = ByteArrayOutputStream()
    TransformerFactory.newInstance().newTransformer().transform(DOMSource(result), StreamResult(bytes))
    return bytes.toByteArray()
}

private fun parse(xml: ByteArray): Document =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(xml))

private fun Element.values(): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
