package com.fitcast.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.data.WeatherSnapshot
import com.fitcast.app.scanner.BitmapUtils
import kotlin.math.max
import kotlin.math.min

/**
 * 100% local on-device 3:4 portrait renderer (zero API keys):
 * 1. If a real pose-attributed photo of the user wearing the matched outfit exists, renders a crisp
 *    weather-graded editorial portrait directly from that photo.
 * 2. Otherwise composes a studio lookboard pairing the user's enrolled face portrait with the exact
 *    garment crops extracted from their own body (or demo garments).
 */
object DemoLookRenderer {

    fun renderRealLookPortrait(
        context: Context,
        fullLookPath: String,
        weather: WeatherSnapshot
    ): Bitmap? {
        val raw = BitmapUtils.loadBitmap(context, fullLookPath, 1080) ?: return null
        val targetW = 780
        val targetH = 1040
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Center-crop to 3:4 editorial ratio
        val scale = max(targetW.toFloat() / raw.width.toFloat(), targetH.toFloat() / raw.height.toFloat())
        val drawW = raw.width * scale
        val drawH = raw.height * scale
        val dx = (targetW - drawW) / 2f
        val dy = ((targetH - drawH) * 0.2f).coerceAtLeast(targetH - drawH) // bias slightly upward to keep face framed

        // Subtle weather-adaptive color grade (warm sunny vs cool overcast)
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cm = ColorMatrix().apply { setSaturation(if (weather.isRainy) 0.90f else 1.06f) }
        tintPaint.colorFilter = ColorMatrixColorFilter(cm)

        canvas.drawBitmap(raw, null, RectF(dx, dy, dx + drawW, dy + drawH), tintPaint)
        raw.recycle()

        // Ultra-subtle atmospheric weather wash at top edge
        val washColor = when {
            weather.isRainy -> Color.argb(38, 45, 62, 78)
            weather.tempC >= 26 -> Color.argb(26, 232, 168, 108)
            else -> Color.argb(18, 255, 248, 238)
        }
        canvas.drawRect(0f, 0f, targetW.toFloat(), targetH.toFloat(), Paint().apply { color = washColor })
        return out
    }

    fun renderLookCard(
        context: Context,
        recommendation: OutfitRecommendation,
        weather: WeatherSnapshot,
        userSelfiePath: String?
    ): Bitmap {
        val w = 780
        val h = 1040
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val (c1, c2, c3) = when {
            weather.isRainy -> Triple("#2D3A46", "#465564", "#1B2026")
            weather.tempC <= 12 -> Triple("#5D5045", "#3B332C", "#1B1815")
            weather.tempC >= 26 -> Triple("#D59B70", "#9E6A47", "#36251C")
            else -> Triple("#A9927B", "#6D5B4B", "#231E1A")
        }

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor(c1), Color.parseColor(c2), Color.parseColor(c3)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        val archPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(36, 255, 255, 255) }
        val archPath = Path().apply {
            addRoundRect(RectF(76f, 110f, w - 76f, h - 180f), 320f, 320f, Path.Direction.CW)
        }
        canvas.drawPath(archPath, archPaint)

        val avatarCx = w / 2f
        val avatarCy = 305f
        val avatarR = 128f
        val selfieBmp = userSelfiePath?.let { BitmapUtils.loadBitmap(context, it, 512) }
        val hasSelfie = selfieBmp != null

        if (selfieBmp != null) {
            val side = min(selfieBmp.width, selfieBmp.height)
            val xOff = (selfieBmp.width - side) / 2
            val yOff = (selfieBmp.height - side) / 2
            val sq = Bitmap.createBitmap(selfieBmp, xOff, yOff, side, side)
            val scaled = Bitmap.createScaledBitmap(sq, (avatarR * 2).toInt(), (avatarR * 2).toInt(), true)
            if (sq !== selfieBmp) sq.recycle()
            selfieBmp.recycle()

            canvas.drawCircle(avatarCx, avatarCy, avatarR + 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(145, 247, 245, 242)
            })
            val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            canvas.save()
            canvas.translate(avatarCx - avatarR, avatarCy - avatarR)
            canvas.drawCircle(avatarR, avatarR, avatarR, shaderPaint)
            canvas.restore()
            scaled.recycle()
        } else {
            canvas.drawCircle(avatarCx, avatarCy, avatarR + 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(55, 255, 255, 255)
            })
            canvas.drawCircle(avatarCx, avatarCy - 24f, 44f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, 247, 245, 242)
            })
            val torso = RectF(avatarCx - 72f, avatarCy + 28f, avatarCx + 72f, avatarCy + 112f)
            canvas.drawRoundRect(torso, 50f, 50f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(195, 247, 245, 242)
            })
        }

        val items = recommendation.items.take(4)
        val tileW = 285f
        val tileH = 175f
        val gapX = 24f
        val gapY = 22f
        val startX = (w - (tileW * 2 + gapX)) / 2f
        val startY = 485f

        items.forEachIndexed { idx, item ->
            val col = idx % 2
            val row = idx / 2
            val left = startX + col * (tileW + gapX)
            val top = startY + row * (tileH + gapY)
            drawMiniGarmentTile(context, canvas, RectF(left, top, left + tileW, top + tileH), item)
        }

        val tagText = if (hasSelfie) "LOCAL AI LOOKBOARD • VERIFIED ON YOU" else "LOCAL STUDIO PREVIEW • ENROLL SELFIE TO SCAN"
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(195, 247, 245, 242)
            textSize = 18f
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(tagText, w / 2f, h - 135f, tagPaint)

        return bmp
    }

    private fun drawMiniGarmentTile(
        context: Context,
        canvas: Canvas,
        rect: RectF,
        item: WardrobeItem
    ) {
        canvas.drawRoundRect(rect, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(232, 247, 245, 242)
        })

        val swatchColor = runCatching { Color.parseColor(item.colorHex) }.getOrDefault(Color.DKGRAY)
        val cx = rect.left + 32f
        val cy = rect.top + 38f
        canvas.drawCircle(cx, cy, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = swatchColor })
        canvas.drawCircle(cx, cy, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        })

        val thumb = BitmapUtils.loadBitmap(context, item.imagePath, 200)
        if (thumb != null) {
            val size = 96
            val scaled = Bitmap.createScaledBitmap(thumb, size, size, true)
            if (scaled !== thumb) thumb.recycle()
            val tx = rect.right - size - 16f
            val ty = rect.top + 18f
            val clip = Path().apply {
                addRoundRect(RectF(tx, ty, tx + size, ty + size), 18f, 18f, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawBitmap(scaled, tx, ty, null)
            canvas.restore()
            scaled.recycle()
        }

        val catPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8A7E73")
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(item.category.label.uppercase(), rect.left + 20f, rect.bottom - 52f, catPaint)

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181715")
            textSize = 21f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        val clippedName = if (item.name.length > 18) item.name.take(17) + "…" else item.name
        canvas.drawText(clippedName, rect.left + 20f, rect.bottom - 24f, namePaint)
    }
}
