package com.savsir.honortoolbox.features.icons

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Forced-monochrome glyph extractor inspired by Lawnchair / AOSP Launcher3's
 * `MonochromeIconFactory`, hardened with:
 * - Rec.709 perceptual luma + Redmean perceptual colour distance (no isoluminant or yellow washout)
 * - 4-edge least-squares plane fitting for gradient backgrounds
 * - Bi-polar / chromatic polarity preservation (no half-logo clipping on mid-tone plates)
 * - Shaped-object silhouette preservation vs. container-plate peeling
 * - Frosted-glass translucent layer recovery + soft noise-gated body boost
 * - Multi-tier quality gate with chroma and RGB Sobel edge fallbacks
 *
 * Pure Kotlin (no `android.*` imports) so it can be unit-tested on the JVM.
 */
object IconGlyphProcessor {

    /** Tight bounding box of visible pixels within a square alpha mask. */
    data class OpticalBounds(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int) {
        val width: Int get() = maxX - minX + 1
        val height: Int get() = maxY - minY + 1
    }

    private data class BgModel(
        val bgR: Int,
        val bgG: Int,
        val bgB: Int,
        val bgLuma: Int,
        val rimSpread: Int,
        val rimP90: Int,
        val usePlane: Boolean,
        val planeR: FloatArray,
        val planeG: FloatArray,
        val planeB: FloatArray,
    ) {
        fun bgAt(x: Int, y: Int): Int {
            if (!usePlane) return (bgR shl 16) or (bgG shl 8) or bgB
            val r = (planeR[0] * x + planeR[1] * y + planeR[2]).roundToInt().coerceIn(0, 255)
            val g = (planeG[0] * x + planeG[1] * y + planeG[2]).roundToInt().coerceIn(0, 255)
            val b = (planeB[0] * x + planeB[1] * y + planeB[2]).roundToInt().coerceIn(0, 255)
            return (r shl 16) or (g shl 8) or b
        }
    }

    /**
     * Returns true when [fgPx] ([size] x [size]) is a floating foreground graphic on a
     * transparent canvas rather than a full-bleed plate.
     */
    fun isFloatingForeground(fgPx: IntArray, size: Int): Boolean {
        if (size <= 0) return false
        val total = size * size
        if (fgPx.size < total) return false

        var borderTotal = 0
        var borderOpaque = 0
        var solidCount = 0
        for (y in 0 until size) {
            val row = y * size
            val onYBorder = y == 0 || y == size - 1
            for (x in 0 until size) {
                val a = (fgPx[row + x] ushr 24) and 0xFF
                if (onYBorder || x == 0 || x == size - 1) {
                    borderTotal++
                    if (a >= 128) borderOpaque++
                }
                if (a >= 200) solidCount++
            }
        }
        if (borderTotal > 0 && borderOpaque.toFloat() / borderTotal >= 0.15f) {
            return false
        }
        val solidRatio = solidCount.toFloat() / total
        return solidCount > 0 && solidRatio in 0.02f..0.72f
    }

    /**
     * Fast path for `AdaptiveIconDrawable` foreground layers that are already
     * a floating graphic on a transparent canvas (monochrome, smooth gradient,
     * multi-colour logo, frosted-glass layers, or shaped object), returning its
     * cleaned alpha mask directly instead of flattening over `icon.background`.
     *
     * Returns `null` when the foreground fills the outer border or is a uniform
     * container badge with an inner contrasting symbol so badge/adaptive contrast
     * extraction runs instead.
     */
    fun tryExtractCleanForeground(fgPx: IntArray, size: Int): IntArray? {
        if (!isFloatingForeground(fgPx, size)) return null
        val total = size * size

        var minX = size
        var maxX = -1
        var minY = size
        var maxY = -1
        var opaqueCount = 0
        var solidCount = 0
        val lumaHist = IntArray(256)

        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                val c = fgPx[row + x]
                val a = (c ushr 24) and 0xFF
                if (a >= 128) {
                    opaqueCount++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                if (a >= 200) {
                    solidCount++
                    lumaHist[luma(c)]++
                }
            }
        }
        if (opaqueCount == 0 || maxX < minX || solidCount == 0) return null

        val bboxW = maxX - minX + 1
        val bboxH = maxY - minY + 1
        val bboxFill = opaqueCount.toFloat() / (bboxW * bboxH)
        val aspect = bboxW.toFloat() / bboxH.coerceAtLeast(1)
        val p50 = percentile(lumaHist, solidCount, 0.50f)

        val (rimR, rimG, rimB, rimSpread) = analyzeRimColor(
            px = fgPx,
            size = size,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
            alphaThreshold = 200,
        ) ?: return cleanSilhouetteAlpha(fgPx, size, p50)

        val hasColorContrast = hasInteriorColorContrast(fgPx, total, rimR, rimG, rimB, alphaThreshold = 200)
        val isContainerBadge = bboxFill >= 0.72f && aspect in 0.80f..1.25f && rimSpread < 38 && hasColorContrast
        if (isContainerBadge) {
            return null
        }

        if (!hasColorContrast || rimSpread >= 38) {
            return cleanSilhouetteAlpha(fgPx, size, p50)
        }
        return carveShapedObjectSilhouette(fgPx, size, rimR, rimG, rimB, p50)
    }

    /**
     * Converts a flattened adaptive icon ([flatPx], size [bitmapSize] x [bitmapSize]
     * drawn on a **transparent** canvas) into a centered [iconSize] x [iconSize]
     * alpha mask (0..255).
     *
     * Computes background models and histograms strictly over the visible [iconSize] x [iconSize]
     * viewport, uses 4-edge least-squares plane fitting to cancel gradients, combines Rec.709 luma
     * and Redmean perceptual colour distance with polarity protection, and falls back to chroma or
     * Sobel edge extraction if the primary mask fails health checks.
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
        val flatTotal = bitmapSize * bitmapSize
        if (flatPx.size < flatTotal) {
            return IntArray(iconSize * iconSize)
        }

        val cropOffset = (bitmapSize - iconSize) / 2
        val total = iconSize * iconSize
        val cropPx = IntArray(total)
        val alphas = IntArray(total)
        var opaqueCount = 0

        for (y in 0 until iconSize) {
            val srcRow = (cropOffset + y) * bitmapSize + cropOffset
            val dstRow = y * iconSize
            for (x in 0 until iconSize) {
                val c = flatPx[srcRow + x]
                cropPx[dstRow + x] = c
                val a = (c ushr 24) and 0xFF
                alphas[dstRow + x] = a
                if (a >= 128) opaqueCount++
            }
        }

        if (opaqueCount == 0) {
            return IntArray(total)
        }

        val rimBand = (iconSize * 0.10f).roundToInt().coerceIn(2, maxOf(2, iconSize / 4))
        val rimList = ArrayList<Int>(iconSize * rimBand * 2)
        for (y in 0 until iconSize) {
            val row = y * iconSize
            val inY = y < rimBand || y >= iconSize - rimBand
            for (x in 0 until iconSize) {
                if (inY || x < rimBand || x >= iconSize - rimBand) {
                    val idx = row + x
                    if (alphas[idx] >= 128) rimList.add(idx)
                }
            }
        }
        if (rimList.isEmpty()) {
            for (i in 0 until total) {
                if (alphas[i] >= 128) rimList.add(i)
            }
        }

        val bgModel = fitBackgroundModel(cropPx, iconSize, rimList.toIntArray())
        return extractFromBackground(cropPx, alphas, iconSize, bgModel)
    }

    /**
     * Converts a legacy (non-adaptive) [size] x [size] icon bitmap into a
     * monochrome alpha mask (0..255).
     *
     * Handles clean silhouettes, frosted-glass translucent layers, shaped objects
     * (carving high-contrast interior details rather than erasing the object body),
     * rounded-square container plates, and full-bleed icons with gradient backgrounds.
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
        val alphas = IntArray(total)
        val solidHist = IntArray(256)
        val opaqueHist = IntArray(256)
        var solidCount = 0
        var opaqueCount = 0

        for (y in 0 until size) {
            val row = y * size
            val onYBorder = y == 0 || y == size - 1
            for (x in 0 until size) {
                val idx = row + x
                val c = px[idx]
                val a = (c ushr 24) and 0xFF
                alphas[idx] = a
                val v = luma(c)

                if (onYBorder || x == 0 || x == size - 1) {
                    borderTotal++
                    if (a >= 128) borderOpaque++
                }
                if (a >= 128) {
                    opaqueCount++
                    opaqueHist[v]++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                if (a >= 180) {
                    solidCount++
                    solidHist[v]++
                }
            }
        }

        if (opaqueCount == 0 || maxX < minX) {
            return IntArray(total)
        }

        val useSolid = solidCount >= 16
        val hist = if (useSolid) solidHist else opaqueHist
        val histCount = if (useSolid) solidCount else opaqueCount
        val rimThreshold = if (useSolid) 180 else 128
        val p50 = percentile(hist, histCount, 0.50f)

        val borderOpaqueRatio = if (borderTotal > 0) borderOpaque.toFloat() / borderTotal else 0f
        if (borderOpaqueRatio < 0.5f) {
            val bboxW = maxX - minX + 1
            val bboxH = maxY - minY + 1
            val bboxFill = opaqueCount.toFloat() / (bboxW * bboxH)
            val aspect = bboxW.toFloat() / bboxH.coerceAtLeast(1)

            val rimInfo = analyzeRimColor(
                px = px,
                size = size,
                minX = minX,
                maxX = maxX,
                minY = minY,
                maxY = maxY,
                alphaThreshold = rimThreshold,
            )
            if (rimInfo == null) {
                return cleanSilhouetteAlpha(px, size, p50)
            }
            val (rimR, rimG, rimB, rimSpread) = rimInfo
            val hasContrast = hasInteriorColorContrast(px, total, rimR, rimG, rimB, rimThreshold)
            val isContainerPlate = bboxFill >= 0.72f && aspect in 0.80f..1.25f && rimSpread < 40

            if (!hasContrast && rimSpread < 40) {
                return cleanSilhouetteAlpha(px, size, p50)
            }
            if (!isContainerPlate) {
                return if (rimSpread >= 38) {
                    cleanSilhouetteAlpha(px, size, p50)
                } else {
                    carveShapedObjectSilhouette(px, size, rimR, rimG, rimB, p50)
                }
            }

            val edgeBand = (maxOf(bboxW, bboxH) * 0.12f).roundToInt().coerceAtLeast(1)
            val rimList = ArrayList<Int>(bboxW * edgeBand * 2)
            for (y in minY..maxY) {
                val row = y * size
                val inYEdge = (y - minY < edgeBand) || (maxY - y < edgeBand)
                for (x in minX..maxX) {
                    val idx = row + x
                    if (alphas[idx] >= rimThreshold && (inYEdge || (x - minX < edgeBand) || (maxX - x < edgeBand))) {
                        rimList.add(idx)
                    }
                }
            }
            val bgModel = fitBackgroundModel(px, size, rimList.toIntArray())
            return extractFromBackground(px, alphas, size, bgModel)
        }

        val edgeBand = (size * 0.10f).roundToInt().coerceIn(2, maxOf(2, size / 4))
        val rimList = ArrayList<Int>(size * edgeBand * 2)
        for (y in 0 until size) {
            val row = y * size
            val inYEdge = y < edgeBand || y >= size - edgeBand
            for (x in 0 until size) {
                val idx = row + x
                if (alphas[idx] >= rimThreshold && (inYEdge || x < edgeBand || x >= size - edgeBand)) {
                    rimList.add(idx)
                }
            }
        }
        val bgModel = fitBackgroundModel(px, size, rimList.toIntArray())
        return extractFromBackground(px, alphas, size, bgModel)
    }

    /**
     * Checks whether a generated alpha mask has healthy foreground coverage
     * (neither essentially blank nor an almost-solid opaque block).
     */
    fun isMaskHealthy(mask: IntArray): Boolean {
        if (mask.isEmpty()) return false
        var visible = 0
        var solid = 0
        for (a in mask) {
            if (a >= 48) visible++
            if (a >= 160) solid++
        }
        val visRatio = visible.toFloat() / mask.size
        val solidRatio = solid.toFloat() / mask.size
        return visRatio in 0.005f..0.80f && solidRatio >= 0.003f
    }

    /**
     * Validates an Android 13+ `<monochrome>` layer bitmap ([px], size [size] x [size])
     * and normalizes dim alpha masks to full contrast. Returns `null` when empty,
     * near-solid, or when a wide-coverage layer contains multi-colour content (broken OEM/app
     * monochrome layer).
     */
    fun validateAndNormalizeMonochrome(px: IntArray, size: Int): IntArray? {
        if (size <= 0) return null
        val total = size * size
        if (px.size < total) return null

        var opaque = 0
        for (i in 0 until total) {
            if ((px[i] ushr 24) >= 128) opaque++
        }
        val coverage = opaque.toFloat() / total
        if (coverage < 0.006f || coverage > 0.80f) {
            return null
        }

        if (coverage > 0.50f) {
            val rHist = IntArray(256)
            val gHist = IntArray(256)
            val bHist = IntArray(256)
            for (i in 0 until total) {
                val c = px[i]
                if ((c ushr 24) >= 128) {
                    rHist[(c ushr 16) and 0xFF]++
                    gHist[(c ushr 8) and 0xFF]++
                    bHist[c and 0xFF]++
                }
            }
            val medR = percentile(rHist, opaque, 0.50f)
            val medG = percentile(gHist, opaque, 0.50f)
            val medB = percentile(bHist, opaque, 0.50f)
            val distHist = IntArray(256)
            for (i in 0 until total) {
                val c = px[i]
                if ((c ushr 24) >= 128) {
                    val d = colorDistance(
                        (c ushr 16) and 0xFF,
                        (c ushr 8) and 0xFF,
                        c and 0xFF,
                        medR,
                        medG,
                        medB,
                    )
                    distHist[d]++
                }
            }
            if (percentile(distHist, opaque, 0.95f) >= 55) {
                return null
            }
        }

        val out = IntArray(total) { i -> (px[i] ushr 24) and 0xFF }
        val hist = IntArray(256)
        var fgCount = 0
        for (a in out) {
            if (a >= 24) {
                hist[a]++
                fgCount++
            }
        }
        if (fgCount >= 8) {
            val p95 = percentile(hist, fgCount, 0.95f)
            if (p95 in 24..225) {
                val scale = minOf(255f / p95, 3.0f)
                for (i in out.indices) {
                    out[i] = (out[i] * scale).roundToInt().coerceIn(0, 255)
                }
            }
        }
        return out
    }

    /**
     * Finds the tight optical bounding box of pixels with `alpha >= [threshold]`
     * (falling back to `alpha >= 1` if none meet [threshold]).
     */
    fun findOpticalBounds(alpha: IntArray, size: Int, threshold: Int = 32): OpticalBounds? {
        if (size <= 0 || alpha.size < size * size) return null
        fun scan(thresh: Int): OpticalBounds? {
            var minX = size
            var maxX = -1
            var minY = size
            var maxY = -1
            for (y in 0 until size) {
                val row = y * size
                for (x in 0 until size) {
                    if (alpha[row + x] >= thresh) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            return if (maxX >= minX && maxY >= minY) OpticalBounds(minX, minY, maxX, maxY) else null
        }
        return scan(threshold) ?: if (threshold > 1) scan(1) else null
    }

    private fun extractFromBackground(
        px: IntArray,
        alphas: IntArray,
        size: Int,
        bgModel: BgModel,
    ): IntArray {
        val total = size * size
        val dist = IntArray(total)
        val signedLuma = IntArray(total)
        val chromas = IntArray(total)
        val bgFloor = maxOf(bgModel.rimP90 + 4, 12).coerceAtMost(48)

        var brightCount = 0
        var darkCount = 0
        var chromaCount = 0

        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                val idx = row + x
                val a = alphas[idx]
                if (a < 16) continue
                val c = px[idx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val bg = bgModel.bgAt(x, y)
                val bgR = (bg ushr 16) and 0xFF
                val bgG = (bg ushr 8) and 0xFF
                val bgB = bg and 0xFF
                val d = colorDistance(r, g, b, bgR, bgG, bgB)
                val sl = luma(c) - luma(bg)
                val ch = maxOf(r, g, b) - minOf(r, g, b)
                dist[idx] = d
                signedLuma[idx] = sl
                chromas[idx] = ch

                if (a >= 128 && d > bgFloor) {
                    when {
                        sl >= 18 -> brightCount++
                        sl <= -18 -> darkCount++
                        else -> chromaCount++
                    }
                }
            }
        }

        val onlyBrightDominant = brightCount >= 16 &&
            darkCount < (brightCount * 0.15f) &&
            chromaCount < (brightCount * 0.25f)
        val onlyDarkDominant = darkCount >= 16 &&
            brightCount < (darkCount * 0.15f) &&
            chromaCount < (darkCount * 0.25f)

        val scores = IntArray(total)
        val scoreHist = IntArray(256)
        var scoreCount = 0
        var scoreMax = 0

        for (i in 0 until total) {
            val a = alphas[i]
            if (a < 16) continue
            val d = dist[i]
            val sl = signedLuma[i]
            val ch = chromas[i]
            val s = when {
                onlyBrightDominant -> {
                    val isDarkShadow = sl < -10 && ch < 40
                    if (isDarkShadow) 0 else if (sl > 0 || (d >= bgFloor + 30 && ch >= 45 && sl >= -15)) d else 0
                }
                onlyDarkDominant -> {
                    val isBrightGlint = sl > 10 && ch < 40
                    if (isBrightGlint) 0 else if (sl < 0 || (d >= bgFloor + 30 && ch >= 45 && sl <= 15)) d else 0
                }
                else -> d
            }
            scores[i] = s
            if (a >= 128 && s > bgFloor) {
                scoreHist[s]++
                scoreCount++
                if (s > scoreMax) scoreMax = s
            }
        }

        if (scoreCount > 0) {
            val fgCeilBase = if (scoreCount >= 16) percentile(scoreHist, scoreCount, 0.90f) else scoreMax
            val fgCeil = maxOf(
                bgFloor + 24,
                minOf(fgCeilBase, maxOf(bgFloor + 95, (fgCeilBase * 0.72f).roundToInt())),
            )
            val range = (fgCeil - bgFloor).coerceAtLeast(1).toFloat()

            val out = IntArray(total) { i ->
                val a = alphas[i]
                val s = scores[i]
                if (a == 0 || s <= bgFloor) {
                    0
                } else {
                    val p1 = ((s - bgFloor) * 255f / range).roundToInt().coerceIn(0, 255)
                    val mapped = applyGentleContrastCurve(p1)
                    ((mapped * a) + 127) / 255
                }
            }
            finalizeMask(out)
            if (isMaskHealthy(out)) return out
        }

        // Tier 2: pure unsigned colour-distance pass with flat median background.
        val tier2 = extractChromaFallback(px, alphas, total, bgModel)
        if (isMaskHealthy(tier2)) return tier2

        // Tier 3: RGB Sobel edge contour recovery so no icon ends up blank or solid.
        val tier3 = extractEdgeFallback(px, alphas, size)
        if (isMaskHealthy(tier3)) return tier3

        return if (scoreCount > 0) tier2 else tier3
    }

    private fun extractChromaFallback(
        px: IntArray,
        alphas: IntArray,
        total: Int,
        bgModel: BgModel,
    ): IntArray {
        val dist = IntArray(total)
        val hist = IntArray(256)
        var count = 0
        var maxD = 0
        val floor = 10
        for (i in 0 until total) {
            val a = alphas[i]
            if (a < 16) continue
            val c = px[i]
            val d = colorDistance(
                (c ushr 16) and 0xFF,
                (c ushr 8) and 0xFF,
                c and 0xFF,
                bgModel.bgR,
                bgModel.bgG,
                bgModel.bgB,
            )
            dist[i] = d
            if (a >= 128 && d > floor) {
                hist[d]++
                count++
                if (d > maxD) maxD = d
            }
        }
        if (count == 0) return IntArray(total)
        val ceil = maxOf(if (count >= 16) percentile(hist, count, 0.85f) else maxD, floor + 20)
        val range = (ceil - floor).coerceAtLeast(1).toFloat()
        val out = IntArray(total) { i ->
            val a = alphas[i]
            val d = dist[i]
            if (a == 0 || d <= floor) 0
            else {
                val p1 = ((d - floor) * 255f / range).roundToInt().coerceIn(0, 255)
                ((p1 * a) + 127) / 255
            }
        }
        finalizeMask(out)
        return out
    }

    private fun extractEdgeFallback(px: IntArray, alphas: IntArray, size: Int): IntArray {
        val total = size * size
        if (size < 3) return IntArray(total)
        val edge = IntArray(total)
        val hist = IntArray(256)
        var count = 0
        var maxE = 0

        for (y in 1 until size - 1) {
            val rowM = (y - 1) * size
            val row = y * size
            val rowP = (y + 1) * size
            for (x in 1 until size - 1) {
                val idx = row + x
                if (alphas[idx] < 64) continue
                var bestGrad = 0
                for (shift in intArrayOf(16, 8, 0)) {
                    val tl = (px[rowM + x - 1] ushr shift) and 0xFF
                    val tc = (px[rowM + x] ushr shift) and 0xFF
                    val tr = (px[rowM + x + 1] ushr shift) and 0xFF
                    val ml = (px[row + x - 1] ushr shift) and 0xFF
                    val mc = (px[row + x] ushr shift) and 0xFF
                    val mr = (px[row + x + 1] ushr shift) and 0xFF
                    val bl = (px[rowP + x - 1] ushr shift) and 0xFF
                    val bc = (px[rowP + x] ushr shift) and 0xFF
                    val br = (px[rowP + x + 1] ushr shift) and 0xFF
                    val gx = -tl - 2 * ml - bl + tr + 2 * mr + br
                    val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
                    val sobel = (abs(gx) + abs(gy)) ushr 2
                    val localDiff = maxOf(abs(mc - ml), abs(mc - mr), abs(mc - tc), abs(mc - bc))
                    val mag = maxOf(sobel, localDiff)
                    if (mag > bestGrad) bestGrad = mag
                }
                val clipped = bestGrad.coerceIn(0, 255)
                edge[idx] = clipped
                if (clipped >= 4) {
                    hist[clipped]++
                    count++
                    if (clipped > maxE) maxE = clipped
                }
            }
        }
        if (count == 0) return IntArray(total)

        // Mild 3x3 max dilation so 1-px Sobel contours stay legible at launcher scale.
        val dilated = IntArray(total)
        for (y in 1 until size - 1) {
            val row = y * size
            for (x in 1 until size - 1) {
                var m = 0
                for (dy in -1..1) {
                    val rOff = (y + dy) * size + x
                    for (dx in -1..1) {
                        val v = edge[rOff + dx]
                        if (v > m) m = v
                    }
                }
                val a = alphas[row + x]
                dilated[row + x] = ((m * a) + 127) / 255
            }
        }

        val refPeak = if (count >= 16) percentile(hist, count, 0.90f) else maxE
        val floor = maxOf(2, refPeak / 5)
        val ceil = maxOf(refPeak, floor + 4)
        val range = (ceil - floor).coerceAtLeast(1).toFloat()
        for (i in 0 until total) {
            val v = dilated[i]
            dilated[i] = if (v <= floor) 0 else ((v - floor) * 255f / range).roundToInt().coerceIn(0, 255)
        }
        finalizeMask(dilated)
        return dilated
    }

    private fun cleanSilhouetteAlpha(px: IntArray, size: Int, solidP50: Int): IntArray {
        val total = size * size
        val out = IntArray(total)
        var semiCount = 0
        var visCount = 0

        for (i in 0 until total) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            val v = luma(c)
            val ch = chroma(c)
            val isShadow = a < 180 && ch < 30 && ((solidP50 >= 140 && v < 85) || (v < solidP50 - 45 && v < 100))
            val cleaned = if (isShadow) 0 else a
            out[i] = cleaned
            if (cleaned >= 32) visCount++
            if (cleaned in 55..215) semiCount++
        }

        if (visCount >= 32 && semiCount.toFloat() / visCount >= 0.03f) {
            for (i in 0 until total) {
                val a = out[i]
                if (a in 55..235) {
                    out[i] = (255f * (a / 255f).pow(0.55f)).roundToInt().coerceIn(a, 255)
                }
            }
        }
        return out
    }

    private fun carveShapedObjectSilhouette(
        px: IntArray,
        size: Int,
        rimR: Int,
        rimG: Int,
        rimB: Int,
        solidP50: Int,
    ): IntArray {
        val base = cleanSilhouetteAlpha(px, size, solidP50)
        val total = size * size
        if (size < 7) return base

        val interiorMask = BooleanArray(total)
        var solidTotal = 0
        var carveCandidates = 0
        val interiorDistances = IntArray(total)

        for (y in 2 until size - 2) {
            val row = y * size
            for (x in 2 until size - 2) {
                val idx = row + x
                if (base[idx] < 128) continue
                solidTotal++

                var allOpaque = true
                for (dy in -2..2) {
                    val nRow = (y + dy) * size + x
                    for (dx in -2..2) {
                        if (base[nRow + dx] < 128) {
                            allOpaque = false
                            break
                        }
                    }
                    if (!allOpaque) break
                }
                if (!allOpaque) continue

                val c = px[idx]
                val d = colorDistance(
                    (c ushr 16) and 0xFF,
                    (c ushr 8) and 0xFF,
                    c and 0xFF,
                    rimR,
                    rimG,
                    rimB,
                )
                interiorMask[idx] = true
                interiorDistances[idx] = d
                if (d >= 65) carveCandidates++
            }
        }

        if (solidTotal == 0) return base
        val carveRatio = carveCandidates.toFloat() / solidTotal
        if (carveRatio !in 0.01f..0.55f) return base

        for (i in 0 until total) {
            if (!interiorMask[i]) continue
            val d = interiorDistances[i]
            if (d > 60) {
                val carve = ((d - 60) / 45f).coerceIn(0f, 1f)
                base[i] = (base[i] * (1f - carve)).roundToInt().coerceIn(0, 255)
            }
        }
        return base
    }

    private data class RimColorInfo(val r: Int, val g: Int, val b: Int, val spread: Int)

    private fun analyzeRimColor(
        px: IntArray,
        size: Int,
        minX: Int,
        maxX: Int,
        minY: Int,
        maxY: Int,
        alphaThreshold: Int,
    ): RimColorInfo? {
        val bboxW = maxX - minX + 1
        val bboxH = maxY - minY + 1
        val edgeBand = (maxOf(bboxW, bboxH) * 0.12f).roundToInt().coerceAtLeast(1)
        val rHist = IntArray(256)
        val gHist = IntArray(256)
        val bHist = IntArray(256)
        val rimIndices = ArrayList<Int>(bboxW * edgeBand * 2)

        for (y in minY..maxY) {
            val row = y * size
            val inYEdge = (y - minY < edgeBand) || (maxY - y < edgeBand)
            for (x in minX..maxX) {
                val idx = row + x
                val c = px[idx]
                if (((c ushr 24) and 0xFF) >= alphaThreshold &&
                    (inYEdge || (x - minX < edgeBand) || (maxX - x < edgeBand))
                ) {
                    rimIndices.add(idx)
                    rHist[(c ushr 16) and 0xFF]++
                    gHist[(c ushr 8) and 0xFF]++
                    bHist[c and 0xFF]++
                }
            }
        }
        if (rimIndices.isEmpty()) return null

        val count = rimIndices.size
        val medR = percentile(rHist, count, 0.50f)
        val medG = percentile(gHist, count, 0.50f)
        val medB = percentile(bHist, count, 0.50f)
        val distHist = IntArray(256)
        for (idx in rimIndices) {
            val c = px[idx]
            val d = colorDistance(
                (c ushr 16) and 0xFF,
                (c ushr 8) and 0xFF,
                c and 0xFF,
                medR,
                medG,
                medB,
            )
            distHist[d]++
        }
        val spread = percentile(distHist, count, 0.90f) - percentile(distHist, count, 0.10f)
        return RimColorInfo(medR, medG, medB, spread)
    }

    private fun hasInteriorColorContrast(
        px: IntArray,
        total: Int,
        rimR: Int,
        rimG: Int,
        rimB: Int,
        alphaThreshold: Int,
    ): Boolean {
        var count = 0
        var contrastCount = 0
        for (i in 0 until total) {
            val c = px[i]
            if (((c ushr 24) and 0xFF) >= alphaThreshold) {
                count++
                val d = colorDistance(
                    (c ushr 16) and 0xFF,
                    (c ushr 8) and 0xFF,
                    c and 0xFF,
                    rimR,
                    rimG,
                    rimB,
                )
                if (d >= 55) contrastCount++
            }
        }
        return count > 0 && contrastCount.toFloat() / count >= 0.005f
    }

    private fun fitBackgroundModel(px: IntArray, size: Int, rimIndices: IntArray): BgModel {
        val emptyPlane = FloatArray(3)
        if (rimIndices.isEmpty()) {
            return BgModel(0, 0, 0, 0, 0, 0, false, emptyPlane, emptyPlane, emptyPlane)
        }

        val rHist = IntArray(256)
        val gHist = IntArray(256)
        val bHist = IntArray(256)
        for (idx in rimIndices) {
            val c = px[idx]
            rHist[(c ushr 16) and 0xFF]++
            gHist[(c ushr 8) and 0xFF]++
            bHist[c and 0xFF]++
        }
        val count = rimIndices.size
        val medR = percentile(rHist, count, 0.50f)
        val medG = percentile(gHist, count, 0.50f)
        val medB = percentile(bHist, count, 0.50f)
        val medBg = (medR shl 16) or (medG shl 8) or medB
        val bgLuma = luma(medBg)

        val distHist = IntArray(256)
        for (idx in rimIndices) {
            val c = px[idx]
            val d = colorDistance(
                (c ushr 16) and 0xFF,
                (c ushr 8) and 0xFF,
                c and 0xFF,
                medR,
                medG,
                medB,
            )
            distHist[d]++
        }
        val rimP10 = percentile(distHist, count, 0.10f)
        val rimP90 = percentile(distHist, count, 0.90f)
        val rimSpread = rimP90 - rimP10

        if (rimSpread < 24 || count < 16) {
            return BgModel(medR, medG, medB, bgLuma, rimSpread, rimP90, false, emptyPlane, emptyPlane, emptyPlane)
        }

        val plane = solveRgbPlanes(px, size, rimIndices) ?: return BgModel(
            medR, medG, medB, bgLuma, rimSpread, rimP90, false, emptyPlane, emptyPlane, emptyPlane,
        )
        val (pR, pG, pB) = plane
        val planeHist = IntArray(256)
        for (idx in rimIndices) {
            val x = idx % size
            val y = idx / size
            val c = px[idx]
            val pr = (pR[0] * x + pR[1] * y + pR[2]).roundToInt().coerceIn(0, 255)
            val pg = (pG[0] * x + pG[1] * y + pG[2]).roundToInt().coerceIn(0, 255)
            val pb = (pB[0] * x + pB[1] * y + pB[2]).roundToInt().coerceIn(0, 255)
            val d = colorDistance((c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF, pr, pg, pb)
            planeHist[d]++
        }
        val planeP90 = percentile(planeHist, count, 0.90f)
        return if (planeP90 <= rimP90 * 0.65f) {
            BgModel(medR, medG, medB, bgLuma, rimSpread, planeP90, true, pR, pG, pB)
        } else {
            BgModel(medR, medG, medB, bgLuma, rimSpread, rimP90, false, emptyPlane, emptyPlane, emptyPlane)
        }
    }

    private fun solveRgbPlanes(px: IntArray, size: Int, indices: IntArray): Triple<FloatArray, FloatArray, FloatArray>? {
        val n = indices.size.toDouble()
        var sumX = 0.0
        var sumY = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (idx in indices) {
            val x = (idx % size).toDouble()
            val y = (idx / size).toDouble()
            val c = px[idx]
            sumX += x
            sumY += y
            sumR += (c ushr 16) and 0xFF
            sumG += (c ushr 8) and 0xFF
            sumB += c and 0xFF
        }
        val meanX = sumX / n
        val meanY = sumY / n
        val meanR = sumR / n
        val meanG = sumG / n
        val meanB = sumB / n

        var sxx = 0.0
        var sxy = 0.0
        var syy = 0.0
        var sxr = 0.0
        var syr = 0.0
        var sxg = 0.0
        var syg = 0.0
        var sxb = 0.0
        var syb = 0.0
        for (idx in indices) {
            val dx = (idx % size) - meanX
            val dy = (idx / size) - meanY
            val c = px[idx]
            val dr = ((c ushr 16) and 0xFF) - meanR
            val dg = ((c ushr 8) and 0xFF) - meanG
            val db = (c and 0xFF) - meanB
            sxx += dx * dx
            sxy += dx * dy
            syy += dy * dy
            sxr += dx * dr
            syr += dy * dr
            sxg += dx * dg
            syg += dy * dg
            sxb += dx * db
            syb += dy * db
        }

        val det = sxx * syy - sxy * sxy
        if (abs(det) < 1e-6) return null

        fun plane(sxv: Double, syv: Double, meanV: Double): FloatArray {
            val a = (sxv * syy - syv * sxy) / det
            val b = (sxx * syv - sxy * sxv) / det
            val c0 = meanV - a * meanX - b * meanY
            return floatArrayOf(a.toFloat(), b.toFloat(), c0.toFloat())
        }
        return Triple(plane(sxr, syr, meanR), plane(sxg, syg, meanG), plane(sxb, syb, meanB))
    }

    private fun finalizeMask(out: IntArray) {
        for (i in out.indices) {
            val a = out[i]
            out[i] = when {
                a <= 12 -> 0
                a in 13..27 -> ((a - 12) * 27) / 15
                else -> a
            }
        }

        val hist = IntArray(256)
        var fgCount = 0
        for (a in out) {
            if (a >= 24) {
                hist[a.coerceIn(0, 255)]++
                fgCount++
            }
        }
        if (fgCount < 8) return

        val fgP95 = percentile(hist, fgCount, 0.95f)
        if (fgP95 in 24..225) {
            val factor = minOf(255f / fgP95, 4.0f)
            for (i in out.indices) {
                out[i] = (out[i] * factor).roundToInt().coerceIn(0, 255)
            }
        }

        val postHist = IntArray(256)
        var postCount = 0
        for (a in out) {
            if (a >= 24) {
                postHist[a.coerceIn(0, 255)]++
                postCount++
            }
        }
        if (postCount < 8) return
        val fgP80 = percentile(postHist, postCount, 0.80f)
        if (fgP80 in 24..185) {
            val gamma = (ln(0.84) / ln(fgP80 / 255.0)).toFloat().coerceIn(0.45f, 1.0f)
            for (i in out.indices) {
                val a = out[i]
                if (a > 0) {
                    out[i] = (255f * (a / 255f).pow(gamma)).roundToInt().coerceIn(0, 255)
                }
            }
        }
    }

    private fun luma(c: Int): Int {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return (54 * r + 183 * g + 19 * b) shr 8
    }

    private fun chroma(c: Int): Int {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return maxOf(r, g, b) - minOf(r, g, b)
    }

    /** Redmean perceptual RGB distance normalized to 0..255. */
    private fun colorDistance(r: Int, g: Int, b: Int, bgR: Int, bgG: Int, bgB: Int): Int {
        val dr = r - bgR
        val dg = g - bgG
        val db = b - bgB
        val rMean = (r + bgR) ushr 1
        val wr = 512 + rMean
        val wb = 767 - rMean
        val distSq = (wr * dr * dr + 1024 * dg * dg + wb * db * db) ushr 8
        return (sqrt(distSq.toFloat()) * (255f / 765f)).roundToInt().coerceIn(0, 255)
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

    /** Balanced contrast curve preserving fine strokes and colourful mid-tones. */
    private fun applyGentleContrastCurve(p: Int): Int {
        val quad = if (p > 128) {
            (255 - ((1.0 - (p - 128) / 128.0) * (255 - p)).toInt()).coerceIn(0, 255)
        } else {
            (((1.0 - (128 - p) / 128.0) * p).toInt()).coerceIn(0, 255)
        }
        return ((p * 0.65f) + (quad * 0.35f)).roundToInt().coerceIn(0, 255)
    }
}
