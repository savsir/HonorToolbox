package com.savsir.honortoolbox.features.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.io.ByteArrayOutputStream
import java.lang.reflect.Method

/**
 * Reads the image currently set as the home-screen (or lock-screen) wallpaper, or one the user
 * picked, as JPEG bytes for a theme.
 *
 * Since Android 13 an app may only read the wallpaper with `READ_WALLPAPER_INTERNAL`, which only
 * the system and the ADB shell hold, so the read goes through Shizuku as the shell. Without
 * Shizuku the public API is still tried, which works on older Android versions.
 */
object CurrentWallpaper {

    private const val TAG = "HtbCurrentWallpaper"
    /** Longest side of the image put into a theme; larger wallpapers are scaled down to this. */
    private const val MAX_SIDE = 4096
    private const val JPEG_QUALITY = 95

    /**
     * JPEG of an image the user picked (e.g. from the gallery), turned upright and scaled down to
     * at most [MAX_SIDE], or null when it can't be decoded. Blocking.
     */
    fun jpegFromUri(context: Context, uri: Uri): ByteArray? = decodeUri(context, uri, MAX_SIDE)?.let(::toJpegAndRecycle)

    /** A small upright copy of the image at [uri] for a preview, or null when it can't be decoded. Blocking. */
    fun thumbnail(context: Context, uri: Uri, maxSide: Int = 320): Bitmap? = decodeUri(context, uri, maxSide)

    private fun decodeUri(context: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder applies the EXIF rotation of camera photos
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = maxSide.toFloat() / maxOf(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
    }.onFailure { Log.w(TAG, "could not decode $uri", it) }.getOrNull()

    /** JPEG of the wallpaper on [which] (a `WallpaperManager.FLAG_*`), or null when it can't be read. Blocking. */
    fun readJpeg(context: Context, which: Int = WallpaperManager.FLAG_SYSTEM): ByteArray? =
        (readViaShizuku(context, which) ?: readViaApi(context, which))?.let(::toJpegAndRecycle)

    /**
     * The wallpaper on [which] as a bitmap, or null when it can't be read (e.g. a live wallpaper,
     * or the lock screen without Shizuku). Blocking; the caller recycles it.
     */
    fun readBitmap(context: Context, which: Int = WallpaperManager.FLAG_SYSTEM): Bitmap? =
        readViaShizuku(context, which) ?: readViaApi(context, which)

    private fun readViaShizuku(context: Context, which: Int): Bitmap? {
        if (!ShizukuWallpaperBinder.isShizukuRunning() || !ShizukuWallpaperBinder.isPermissionGranted()) return null
        return runCatching {
            ShizukuWallpaperBinder.exemptHiddenApis()
            val service = SystemServiceHelper.getSystemService(Context.WALLPAPER_SERVICE) ?: return null
            val iwm = ShizukuWallpaperBinder.asInterface(ShizukuBinderWrapper(service))
            val pkg = ShizukuWallpaperBinder.shellPackage(context)
            val user = ShizukuWallpaperBinder.currentUserId()
            var lastError: Throwable? = null
            for (m in getWallpaperCandidates(iwm.javaClass)) {
                val args = fillArgs(m, pkg, which, user) ?: continue
                val pfd = try {
                    m.invoke(iwm, *args) as? ParcelFileDescriptor
                } catch (t: Throwable) {
                    lastError = t.cause ?: t
                    continue
                } ?: continue
                return pfd.use { BitmapFactory.decodeFileDescriptor(it.fileDescriptor) }
            }
            lastError?.let { Log.w(TAG, "no getWallpaper* call worked", it) }
            null
        }.onFailure { Log.w(TAG, "could not read the wallpaper through Shizuku", it) }.getOrNull()
    }

    /**
     * IWallpaperManager's getWallpaper* methods, newest first. Known signatures:
     *  - getWallpaperWithFeature(String pkg, String featureId, IWallpaperManagerCallback, int which, Bundle, int userId, boolean getCropped) [A14+]
     *  - getWallpaperWithFeature(String pkg, String featureId, IWallpaperManagerCallback, int which, Bundle, int userId)
     *  - getWallpaper(String pkg, IWallpaperManagerCallback, int which, Bundle, int userId)
     */
    private fun getWallpaperCandidates(cls: Class<*>): List<Method> =
        cls.methods
            .filter { (it.name == "getWallpaperWithFeature" || it.name == "getWallpaper") && it.returnType == ParcelFileDescriptor::class.java }
            .sortedWith(compareByDescending<Method> { it.name == "getWallpaperWithFeature" }.thenByDescending { it.parameterCount })

    /**
     * Arguments by type and position: the first String is the calling package, later ones (the
     * attribution tag) null; the first int is `which`, the second the user id; the callback is
     * null; the Bundle receives the size; a boolean asks for the cropped image, as shown on screen.
     * Null when the signature has a parameter of any other type.
     */
    private fun fillArgs(m: Method, pkg: String, which: Int, user: Int): Array<Any?>? {
        var strings = 0
        var ints = 0
        return m.parameterTypes.map { type ->
            when {
                type == String::class.java -> if (strings++ == 0) pkg else null
                type == Int::class.javaPrimitiveType -> when (ints++) {
                    0 -> which
                    1 -> user
                    else -> return null
                }
                type == Boolean::class.javaPrimitiveType -> true
                type == Bundle::class.java -> Bundle()
                type.name == "android.app.IWallpaperManagerCallback" -> null
                else -> return null
            }
        }.toTypedArray()
    }

    private fun readViaApi(context: Context, which: Int): Bitmap? = runCatching {
        val wm = WallpaperManager.getInstance(context)
        // The public API only reads the home wallpaper; a lock-screen request needs Shizuku
        if (which != WallpaperManager.FLAG_SYSTEM) return null
        val drawable = wm.drawable ?: return null
        (drawable as? BitmapDrawable)?.bitmap?.copy(Bitmap.Config.ARGB_8888, false) ?: run {
            val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: return null
            val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: return null
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                drawable.setBounds(0, 0, w, h)
                drawable.draw(Canvas(it))
            }
        }
    }.onFailure { Log.i(TAG, "wallpaper not readable through the public API: ${it.message}") }.getOrNull()

    private fun toJpegAndRecycle(bitmap: Bitmap): ByteArray {
        val scale = MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val sized = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
                .also { bitmap.recycle() }
        } else bitmap
        return ByteArrayOutputStream().also { sized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()
            .also { sized.recycle() }
    }
}
