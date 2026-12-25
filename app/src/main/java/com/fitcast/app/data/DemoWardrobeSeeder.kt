package com.fitcast.app.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

/**
 * Generates high-resolution editorial studio garment cards for Demo Mode so the app looks
 * crisp and complete on first launch before the user scans photos or installs local AI models.
 */
object DemoWardrobeSeeder {

    private data class SeedSpec(
        val id: String,
        val name: String,
        val category: GarmentCategory,
        val colorName: String,
        val colorHex: String,
        val warmth: Int,
        val rainSafe: Boolean,
        val formality: Int,
        val styles: List<StyleVibe>,
        val desc: String
    )

    private val specs = listOf(
        SeedSpec(
            "demo_top_tee", "Ivory Heavyweight Tee", GarmentCategory.TOP,
            "Ivory", "#F0ECE3", 1, false, 2,
            listOf(StyleVibe.MINIMAL, StyleVibe.CASUAL, StyleVibe.STREETWEAR),
            "Relaxed 280gsm organic cotton crew tee in warm ivory."
        ),
        SeedSpec(
            "demo_top_knit", "Espresso Merino Knit", GarmentCategory.TOP,
            "Espresso", "#3B2F28", 4, false, 3,
            listOf(StyleVibe.MINIMAL, StyleVibe.SMART, StyleVibe.CLASSIC),
            "Fine-gauge merino wool sweater for cool mornings and layered looks."
        ),
        SeedSpec(
            "demo_top_oxford", "Powder Blue Oxford", GarmentCategory.TOP,
            "Powder Blue", "#9BB2C7", 2, false, 4,
            listOf(StyleVibe.SMART, StyleVibe.CLASSIC, StyleVibe.MINIMAL),
            "Crisp breathable cotton button-down shirt."
        ),
        SeedSpec(
            "demo_top_linen", "Sand Linen Camp Shirt", GarmentCategory.TOP,
            "Sand", "#D9C7AE", 1, false, 2,
            listOf(StyleVibe.CASUAL, StyleVibe.MINIMAL),
            "Airy relaxed-collar linen shirt built for warm sunny days."
        ),
        SeedSpec(
            "demo_outer_trench", "Stone Belted Trench", GarmentCategory.OUTERWEAR,
            "Stone", "#B8A994", 3, true, 4,
            listOf(StyleVibe.CLASSIC, StyleVibe.MINIMAL, StyleVibe.SMART),
            "Water-repellent cotton gabardine trench coat for rain and wind."
        ),
        SeedSpec(
            "demo_outer_bomber", "Olive Cropped Jacket", GarmentCategory.OUTERWEAR,
            "Olive", "#55604A", 3, true, 2,
            listOf(StyleVibe.CASUAL, StyleVibe.STREETWEAR, StyleVibe.MINIMAL),
            "Structured utility overshirt jacket with matte twill finish."
        ),
        SeedSpec(
            "demo_outer_wool", "Charcoal Wool Overcoat", GarmentCategory.OUTERWEAR,
            "Charcoal", "#2E3033", 5, false, 4,
            listOf(StyleVibe.MINIMAL, StyleVibe.CLASSIC, StyleVibe.SMART),
            "Tailored double-faced wool overcoat for cold days."
        ),
        SeedSpec(
            "demo_bottom_chino", "Khaki Pleated Chinos", GarmentCategory.BOTTOM,
            "Khaki", "#A99478", 2, false, 3,
            listOf(StyleVibe.SMART, StyleVibe.MINIMAL, StyleVibe.CASUAL),
            "Wide-taper pleated cotton twill trousers."
        ),
        SeedSpec(
            "demo_bottom_denim", "Washed Slate Denim", GarmentCategory.BOTTOM,
            "Slate", "#4A5664", 3, false, 2,
            listOf(StyleVibe.CASUAL, StyleVibe.STREETWEAR),
            "Straight-leg mid-weight selvedge denim."
        ),
        SeedSpec(
            "demo_bottom_wool", "Black Tailored Trousers", GarmentCategory.BOTTOM,
            "Black", "#1D1D1F", 3, false, 4,
            listOf(StyleVibe.MINIMAL, StyleVibe.SMART, StyleVibe.CLASSIC),
            "Drape wool-blend relaxed tailored trousers."
        ),
        SeedSpec(
            "demo_shoes_sneaker", "Chalk Leather Sneakers", GarmentCategory.SHOES,
            "Chalk", "#E8E3DA", 2, true, 2,
            listOf(StyleVibe.MINIMAL, StyleVibe.CASUAL, StyleVibe.STREETWEAR),
            "Low-profile full-grain leather court sneakers."
        ),
        SeedSpec(
            "demo_shoes_loafer", "Saddle Leather Loafers", GarmentCategory.SHOES,
            "Cognac", "#6E4229", 2, true, 4,
            listOf(StyleVibe.CLASSIC, StyleVibe.SMART, StyleVibe.MINIMAL),
            "Hand-stitched penny loafers with commando sole."
        ),
        SeedSpec(
            "demo_shoes_boot", "Obsidian Chelsea Boots", GarmentCategory.SHOES,
            "Obsidian", "#22201E", 4, true, 3,
            listOf(StyleVibe.MINIMAL, StyleVibe.SMART, StyleVibe.CASUAL),
            "Weather-treated leather Chelsea boots with lug sole."
        ),
        SeedSpec(
            "demo_acc_tote", "Canvas & Leather Tote", GarmentCategory.ACCESSORY,
            "Oatmeal", "#CBBFA9", 2, false, 2,
            listOf(StyleVibe.MINIMAL, StyleVibe.CASUAL),
            "Structured everyday tote with espresso bridle straps."
        ),
        SeedSpec(
            "demo_acc_sunglasses", "Tortoise Sunglasses", GarmentCategory.ACCESSORY,
            "Tortoise", "#5D3A24", 1, false, 3,
            listOf(StyleVibe.CASUAL, StyleVibe.CLASSIC, StyleVibe.MINIMAL),
            "UV400 acetate frames for bright days."
        )
    )

    fun seedDemoWardrobe(mediaDir: File): List<WardrobeItem> {
        val demoDir = File(mediaDir, "demo").apply { mkdirs() }
        return specs.map { spec ->
            val outFile = File(demoDir, "${spec.id}.png")
            if (!outFile.exists()) {
                val bmp = renderGarmentCard(spec)
                FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
                bmp.recycle()
            }
            WardrobeItem(
                id = spec.id,
                name = spec.name,
                category = spec.category,
                colorName = spec.colorName,
                colorHex = spec.colorHex,
                warmthLevel = spec.warmth,
                rainSafe = spec.rainSafe,
                formality = spec.formality,
                styles = spec.styles,
                description = spec.desc,
                imagePath = outFile.absolutePath,
                matchSource = MatchSource.DEMO_SEED,
                isDemo = true
            )
        }
    }

    private fun renderGarmentCard(spec: SeedSpec): Bitmap {
        val w = 600
        val h = 760
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val garmentColor = Color.parseColor(spec.colorHex)
        val isLight = (0.299 * Color.red(garmentColor) +
            0.587 * Color.green(garmentColor) +
            0.114 * Color.blue(garmentColor)) > 175

        // Soft studio backdrop gradient
        val bgTop = if (isLight) Color.parseColor("#E8E2D8") else Color.parseColor("#F1EDE6")
        val bgBottom = if (isLight) Color.parseColor("#D5CEC2") else Color.parseColor("#DFD9CE")
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Subtle studio arch halo
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(80f, 90f, w - 80f, h - 170f), 220f, 220f, haloPaint)

        // Soft shadow underneath silhouette
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(28, 24, 23, 21)
        }
        canvas.drawOval(RectF(175f, 520f, w - 175f, 560f), shadowPaint)

        // Garment silhouette
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = garmentColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) Color.argb(95, 60, 52, 44) else Color.argb(55, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        val path = Path()
        when (spec.category) {
            GarmentCategory.TOP -> {
                path.moveTo(235f, 185f)
                path.quadTo(300f, 225f, 365f, 185f)
                path.lineTo(465f, 230f)
                path.lineTo(505f, 340f)
                path.lineTo(435f, 365f)
                path.lineTo(410f, 295f)
                path.lineTo(410f, 505f)
                path.lineTo(190f, 505f)
                path.lineTo(190f, 295f)
                path.lineTo(165f, 365f)
                path.lineTo(95f, 340f)
                path.lineTo(135f, 230f)
                path.close()
            }
            GarmentCategory.OUTERWEAR -> {
                path.moveTo(240f, 155f)
                path.lineTo(360f, 155f)
                path.lineTo(465f, 210f)
                path.lineTo(495f, 445f)
                path.lineTo(430f, 452f)
                path.lineTo(412f, 290f)
                path.lineTo(422f, 530f)
                path.lineTo(178f, 530f)
                path.lineTo(188f, 290f)
                path.lineTo(170f, 452f)
                path.lineTo(105f, 445f)
                path.lineTo(135f, 210f)
                path.close()
            }
            GarmentCategory.BOTTOM -> {
                path.moveTo(205f, 185f)
                path.lineTo(395f, 185f)
                path.lineTo(422f, 520f)
                path.lineTo(332f, 520f)
                path.lineTo(300f, 320f)
                path.lineTo(268f, 520f)
                path.lineTo(178f, 520f)
                path.close()
            }
            GarmentCategory.SHOES -> {
                path.moveTo(155f, 330f)
                path.lineTo(240f, 330f)
                path.quadTo(285f, 390f, 390f, 405f)
                path.quadTo(460f, 415f, 455f, 468f)
                path.lineTo(145f, 468f)
                path.close()
            }
            GarmentCategory.DRESS -> {
                path.moveTo(250f, 165f)
                path.quadTo(300f, 198f, 350f, 165f)
                path.lineTo(375f, 285f)
                path.lineTo(455f, 535f)
                path.lineTo(145f, 535f)
                path.lineTo(225f, 285f)
                path.close()
            }
            GarmentCategory.ACCESSORY -> {
                path.addRoundRect(RectF(180f, 275f, 420f, 505f), 28f, 28f, Path.Direction.CW)
                val strapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = garmentColor
                    style = Paint.Style.STROKE
                    strokeWidth = 18f
                }
                canvas.drawArc(RectF(230f, 180f, 370f, 355f), 180f, 180f, false, strapPaint)
            }
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)

        // Category pill top-left
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(36f, 36f, 200f, 84f), 24f, 24f, pillPaint)
        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181715")
            textSize = 23f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(spec.category.label.uppercase(), 60f, 68f, pillText)

        // Warmth indicator dot cluster bottom-left
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C554E")
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(spec.colorName, 40f, h - 102f, metaPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181715")
            textSize = 31f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        canvas.drawText(spec.name, 40f, h - 58f, titlePaint)

        return bmp
    }
}
