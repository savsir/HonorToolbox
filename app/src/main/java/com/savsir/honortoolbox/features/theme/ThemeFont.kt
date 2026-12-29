package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * The system font the Honor theme carries, as [HonorColorPack.FONT_ZIP_PATH]. [ORIGINAL] leaves it
 * out, so the theme has no font file at all. [PIXEL] is `assets/font_pixel.ttf`, made by
 * `tools/build_pixel_font.py` from the open source Google Sans Flex (its licence is
 * `assets/font_pixel_OFL.txt`). [CUSTOM] is a file the user picked, kept as [customFile].
 */
enum class ThemeFont(val id: String, @StringRes val label: Int) {
    ORIGINAL("original", R.string.font_original),
    PIXEL("pixel", R.string.font_pixel),
    CUSTOM("custom", R.string.font_custom);

    /** The font file's bytes, or null for [ORIGINAL]. Blocking. */
    fun read(context: Context): ByteArray? = when (this) {
        ORIGINAL -> null
        PIXEL -> context.assets.open(PIXEL_ASSET).use { it.readBytes() }
        CUSTOM -> customFile(context).readBytes()
    }

    companion object {
        const val PIXEL_ASSET = "font_pixel.ttf"
        private const val MAX_BYTES = 32 * 1024 * 1024

        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ORIGINAL

        fun customFile(context: Context) = File(context.filesDir, "theme_font.ttf")

        /**
         * Copies the font at [uri] to [customFile] and returns its file name. It is checked first, so
         * a file that can't be used throws with the reason and leaves the earlier font in place.
         */
        suspend fun importFile(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readAtMost(MAX_BYTES) }
                ?: error(str(R.string.file_read_failed))
            fontProblem(bytes)?.let { error(str(it)) }
            val temp = File(context.filesDir, "theme_font.tmp")
            try {
                temp.writeBytes(bytes)
                val opens = runCatching { Typeface.Builder(temp).build() }.getOrNull() != null
                if (!opens) error(str(R.string.font_broken))
                if (!temp.renameTo(customFile(context))) error(str(R.string.file_read_failed))
            } finally {
                temp.delete()
            }
            displayName(context, uri) ?: str(R.string.font_custom_unnamed)
        }

        private fun InputStream.readAtMost(max: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = read(buffer)
                if (n < 0) return out.toByteArray()
                if (out.size() + n > max) error(str(R.string.file_too_large))
                out.write(buffer, 0, n)
            }
        }

        private fun displayName(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}

/** The font file the user picked: its [name], and a [stamp] that changes when it is replaced. */
data class CustomFont(val name: String, val stamp: Long)

/**
 * Why Theme Manager would refuse [font], or null when it takes it. Its check
 * (`FontttfCheckUtil`) wants TrueType version 1.0 and a `name` table, so OpenType fonts with
 * PostScript outlines (`OTTO`, usually .otf) and collections (`ttcf`, .ttc) are out. It would only
 * say so in the log and drop the font, so the same is checked here, along with a cut-off file.
 */
@StringRes
internal fun fontProblem(font: ByteArray): Int? {
    if (font.size < 4 || ByteBuffer.wrap(font).getInt(0) != TRUETYPE_1_0) return R.string.font_only_ttf
    val tables = sfntTables(font) ?: return R.string.font_broken
    return if (tables.containsAll(REQUIRED_TABLES)) null else R.string.font_broken
}

private const val TRUETYPE_1_0 = 0x00010000
private val REQUIRED_TABLES = setOf("name", "cmap", "head")

/** Whether [font] is a variable font. */
internal fun hasVariations(font: ByteArray): Boolean = "fvar" in sfntTables(font).orEmpty()

/** The tags of a TrueType [font]'s tables, or null when one of them reaches past the end of the file. */
private fun sfntTables(font: ByteArray): Set<String>? {
    if (font.size < 12) return null
    val data = ByteBuffer.wrap(font)
    val count = data.getShort(4).toInt() and 0xFFFF
    if (12 + count * 16 > font.size) return null
    return (0 until count).mapTo(mutableSetOf()) { i ->
        val record = 12 + i * 16
        val offset = data.getInt(record + 8).toLong() and 0xFFFFFFFFL
        val length = data.getInt(record + 12).toLong() and 0xFFFFFFFFL
        if (offset + length > font.size) return null
        String(font, record, 4, Charsets.ISO_8859_1)
    }
}
