package com.savsir.honortoolbox.features.icons

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Forced-monochrome glyph extractor inspired by Lawnchair / AOSP Launcher3's
 * `MonochromeIconFactory`, hardened against mid-tone washout, drop shadows,
 * and transparent rounded-square legacy borders.
 *
 * Pure Kotlin (no `android.*` imports) so it can be unit-tested on the JVM.
 */
object IconGlyphProcessor {

    /**
     * Fast path for `AdaptiveIconDrawable` foreground layers that are already
     * a single clean logo/silhouette on a transparent canvas (with optional subtle
     * shading or a soft drop shadow), returning its alpha mask directly instead
     * of flattening over the background.
     *
     * Returns `null` when the foreground fills the outer border or contains
     * multi-tone content so the full adaptive contrast pipeline runs instead.
     */
    fun tryExtractCleanForeground(fgPx: IntArray, size: Int): IntArray? {
        if (size <= 0) return null
        val total = size * size
        if (fgPx.size < total) return null

        var borderTotal = 0
        var borderOpaque = 0
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                if (y == 0 || y == size - 1 || x == 0 || x == size - 1) {
                    borderTotal++
                    if ((fgPx[row + x] ushr 24) >= 128) borderOpaque++
                }
            }
        }
        if (borderTotal > 0 && borderOpaque.toFloat() / borderTotal >= 0.15f) {
            return null
        }

        val hist = IntArray(256)
        var solidCount = 0
        for (i in 0 until total) {
            val c = fgPx[i]
            val a = (c ushr 24) and 0xFF
            if (a >= 200) {
                val v = (((c ushr 16) and 0xFF) + ((c ushr 8) and 0xFF) + (c and 0xFF)) / 3
                hist[v]++
                solidCount++
            }
        }
        val solidRatio = solidCount.toFloat() / total
        if (solidCount == 0 || solidRatio < 0.02f || solidRatio > 0.65f) {
            return null
        }

        val p05 = percentile(hist, solidCount, 0.05f)
        val p50 = percentile(hist, solidCount, 0.50f)
        val p95 = percentile(hist, solidCount, 0.95f)
        if (p95 - p05 >= 55 || hasInteriorContrast(hist, solidCount, p50)) {
            return null
        }

        val stripShadow = p50 >= 160
        return IntArray(total) { i ->
            val c = fgPx[i]
            val a = (c ushr 24) and 0xFF
            if (stripShadow && a < 180) {
                val v = (((c ushr 16) and 0xFF) + ((c ushr 8) and 0xFF) + (c and 0xFF)) / 3
                if (v < 80) 0 else a
            } else {
                a
            }
        }
    }

    /**
     * Converts a flattened adaptive icon ([flatPx], size [bitmapSize] x [bitmapSize]
     * drawn on a **transparent** canvas) into a centered [iconSize] x [iconSize]
     * alpha mask (0..255).
     *
     * Uses a percentile-based luminance range over opaque pixels (`a >= 128`),
     * samples opaque outer-band pixels to anchor the background end before
     * running AOSP's quadratic contrast curve, multiplies by source alpha, and
     * boosts dim mid-tone foregrounds to full Material You clarity.
     */
    fun generateAdaptiveMono(
        flatPx: IntArray,
        bitmapSize: Int,
        iconSize: Int,
    ): IntArray {
        if (bitmapSize <= 0 || iconSize <= 0 || iconSize > bitmapSize) {
            val safe = iconSize.coerceAtLeast(1)
            return IntArray(safe * safe)
        }
        val total = bitmapSize * bitmapSize
        if (flatPx.size < total) {
            return IntArray(iconSize * iconSize)
        }

        val lum = IntArray(total)
        val alphas = IntArray(total)
        val hist = IntArray(256)
        var opaqueCount = 0
        var rawMin = 0xFF
        var rawMax = 0x00

        for (i in 0 until total) {
            val c = flatPx[i]
            val a = (c ushr 24) and 0xFF
            alphas[i] = a
            val v = (((c ushr 16) and 0xFF) + ((c ushr 8) and 0xFF) + (c and 0xFF)) / 3
            lum[i] = v
            if (a >= 128) {
                hist[v]++
                opaqueCount++
                if (v < rawMin) rawMin = v
                if (v > rawMax) rawMax = v
            }
        }

        if (opaqueCount == 0) {
            return IntArray(iconSize * iconSize)
        }

        var lo = percentile(hist, opaqueCount, 0.01f)
        var hi = percentile(hist, opaqueCount, 0.99f)
        if (hi - lo < 16) {
            lo = rawMin
            hi = rawMax
        }
        if (lo >= hi) {
            return IntArray(iconSize * iconSize)
        }

        val edgePixelLength = (bitmapSize * (bitmapSize - iconSize)) / 2
        var edgeSum = 0L
        var edgeCount = 0
        if (edgePixelLength > 0 && edgePixelLength * 2 <= total) {
            for (i in 0 until edgePixelLength) {
                if (alphas[i] >= 128) {
                    edgeSum += lum[i]
                    edgeCount++
                }
            }
            val tailStart = total - edgePixelLength
            for (i in tailStart until total) {
                if (alphas[i] >= 128) {
                    edgeSum += lum[i]
                    edgeCount++
                }
            }
        }

        val cropOffset = (bitmapSize - iconSize) / 2
        if (edgeCount == 0) {
            val rim = (iconSize * 0.15f).roundToInt().coerceAtLeast(1)
            for (y in 0 until iconSize) {
                val srcRow = (cropOffset + y) * bitmapSize + cropOffset
                val inYEdge = y < rim || y >= iconSize - rim
                for (x in 0 until iconSize) {
                    if (inYEdge || x < rim || x >= iconSize - rim) {
                        val idx = srcRow + x
                        if (alphas[idx] >= 128) {
                            edgeSum += lum[idx]
                            edgeCount++
                        }
                    }
                }
            }
        }

        val edgeAverage = if (edgeCount > 0) edgeSum.toFloat() / edgeCount else lo.toFloat()
        val flipColor = (edgeAverage - lo) / (hi - lo).toFloat() > 0.5f

        val effLo: Int
        val effHi: Int
        if (!flipColor) {
            effLo = maxOf(lo, edgeAverage.roundToInt()).coerceAtMost(hi - 24).coerceAtLeast(lo)
            effHi = hi
        } else {
            effLo = lo
            effHi = minOf(hi, edgeAverage.roundToInt()).coerceAtLeast(lo + 24).coerceAtMost(hi)
        }
        val range = (effHi - effLo).coerceAtLeast(1).toFloat()

        val out = IntArray(iconSize * iconSize)
        for (y in 0 until iconSize) {
            val srcRow = (cropOffset + y) * bitmapSize + cropOffset
            val dstRow = y * iconSize
            for (x in 0 until iconSize) {
                val idx = srcRow + x
                val a = alphas[idx]
                if (a == 0) {
                    out[dstRow + x] = 0
                } else {
                    var p1 = ((lum[idx] - effLo) * 255f / range).roundToInt().coerceIn(0, 255)
                    if (flipColor) p1 = 255 - p1
                    val contrast = applyContrastCurve(p1)
                    out[dstRow + x] = ((contrast * a) + 127) / 255
                }
            }
        }

        boostDimForeground(out)
        return out
    }

    /**
     * Converts a legacy (non-adaptive) [size] x [size] icon bitmap into a
     * monochrome alpha mask (0..255).
     *
     * Handles clean transparent-background silhouettes, full-bleed square icons,
     * and rounded-square PNG icons with transparent corners without allowing
     * transparent corners or outer shadows to wash out the foreground tone.
     */
    fun generateLegacyMono(px: IntArray, size: Int): IntArray {
        if (size <= 0) return IntArray(0)
        val total = size * size
        if (px.size < total) return IntArray(total)

        var borderTotal = 0
        var borderOpaque = 0
        var minX = size
        var maxX = -1
        var minY = size
        var maxY = -1
        val lum = IntArray(total)
        val alphas = IntArray(total)
        val solidHist = IntArray(256)
        var solidCount = 0
        var solidMin = 0xFF
        var solidMax = 0x00

        val opaqueHist = IntArray(256)
        var opaqueCount = 0
        var opaqueMin = 0xFF
        var opaqueMax = 0x00

        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                val idx = row + x
                val c = px[idx]
                val a = (c ushr 24) and 0xFF
                alphas[idx] = a
                val v = (((c ushr 16) and 0xFF) + ((c ushr 8) and 0xFF) + (c and 0xFF)) / 3
                lum[idx] = v

                if (y == 0 || y == size - 1 || x == 0 || x == size - 1) {
                    borderTotal++
                    if (a >= 128) borderOpaque++
                }
                if (a >= 128) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    opaqueHist[v]++
                    opaqueCount++
                    if (v < opaqueMin) opaqueMin = v
                    if (v > opaqueMax) opaqueMax = v
                }
                if (a >= 180) {
                    solidHist[v]++
                    solidCount++
                    if (v < solidMin) solidMin = v
                    if (v > solidMax) solidMax = v
                }
            }
        }

        if (opaqueCount == 0 || maxX < minX) {
            return IntArray(total)
        }

        val useSolid = solidCount >= 16
        val hist = if (useSolid) solidHist else opaqueHist
        val histCount = if (useSolid) solidCount else opaqueCount
        val rawMin = if (useSolid) solidMin else opaqueMin
        val rawMax = if (useSolid) solidMax else opaqueMax
        val rimThreshold = if (useSolid) 180 else 128

        val p01 = percentile(hist, histCount, 0.01f)
        val p05 = percentile(hist, histCount, 0.05f)
        val p50 = percentile(hist, histCount, 0.50f)
        val p95 = percentile(hist, histCount, 0.95f)
        val p99 = percentile(hist, histCount, 0.99f)

        val borderOpaqueRatio = if (borderTotal > 0) borderOpaque.toFloat() / borderTotal else 0f
        if (borderOpaqueRatio < 0.5f && p95 - p05 < 55 && !hasInteriorContrast(hist, histCount, p50)) {
            val stripShadow = p50 >= 160
            return IntArray(total) { i ->
                val a = alphas[i]
                if (stripShadow && a < 180 && lum[i] < 80) 0 else a
            }
        }

        var lo = p01
        var hi = p99
        if (hi - lo < 16) {
            lo = rawMin
            hi = rawMax
        }
        if (lo >= hi) {
            return alphas
        }

        val edgeBand = (maxOf(maxX - minX + 1, maxY - minY + 1) * 0.12f).roundToInt().coerceAtLeast(1)
        var rimSum = 0L
        var rimCount = 0
        for (y in minY..maxY) {
            val row = y * size
            val inYEdge = (y - minY < edgeBand) || (maxY - y < edgeBand)
            for (x in minX..maxX) {
                val idx = row + x
                if (alphas[idx] >= rimThreshold && (inYEdge || (x - minX < edgeBand) || (maxX - x < edgeBand))) {
                    rimSum += lum[idx]
                    rimCount++
                }
            }
        }

        val edgeAverage = if (rimCount > 0) rimSum.toFloat() / rimCount else lo.toFloat()
        val flipColor = (edgeAverage - lo) / (hi - lo).toFloat() > 0.5f

        val effLo: Int
        val effHi: Int
        if (!flipColor) {
            effLo = maxOf(lo, edgeAverage.roundToInt()).coerceAtMost(hi - 24).coerceAtLeast(lo)
            effHi = hi
        } else {
            effLo = lo
            effHi = minOf(hi, edgeAverage.roundToInt()).coerceAtLeast(lo + 24).coerceAtMost(hi)
        }
        val range = (effHi - effLo).coerceAtLeast(1).toFloat()

        val out = IntArray(total) { i ->
            val a = alphas[i]
            if (a == 0) {
                0
            } else {
                var p1 = ((lum[i] - effLo) * 255f / range).roundToInt().coerceIn(0, 255)
                if (flipColor) p1 = 255 - p1
                val contrast = applyContrastCurve(p1)
                ((contrast * a) + 127) / 255
            }
        }

        boostDimForeground(out)
        return out
    }

    private fun hasInteriorContrast(hist: IntArray, count: Int, median: Int): Boolean {
        if (count <= 0) return false
        var contrastCount = 0
        for (v in hist.indices) {
            if (abs(v - median) >= 50) {
                contrastCount += hist[v]
            }
        }
        return contrastCount.toFloat() / count >= 0.005f
    }

    private fun boostDimForeground(out: IntArray) {
        val hist = IntArray(256)
        var fgCount = 0
        for (a in out) {
            if (a >= 48) {
                hist[a.coerceIn(0, 255)]++
                fgCount++
            }
        }
        if (fgCount < 16) return
        val fgP98 = percentile(hist, fgCount, 0.98f)
        if (fgP98 in 64..210) {
            val factor = minOf(255f / fgP98, 1.8f)
            for (i in out.indices) {
                out[i] = (out[i] * factor).roundToInt().coerceIn(0, 255)
            }
        }
    }

    private fun percentile(hist: IntArray, count: Int, q: Float): Int {
        if (count <= 0) return 0
        val target = (count * q).roundToInt().coerceIn(1, count)
        var seen = 0
        for (v in hist.indices) {
            seen += hist[v]
            if (seen >= target) return v
        }
        return hist.lastIndex
    }

    /** Phase 2 quadratic S-curve from AOSP `MonochromeIconFactory.generateMono`. */
    private fun applyContrastCurve(p: Int): Int {
        return if (p > 128) {
            (255 - ((1.0 - (p - 128) / 128.0) * (255 - p)).toInt()).coerceIn(0, 255)
        } else {
            (((1.0 - (128 - p) / 128.0) * p).toInt()).coerceIn(0, 255)
        }
    }
}
