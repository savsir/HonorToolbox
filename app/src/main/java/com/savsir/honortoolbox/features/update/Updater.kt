package com.savsir.honortoolbox.features.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.savsir.honortoolbox.BuildConfig
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A GitHub release that carries an APK. */
data class Release(
    val tag: String,
    val name: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    /** Expected SHA-256 (lower-case hex), or null if the release publishes none. */
    val sha256: String?,
    /** Where [sha256] came from, for the UI. */
    val shaSource: String?,
    val htmlUrl: String,
) {
    val version: String get() = tag.removePrefix("v")
}

/**
 * Checks GitHub releases and installs a newer APK, but only after two checks:
 * - its SHA-256 matches the one the release publishes, taken in order from the asset digest GitHub
 *   computes on upload, from a `<apk>.sha256` asset, or from a "SHA-256: <hex>" line in the notes.
 *   This proves the download is the file the release lists, not that the release is genuine.
 * - it is this app, signed with the key of the installed app (or a key it rotated to). A release
 *   someone else uploaded cannot pass this without the signing key.
 */
object Updater {

    private val repo get() = BuildConfig.GITHUB_REPO
    private val SHA_RE = Regex("""(?i)sha-?256[^0-9a-f]{0,40}([0-9a-f]{64})""")

    suspend fun latest(): Release = withContext(Dispatchers.IO) {
        val json = JSONObject(httpGet("https://api.github.com/repos/$repo/releases/latest"))
        val assets = json.getJSONArray("assets")
        val list = (0 until assets.length()).map { assets.getJSONObject(it) }
        val apk = list.firstOrNull { it.getString("name").endsWith(".apk") }
            ?: error(str(R.string.update_no_apk))
        val apkName = apk.getString("name")
        val notes = json.optString("body")

        var sha: String? = null
        var source: String? = null
        shaFromDigest(apk.optString("digest"))?.let { sha = it; source = "GitHub asset digest" }
        if (sha == null) {
            list.firstOrNull { it.getString("name").let { n -> n == "$apkName.sha256" || n.endsWith(".sha256") } }
                ?.let { asset ->
                    val text = httpGet(asset.getString("browser_download_url"))
                    shaFromFile(text)?.let { sha = it; source = asset.getString("name") }
                }
        }
        if (sha == null) {
            shaFromNotes(notes)?.let { sha = it; source = str(R.string.update_release_notes) }
        }
        Release(
            tag = json.getString("tag_name"),
            name = json.optString("name").ifBlank { json.getString("tag_name") },
            notes = notes,
            apkName = apkName,
            apkUrl = apk.getString("browser_download_url"),
            apkSize = apk.optLong("size"),
            sha256 = sha,
            shaSource = source,
            htmlUrl = json.optString("html_url"),
        )
    }

    private val HEX64 = Regex("""^[0-9a-f]{64}$""")

    /** The hash of GitHub's asset `digest` field ("sha256:<hex>"); null for another algorithm. */
    fun shaFromDigest(digest: String?): String? =
        digest?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substring(7)?.trim()?.lowercase()?.takeIf { HEX64.matches(it) }

    /** The first 64-digit hex word of a `.sha256` file (`sha256sum` output or the bare hash). */
    fun shaFromFile(text: String): String? =
        Regex("""(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])""").find(text)?.value?.lowercase()

    /** A hash written as "SHA-256: <hex>" (or "sha256 <hex>") in the release notes. */
    fun shaFromNotes(notes: String): String? = SHA_RE.find(notes)?.groupValues?.get(1)?.lowercase()

    /** True when [remote] (e.g. "1.2.0") is newer than the installed version. */
    fun isNewer(remote: String, current: String = BuildConfig.VERSION_NAME): Boolean {
        fun parts(v: String) = v.removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * Downloads the APK while hashing it and refuses it if the hash does not match.
     * [onProgress] gets 0..1.
     */
    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val expected = release.sha256 ?: error(str(R.string.update_no_sha))
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "update.apk")
            val conn = open(release.apkUrl)
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
                conn.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            done += n
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expected, ignoreCase = true)) {
                file.delete()
                error(str(R.string.update_sha_mismatch, expected, actual))
            }
            runCatching { verifySigner(context, file) }.onFailure { file.delete(); throw it }
            file
        }

    /**
     * Refuses [apk] unless it is this package and every certificate the installed app is signed
     * with appears in the APK's signing lineage, the same rule the system installer applies.
     */
    private fun verifySigner(context: Context, apk: File) {
        val pm = context.packageManager
        val archive = archiveInfo(pm, apk) ?: error(str(R.string.update_apk_unreadable))
        if (archive.packageName != context.packageName) {
            error(str(R.string.update_wrong_package, archive.packageName))
        }
        val installed = installedInfo(pm, context.packageName)
        val current = currentSigners(installed)
        val lineage = signerLineage(archive)
        if (current.isEmpty() || lineage.isEmpty()) error(str(R.string.update_no_signature))
        if (!lineage.containsAll(current)) {
            error(str(R.string.update_signer_mismatch, current.joinToString(), lineage.joinToString()))
        }
    }

    @Suppress("DEPRECATION")
    private val signingFlags =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, apk: File): PackageInfo? =
        pm.getPackageArchiveInfo(apk.path, signingFlags)

    @Suppress("DEPRECATION")
    private fun installedInfo(pm: PackageManager, pkg: String): PackageInfo =
        pm.getPackageInfo(pkg, signingFlags)

    /** SHA-256 of each certificate the package is signed with now. */
    @Suppress("DEPRECATION")
    private fun currentSigners(info: PackageInfo): Set<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners.digests()
        } else {
            info.signatures.digests()
        }

    /** [currentSigners] plus the certificates the package proves it rotated from. */
    @Suppress("DEPRECATION")
    private fun signerLineage(info: PackageInfo): Set<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo
            when {
                signing == null -> emptySet()
                signing.hasMultipleSigners() -> signing.apkContentsSigners.digests()
                else -> signing.signingCertificateHistory.digests()
            }
        } else {
            info.signatures.digests()
        }

    private fun Array<Signature>?.digests(): Set<String> =
        orEmpty().map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Hands the verified APK to the system installer. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "HonorToolbox")
        }

    private fun httpGet(url: String): String {
        val conn = open(url)
        try {
            if (conn.responseCode == 404) error(str(R.string.update_no_release))
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
