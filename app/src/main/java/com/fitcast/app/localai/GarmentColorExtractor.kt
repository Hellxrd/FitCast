package com.fitcast.app.localai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.sqrt

data class DominantGarmentColor(val name: String, val hex: String)

/**
 * Extracts the dominant garment color from the inner region of an attributed body crop,
 * filtering out background margins and typical human skin-tone HSV ranges.
 */
object GarmentColorExtractor {

    private data class NamedColor(val name: String, val hex: String, val r: Int, val g: Int, val b: Int)

    private val palette = listOf(
        NamedColor("Black", "#1D1D1F", 29, 29, 31),
        NamedColor("Charcoal", "#3C3F44", 60, 63, 68),
        NamedColor("Slate Grey", "#6F747C", 111, 116, 124),
        NamedColor("Heather Grey", "#A7ABB0", 167, 171, 176),
        NamedColor("Ivory", "#F0ECE3", 240, 236, 227),
        NamedColor("White", "#F7F7F5", 247, 247, 245),
        NamedColor("Sand", "#D5C3A8", 213, 195, 168),
        NamedColor("Beige", "#C4B196", 196, 177, 150),
        NamedColor("Camel", "#A88159", 168, 129, 89),
        NamedColor("Espresso", "#3D2E25", 61, 46, 37),
        NamedColor("Brown", "#6A4732", 106, 71, 50),
        NamedColor("Terracotta", "#B85D3E", 184, 93, 62),
        NamedColor("Burgundy", "#632831", 99, 40, 49),
        NamedColor("Red", "#B22B2B", 178, 43, 43),
        NamedColor("Blush", "#E0B4B0", 224, 180, 176),
        NamedColor("Mustard", "#C39A38", 195, 154, 56),
        NamedColor("Olive", "#55604A", 85, 96, 74),
        NamedColor("Sage", "#8C9A84", 140, 154, 132),
        NamedColor("Forest", "#284636", 40, 70, 54),
        NamedColor("Navy", "#1E2A44", 30, 42, 68),
        NamedColor("Denim Blue", "#4A6687", 74, 102, 135),
        NamedColor("Powder Blue", "#97B2C8", 151, 178, 200),
        NamedColor("Teal", "#2F666B", 47, 102, 107),
        NamedColor("Plum", "#4F3147", 79, 49, 71)
    )

    fun extract(crop: Bitmap): DominantGarmentColor {
        val sample = Bitmap.createScaledBitmap(crop, 48, 48, true)
        val hsv = FloatArray(3)
        val counts = IntArray(palette.size)
        var fallbackCounts = IntArray(palette.size)

        // Focus on the center 60% horizontally and 64% vertically where the garment dominates
        for (y in 9 until 39) {
            for (x in 10 until 38) {
                val px = sample.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val idx = nearestPaletteIndex(r, g, b)
                fallbackCounts[idx]++

                Color.colorToHSV(px, hsv)
                val isSkinLike = hsv[0] in 6f..42f && hsv[1] in 0.16f..0.62f && hsv[2] in 0.28f..0.95f
                if (!isSkinLike) {
                    counts[idx]++
                }
            }
        }
        if (sample !== crop) sample.recycle()

        val bestIdx = counts.indices.maxByOrNull { counts[it] }
            ?.takeIf { counts[it] > 18 }
            ?: fallbackCounts.indices.maxByOrNull { fallbackCounts[it] }
            ?: 0
        val hit = palette[bestIdx]
        return DominantGarmentColor(hit.name, hit.hex)
    }

    fun nearestPaletteName(r: Int, g: Int, b: Int): DominantGarmentColor {
        val hit = palette[nearestPaletteIndex(r, g, b)]
        return DominantGarmentColor(hit.name, hit.hex)
    }

    private fun nearestPaletteIndex(r: Int, g: Int, b: Int): Int {
        var best = 0
        var bestDist = Double.MAX_VALUE
        for (i in palette.indices) {
            val c = palette[i]
            val dr = (r - c.r).toDouble()
            val dg = (g - c.g).toDouble()
            val db = (b - c.b).toDouble()
            val d = sqrt(0.30 * dr * dr + 0.59 * dg * dg + 0.11 * db * db)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }
}
