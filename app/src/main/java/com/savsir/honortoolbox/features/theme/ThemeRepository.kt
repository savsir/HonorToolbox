package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.SafeFile
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Saved themes, one JSON file each in the app's private storage. */
class ThemeRepository(private val context: Context) {

    private val dir get() = File(context.filesDir, "themes").apply { mkdirs() }

    suspend fun list(): List<ThemeSpec> = withContext(Dispatchers.IO) {
        dir.listFiles { f -> f.extension == ThemeSpec.FILE_EXTENSION }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> runCatching { SafeFile.read(f)?.let { ThemeSpec.fromJson(it) } }.getOrNull() }
    }

    suspend fun save(theme: ThemeSpec) = withContext(Dispatchers.IO) {
        SafeFile.write(File(dir, fileName(theme.name)), theme.toJson())
    }

    suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        SafeFile.delete(File(dir, fileName(name)))
    }

    suspend fun exportTo(theme: ThemeSpec, uri: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(theme.toJson().toByteArray()) }
            ?: error(str(R.string.file_open_failed))
    }

    suspend fun importFrom(uri: Uri): ThemeSpec = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error(str(R.string.file_read_failed))
        require(text.length < MAX_SIZE) { str(R.string.file_too_large) }
        ThemeSpec.fromJson(text)
    }

    /** A file in the cache to hand to the share sheet. */
    suspend fun exportForShare(theme: ThemeSpec): File = withContext(Dispatchers.IO) {
        val out = File(context.cacheDir, "exports").apply { mkdirs() }
        File(out, fileName(theme.name)).apply { writeText(theme.toJson()) }
    }

    companion object {
        private const val MAX_SIZE = 256 * 1024

        fun fileName(name: String): String {
            val safe = name.trim().ifEmpty { "tema" }.replace(Regex("""[^\p{L}\p{N}._ -]"""), "_").take(60)
            return "$safe.${ThemeSpec.FILE_EXTENSION}"
        }
    }
}
