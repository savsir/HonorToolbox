package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Honor's Theme Manager and its folder of local themes, shared by the theme packs the app builds
 * (icons, colours). A `.hnt` copied there shows up among the user's themes, ready to apply.
 */
object ThemeManagerFiles {

    const val THEME_MANAGER = "com.hihonor.android.thememanager"
    const val THEMES_DIR = "/sdcard/Android/data/$THEME_MANAGER/files/Download/Honor/Themes"

    /**
     * Copies [file] into Theme Manager's folder under its own name. Theme Manager is stopped first
     * and its unpacked copy of an earlier version moved out of the way, or it would keep showing
     * the old one. Theme Manager owns that copy, so the shell can't delete what is inside it, only
     * rename it within `.cache/` (moving it into a subfolder is refused too); the copy goes ahead
     * either way.
     */
    suspend fun install(file: File): ShellResult {
        val dest = "$THEMES_DIR/${file.name}"
        val cache = Shell.quote("$THEMES_DIR/.cache/${file.name}")
        val stale = Shell.quote("$THEMES_DIR/.cache/.old_${file.name}_") + "\$(date +%s)"
        return Shell.run(
            "am force-stop $THEME_MANAGER; " +
                "mkdir -p ${Shell.quote(THEMES_DIR)} && " +
                "{ [ ! -e $cache ] || rm -rf $cache 2>/dev/null || mv $cache $stale; } ; " +
                "cp ${Shell.quote(file.absolutePath)} ${Shell.quote(dest)} && " +
                "chmod 666 ${Shell.quote(dest)}"
        )
    }

    /** Opens Theme Manager, where the user applies the theme. */
    fun open(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(THEME_MANAGER) ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(THEME_MANAGER, 0); true }.getOrDefault(false)
}

fun ZipOutputStream.putEntry(name: String, data: ByteArray) {
    putNextEntry(ZipEntry(name))
    write(data)
    closeEntry()
}

/** A directory entry; Theme Manager rejects a theme without the `preview/` one ("zip file dir error"). */
fun ZipOutputStream.putDirectory(name: String) {
    putNextEntry(ZipEntry(if (name.endsWith("/")) name else "$name/"))
    closeEntry()
}

/** Theme packs store the nested `icons` zip uncompressed. */
fun ZipOutputStream.putStoredEntry(name: String, data: ByteArray) {
    val crc = CRC32().apply { update(data) }
    putNextEntry(ZipEntry(name).apply {
        method = ZipEntry.STORED
        size = data.size.toLong()
        compressedSize = data.size.toLong()
        this.crc = crc.value
    })
    write(data)
    closeEntry()
}

fun Bitmap.toPng(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

/** JPEG bytes; the bitmap is recycled. */
fun Bitmap.toJpgAndRecycle(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
    .also { recycle() }
