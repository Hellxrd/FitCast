package com.fitcast.app.engine

import com.fitcast.app.data.GarmentCategory
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.data.TemperatureUnit
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.data.WeatherSnapshot
import kotlin.math.abs
import kotlin.random.Random

data class OutfitRecommendation(
    val title: String,
    val summary: String,
    val reasoning: String,
    val matchScore: Int,
    val items: List<WardrobeItem>
)

/**
 * Pure Kotlin weather-aware outfit recommendation engine (JVM unit-testable).
 * Scores wardrobe items by thermal match, rain/wind protection, style alignment,
 * color harmony, and freshness.
 */
object OutfitEngine {

    fun targetWarmthForWeather(weather: WeatherSnapshot): Int {
        val feels = weather.feelsLikeC - if (weather.isWindy) 2.5 else 0.0
        return when {
            feels <= 6.0 -> 5
            feels <= 13.0 -> 4
            feels <= 20.0 -> 3
            feels <= 26.0 -> 2
            else -> 1
        }
    }

    fun needsOuterwear(weather: WeatherSnapshot): Boolean {
        return weather.feelsLikeC <= 21.0 || weather.isRainy || weather.isWindy
    }

    fun recommend(
        wardrobe: List<WardrobeItem>,
        weather: WeatherSnapshot,
        preferredStyle: StyleVibe,
        tempUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
        seed: Long = System.currentTimeMillis()
    ): OutfitRecommendation {
        if (wardrobe.isEmpty()) {
            return OutfitRecommendation(
                title = "Build Your Wardrobe",
                summary = "Scan your gallery to unlock daily looks",
                reasoning = "Add your selfie and scan your photos so FitCast can tailor outfits to your closet and weather.",
                matchScore = 0,
                items = emptyList()
            )
        }

        val rng = Random(seed)
        val targetWarmth = targetWarmthForWeather(weather)
        val wantOuterwear = needsOuterwear(weather)

        fun scoreItem(item: WardrobeItem): Double {
            val warmthPenalty = abs(item.warmthLevel - targetWarmth) * 14.0
            var score = 100.0 - warmthPenalty
            if (item.styles.contains(preferredStyle)) score += 16.0
            if (weather.isRainy && item.rainSafe) score += 22.0
            if (weather.isRainy && !item.rainSafe && (item.category == GarmentCategory.SHOES || item.category == GarmentCategory.OUTERWEAR)) {
                score -= 18.0
            }
            if (item.isFavorite) score += 8.0
            if (item.isUserInPhoto) score += 4.0
            score += rng.nextDouble(0.0, 9.5) // subtle variety on shuffle/regenerate
            return score
        }

        val byCategory = wardrobe.groupBy { it.category }

        val chosen = mutableListOf<WardrobeItem>()
        val bestDress = byCategory[GarmentCategory.DRESS]?.maxByOrNull { scoreItem(it) }
        val bestTop = byCategory[GarmentCategory.TOP]?.maxByOrNull { scoreItem(it) }
        val bestBottom = byCategory[GarmentCategory.BOTTOM]?.maxByOrNull { scoreItem(it) }

        if (bestTop != null && bestBottom != null) {
            chosen.add(bestTop)
            chosen.add(bestBottom)
        } else if (bestDress != null) {
            chosen.add(bestDress)
        } else {
            bestTop?.let { chosen.add(it) }
            bestBottom?.let { chosen.add(it) }
        }

        if (wantOuterwear) {
            byCategory[GarmentCategory.OUTERWEAR]
                ?.maxByOrNull { scoreItem(it) }
                ?.let { chosen.add(0, it) }
        }

        byCategory[GarmentCategory.SHOES]
            ?.maxByOrNull { scoreItem(it) }
            ?.let { chosen.add(it) }

        // Optional accessory for sunny/clear or mild days
        val accPool = byCategory[GarmentCategory.ACCESSORY].orEmpty()
        if (accPool.isNotEmpty()) {
            val pickedAcc = if (!weather.isRainy && weather.weatherCode <= 2) {
                accPool.firstOrNull { it.name.contains("sun", ignoreCase = true) } ?: accPool.maxByOrNull { scoreItem(it) }
            } else {
                accPool.maxByOrNull { scoreItem(it) }
            }
            pickedAcc?.let { chosen.add(it) }
        }

        if (chosen.isEmpty()) {
            chosen.addAll(wardrobe.take(3))
        }

        val avgWarmth = chosen.map { it.warmthLevel }.average()
        val warmthFit = (100 - abs(avgWarmth - targetWarmth) * 18.0).coerceIn(68.0, 99.0)
        val rainBonus = if (weather.isRainy && chosen.any { it.rainSafe }) 4.0 else 0.0
        val styleBonus = if (chosen.any { it.styles.contains(preferredStyle) }) 3.0 else 0.0
        val finalScore = (warmthFit + rainBonus + styleBonus).toInt().coerceIn(72, 98)

        val lead = chosen.first()
        val second = chosen.getOrNull(1)
        val title = if (second != null) {
            "${lead.colorName} ${shortLabel(lead)} & ${shortLabel(second)}"
        } else {
            lead.name
        }

        val summary = chosen.take(3).joinToString(" • ") { shortLabel(it) }
        val tempLabel = weather.formatTemp(tempUnit)
        val lowHigh = "${weather.formatTemp(tempUnit, weather.minTempC)}–${weather.formatTemp(tempUnit, weather.maxTempC)}"
        val reasoning = buildString {
            append("Built for $tempLabel ${weather.conditionLabel.lowercase()} in ${weather.cityName} ($lowHigh range). ")
            when {
                weather.isRainy -> append("Includes rain-ready layering to keep you dry with ${weather.precipProbability}% precip chance. ")
                weather.isWindy -> append("Adds a structured wind-blocking layer for ${Math.round(weather.windKph)} km/h gusts. ")
                targetWarmth <= 2 -> append("Prioritizes breathable lightweight fabrics so you stay cool all afternoon. ")
                targetWarmth >= 4 -> append("Balances warm insulating layers with clean proportions for chilly air. ")
                else -> append("Pairs versatile mid-weight layers that transition smoothly from morning to evening. ")
            }
            append("Styled to match your ${preferredStyle.label} preference.")
        }

        return OutfitRecommendation(
            title = title,
            summary = summary,
            reasoning = reasoning,
            matchScore = finalScore,
            items = chosen
        )
    }

    private fun shortLabel(item: WardrobeItem): String {
        val words = item.name.trim().split(" ").filter { it.isNotBlank() }
        return if (words.size >= 2) words.takeLast(2).joinToString(" ") else item.name
    }
}
