package com.fitcast.app.data

import java.util.UUID

enum class GarmentCategory(val label: String, val plural: String) {
    TOP("Top", "Tops"),
    BOTTOM("Bottom", "Bottoms"),
    OUTERWEAR("Outerwear", "Outerwear"),
    DRESS("Dress", "Dresses"),
    SHOES("Shoes", "Shoes"),
    ACCESSORY("Accessory", "Accessories")
}

enum class StyleVibe(val label: String) {
    MINIMAL("Minimal"),
    CASUAL("Casual"),
    SMART("Smart Casual"),
    STREETWEAR("Streetwear"),
    CLASSIC("Classic")
}

enum class TemperatureUnit(val symbol: String) {
    CELSIUS("°C"),
    FAHRENHEIT("°F")
}

enum class FaceEmbeddingModel(val label: String, val dimension: Int) {
    ARCFACE_MBF_512("ArcFace MobileFaceNet (512-d)", 512),
    LANDMARK_FALLBACK("Landmark Fallback", 55)
}

enum class FaceStrictness(
    val label: String,
    val description: String,
    val arcFaceThreshold: Float,
    val fallbackThreshold: Float
) {
    STRICT("Strict", "Fewest false matches", 0.56f, 0.86f),
    BALANCED("Balanced", "Recommended for most photos", 0.44f, 0.78f),
    RELAXED("Relaxed", "Catches angled & dim shots", 0.35f, 0.70f)
}

enum class MatchSource(val badgeLabel: String) {
    FACE_ARCFACE_POSE_VERIFIED("ArcFace + Pose"),
    FACE_ARCFACE_ANCHORED("ArcFace"),
    FACE_LOCAL_POSE_VERIFIED("Face + Pose"),
    FACE_LOCAL_MATCH("Face Match"),
    MANUAL_UPLOAD("Manual"),
    DEMO_SEED("Demo")
}

data class WardrobeItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: GarmentCategory,
    val colorName: String,
    val colorHex: String,
    val warmthLevel: Int, // 1 = ultra-light summer, 5 = heavy winter
    val rainSafe: Boolean = false,
    val formality: Int = 2, // 1 = relaxed, 5 = formal
    val styles: List<StyleVibe> = listOf(StyleVibe.CASUAL),
    val description: String = "",
    val imagePath: String, // cropped garment image (from matched user body) or manual photo
    val attributedFullLookPath: String? = null, // framed real photo of user wearing this outfit
    val matchSource: MatchSource = MatchSource.MANUAL_UPLOAD,
    val faceSimilarity: Float = 0f,
    val ownerConfidence: Float = 0f, // confidence that the recognized user face is wearing this piece
    val isUserInPhoto: Boolean = false,
    val isFavorite: Boolean = false,
    val isDemo: Boolean = false,
    val lastWornDate: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class WeatherSnapshot(
    val cityName: String,
    val latitude: Double,
    val longitude: Double,
    val tempC: Double,
    val feelsLikeC: Double,
    val minTempC: Double,
    val maxTempC: Double,
    val humidityPercent: Int,
    val windKph: Double,
    val precipProbability: Int,
    val weatherCode: Int,
    val conditionLabel: String,
    val isDay: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun formatTemp(unit: TemperatureUnit, valueC: Double = tempC): String {
        val v = if (unit == TemperatureUnit.FAHRENHEIT) valueC * 9.0 / 5.0 + 32.0 else valueC
        return "${Math.round(v)}°"
    }

    val isRainy: Boolean
        get() = precipProbability >= 40 || weatherCode in setOf(51, 53, 55, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99)

    val isWindy: Boolean
        get() = windKph >= 24.0
}

data class DailyLook(
    val id: String = UUID.randomUUID().toString(),
    val dateKey: String, // yyyy-MM-dd
    val title: String,
    val summary: String,
    val reasoning: String,
    val matchScore: Int, // 0..100
    val itemIds: List<String>,
    val renderedImagePath: String?,
    val isAiGenerated: Boolean,
    val renderModeLabel: String = "Local Lookbook",
    val weatherSnapshot: WeatherSnapshot,
    val occasion: String = "Everyday",
    val generatedAt: Long = System.currentTimeMillis()
)

data class UserFaceProfile(
    val referencePhotoPaths: List<String>,
    val embeddings: List<List<Float>>,
    val centroidEmbedding: List<Float>,
    val modelKind: FaceEmbeddingModel = FaceEmbeddingModel.ARCFACE_MBF_512,
    val updatedAt: Long = System.currentTimeMillis(),
    val matchedPhotosCount: Int = 0
) {
    val primaryPhotoPath: String get() = referencePhotoPaths.firstOrNull().orEmpty()
    val sampleCount: Int get() = referencePhotoPaths.size
}

data class AppSettings(
    val demoModeEnabled: Boolean = true,
    val cityName: String = "Cairo",
    val latitude: Double = 30.0444,
    val longitude: Double = 31.2357,
    val useGpsLocation: Boolean = true,
    val tempUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val preferredStyle: StyleVibe = StyleVibe.MINIMAL,
    val refreshHour: Int = 7,
    val refreshMinute: Int = 0,
    val faceStrictness: FaceStrictness = FaceStrictness.BALANCED,
    val requirePersonAttribution: Boolean = true,
    val useRealLookPhotos: Boolean = true,
    val maxScanPhotos: Int = 100,
    // Optional self-hosted open-source SD WebUI / ComfyUI bridge on user's own LAN (no API keys!)
    val localSdEnabled: Boolean = false,
    val localSdServerUrl: String = "",
    val localSdDenoisingStrength: Float = 0.42f
) {
    val hasLocalSdServer: Boolean
        get() = localSdEnabled && localSdServerUrl.trim().startsWith("http")
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val faceMatchCount: Int = 0,
    val attributedCount: Int = 0,
    val rejectedOtherPersonCount: Int = 0,
    val outfitCount: Int = 0,
    val activeEngineLabel: String = "",
    val statusMessage: String = ""
)

data class CitySearchResult(
    val name: String,
    val country: String,
    val admin1: String?,
    val latitude: Double,
    val longitude: Double
) {
    val displayName: String
        get() = listOfNotNull(name, admin1, country).distinct().joinToString(", ")
}
