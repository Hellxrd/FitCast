package com.fitcast.app

import com.fitcast.app.data.FaceEmbeddingModel
import com.fitcast.app.data.GarmentCategory
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.data.UserFaceProfile
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.data.WeatherSnapshot
import com.fitcast.app.engine.OutfitEngine
import com.fitcast.app.scanner.FaceMatcher
import com.fitcast.app.scanner.PersonOutfitAttributor
import com.fitcast.app.scanner.Point2D
import com.fitcast.app.scanner.SimpleBox
import com.fitcast.app.weather.WeatherService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitCastUnitTest {

    private val sampleWardrobe = listOf(
        WardrobeItem("t1", "Ivory Tee", GarmentCategory.TOP, "Ivory", "#F0ECE3", warmthLevel = 1, styles = listOf(StyleVibe.MINIMAL), imagePath = "t1"),
        WardrobeItem("t2", "Heavy Knit", GarmentCategory.TOP, "Espresso", "#3B2F28", warmthLevel = 5, styles = listOf(StyleVibe.MINIMAL), imagePath = "t2"),
        WardrobeItem("b1", "Tailored Trousers", GarmentCategory.BOTTOM, "Black", "#1D1D1F", warmthLevel = 3, styles = listOf(StyleVibe.MINIMAL), imagePath = "b1"),
        WardrobeItem("o1", "Rain Trench", GarmentCategory.OUTERWEAR, "Stone", "#B8A994", warmthLevel = 3, rainSafe = true, styles = listOf(StyleVibe.MINIMAL), imagePath = "o1"),
        WardrobeItem("o2", "Wool Overcoat", GarmentCategory.OUTERWEAR, "Charcoal", "#2E3033", warmthLevel = 5, rainSafe = false, styles = listOf(StyleVibe.CLASSIC), imagePath = "o2"),
        WardrobeItem("s1", "Leather Sneakers", GarmentCategory.SHOES, "Chalk", "#E8E3DA", warmthLevel = 2, rainSafe = true, imagePath = "s1"),
        WardrobeItem("s2", "Suede Boots", GarmentCategory.SHOES, "Tan", "#9C7854", warmthLevel = 4, rainSafe = false, imagePath = "s2")
    )

    @Test
    fun coldRainyWeatherPrefersRainSafeAndWarmLayers() {
        val weather = WeatherSnapshot(
            cityName = "London", latitude = 51.5, longitude = -0.1,
            tempC = 9.0, feelsLikeC = 7.0, minTempC = 6.0, maxTempC = 11.0,
            humidityPercent = 88, windKph = 26.0, precipProbability = 85,
            weatherCode = 63, conditionLabel = "Rain", isDay = true
        )
        assertTrue(weather.isRainy)
        assertTrue(weather.isWindy)
        assertTrue(OutfitEngine.needsOuterwear(weather))
        assertEquals(5, OutfitEngine.targetWarmthForWeather(weather))

        val rec = OutfitEngine.recommend(sampleWardrobe, weather, StyleVibe.MINIMAL, seed = 42L)
        assertTrue(rec.items.any { it.id == "o1" })
        assertTrue(rec.items.any { it.id == "s1" })
        assertTrue(rec.matchScore in 72..98)
    }

    @Test
    fun hotClearWeatherSkipsOuterwearAndPicksLightTop() {
        val weather = WeatherSnapshot(
            cityName = "Cairo", latitude = 30.04, longitude = 31.23,
            tempC = 33.0, feelsLikeC = 34.0, minTempC = 23.0, maxTempC = 35.0,
            humidityPercent = 28, windKph = 10.0, precipProbability = 0,
            weatherCode = 0, conditionLabel = "Clear Sky", isDay = true
        )
        assertFalse(OutfitEngine.needsOuterwear(weather))
        assertEquals(1, OutfitEngine.targetWarmthForWeather(weather))

        val rec = OutfitEngine.recommend(sampleWardrobe, weather, StyleVibe.MINIMAL, seed = 7L)
        assertFalse(rec.items.any { it.category == GarmentCategory.OUTERWEAR })
        assertTrue(rec.items.any { it.id == "t1" })
    }

    @Test
    fun similarityTransformRecoversScaleAndTranslation() {
        val src = listOf(
            Point2D(10f, 20f), Point2D(30f, 20f), Point2D(20f, 30f),
            Point2D(12f, 40f), Point2D(28f, 40f)
        )
        val dst = src.map { Point2D(it.x * 2f + 100f, it.y * 2f + 50f) }
        val t = FaceMatcher.fitSimilarityTransform(src, dst)
        assertNotNull(t)
        val mapped = t!!.apply(src[2])
        assertEquals(dst[2].x, mapped.x, 0.01f)
        assertEquals(dst[2].y, mapped.y, 0.01f)
    }

    @Test
    fun poseOwnershipRejectsOtherPersonWearingForegroundOutfit() {
        val userFaceInBg = SimpleBox(left = 50, top = 120, right = 130, bottom = 200)
        val foregroundStranger = SimpleBox(left = 360, top = 100, right = 520, bottom = 260)

        val result = PersonOutfitAttributor.evaluatePoseOwnership(
            headX = foregroundStranger.centerX,
            headY = foregroundStranger.centerY,
            targetFace = userFaceInBg,
            otherFaces = listOf(foregroundStranger)
        )
        assertEquals(PersonOutfitAttributor.OwnershipCheck.OTHER_PERSON, result)

        val selfResult = PersonOutfitAttributor.evaluatePoseOwnership(
            headX = userFaceInBg.centerX + 4f,
            headY = userFaceInBg.centerY - 3f,
            targetFace = userFaceInBg,
            otherFaces = listOf(foregroundStranger)
        )
        assertEquals(PersonOutfitAttributor.OwnershipCheck.USER_OWNS_POSE, selfResult)
    }

    @Test
    fun cropClampPreventsAdjacentPersonBleed() {
        val userFace = SimpleBox(100, 100, 200, 200) // centerX = 150
        val neighborFace = SimpleBox(300, 105, 400, 205) // centerX = 350 -> midpoint = 250
        val rawTorso = SimpleBox(20, 220, 340, 520)
        val clamped = PersonOutfitAttributor.clampBoxAwayFromOtherFaces(
            rawTorso, userFace, listOf(neighborFace), imgW = 800, imgH = 1000
        )
        assertEquals(250, clamped.right)
        assertEquals(20, clamped.left)
    }

    @Test
    fun multiReferenceCentroidScoringWorks() {
        val ref1 = FaceMatcher.l2Normalize(listOf(1f, 0.1f, 0f))
        val ref2 = FaceMatcher.l2Normalize(listOf(0.9f, -0.1f, 0f))
        val centroid = FaceMatcher.computeCentroid(listOf(ref1, ref2))
        val profile = UserFaceProfile(
            referencePhotoPaths = listOf("a", "b"),
            embeddings = listOf(ref1, ref2),
            centroidEmbedding = centroid,
            modelKind = FaceEmbeddingModel.ARCFACE_MBF_512
        )
        val same = FaceMatcher.l2Normalize(listOf(1f, 0f, 0f))
        val diff = FaceMatcher.l2Normalize(listOf(0f, 1f, 0f))
        assertTrue(FaceMatcher.scoreAgainstProfile(same, profile) > 0.95f)
        assertTrue(FaceMatcher.scoreAgainstProfile(diff, profile) < 0.15f)
    }

    @Test
    fun weatherCodesMapCleanly() {
        assertEquals("Clear Sky", WeatherService.mapWmoCode(0))
        assertEquals("Rain", WeatherService.mapWmoCode(63))
        assertEquals("Thunderstorm", WeatherService.mapWmoCode(95))
    }
}
