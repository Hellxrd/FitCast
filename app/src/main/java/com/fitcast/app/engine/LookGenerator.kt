package com.fitcast.app.engine

import android.content.Context
import com.fitcast.app.data.DailyLook
import com.fitcast.app.data.FitCastRepository
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.localai.LocalServerClient
import com.fitcast.app.scanner.BitmapUtils
import com.fitcast.app.weather.WeatherService
import com.fitcast.app.widget.FitCastWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

data class LookGenerationResult(
    val look: DailyLook,
    val warning: String? = null
)

/**
 * 100% local daily look pipeline (zero Google API keys):
 * 1. Fetches live weather from Open-Meteo.
 * 2. Picks the best weather-matched outfit via OutfitEngine.
 * 3. Renders the 3:4 portrait via:
 *    - Optional self-hosted open-source Stable Diffusion WebUI / Forge on LAN (img2img on user photo), OR
 *    - Real pose-attributed full-body photo of YOU wearing that outfit (weather-graded), OR
 *    - On-device Studio Lookboard pairing your enrolled face portrait + cropped garments from your body.
 */
class LookGenerator(
    private val context: Context,
    private val repository: FitCastRepository,
    private val weatherService: WeatherService,
    private val localServerClient: LocalServerClient
) {

    suspend fun generateTodayLook(
        tryLocalSd: Boolean = true,
        seed: Long = System.currentTimeMillis()
    ): LookGenerationResult = withContext(Dispatchers.IO) {
        val settings = repository.getSettingsSnapshot()

        var lat = settings.latitude
        var lon = settings.longitude
        var city = settings.cityName
        if (settings.useGpsLocation) {
            val coords = weatherService.resolveDeviceLocation()
            if (coords != null) {
                lat = coords.first
                lon = coords.second
                city = weatherService.reverseCityName(lat, lon) ?: city
            }
        }
        val weather = weatherService.fetchWeather(lat, lon, city)
            .getOrElse { repository.getCurrentWeatherSync() }
        repository.saveWeather(weather)

        val wardrobe = repository.getCurrentWardrobeSync()
        val rec = OutfitEngine.recommend(
            wardrobe = wardrobe,
            weather = weather,
            preferredStyle = settings.preferredStyle,
            tempUnit = settings.tempUnit,
            seed = seed
        )

        renderAndSaveLook(rec, weather, tryLocalSd)
    }

    suspend fun regenerateWithCustomItems(items: List<WardrobeItem>): LookGenerationResult =
        withContext(Dispatchers.IO) {
            val settings = repository.getSettingsSnapshot()
            val weather = repository.getCurrentWeatherSync()
            val rec = OutfitRecommendation(
                title = items.take(2).joinToString(" & ") { it.name.split(" ").takeLast(2).joinToString(" ") },
                summary = items.take(3).joinToString(" • ") { it.name },
                reasoning = "Custom outfit styled around ${weather.formatTemp(settings.tempUnit)} ${weather.conditionLabel.lowercase()} in ${weather.cityName}.",
                matchScore = 92,
                items = items
            )
            renderAndSaveLook(rec, weather, tryLocalSd = true)
        }

    private suspend fun renderAndSaveLook(
        rec: OutfitRecommendation,
        weather: com.fitcast.app.data.WeatherSnapshot,
        tryLocalSd: Boolean
    ): LookGenerationResult {
        val settings = repository.getSettingsSnapshot()
        val looksDir = File(repository.mediaDir, "looks").apply { mkdirs() }
        val outFile = File(looksDir, "today_${System.currentTimeMillis()}.png")
        val selfiePath = repository.faceProfile.value?.primaryPhotoPath
        val realLookPhoto = if (settings.useRealLookPhotos) {
            rec.items.firstOrNull { !it.attributedFullLookPath.isNullOrBlank() && File(it.attributedFullLookPath).exists() }
                ?.attributedFullLookPath
        } else null

        var isAi = false
        var modeLabel = "Local Lookboard"
        var warning: String? = null

        // Priority 1: Optional self-hosted open-source Stable Diffusion WebUI / Forge on LAN
        if (tryLocalSd && settings.hasLocalSdServer && rec.items.isNotEmpty()) {
            val initSource = realLookPhoto ?: selfiePath
            val initB64 = initSource?.let { BitmapUtils.fileToBase64(context, it, 768) }
            if (initB64 != null) {
                val sdRes = localServerClient.generateStyledPortrait(
                    baseUrl = settings.localSdServerUrl,
                    initImageBase64 = initB64,
                    items = rec.items,
                    weather = weather,
                    preferredStyle = settings.preferredStyle,
                    denoisingStrength = settings.localSdDenoisingStrength
                )
                if (sdRes.isSuccess) {
                    val bmp = sdRes.getOrThrow()
                    BitmapUtils.saveBitmapPng(bmp, outFile)
                    bmp.recycle()
                    isAi = true
                    modeLabel = "Local SD AI"
                } else {
                    warning = "Local SD server unreachable (${sdRes.exceptionOrNull()?.message}). Using on-device portrait."
                }
            }
        }

        // Priority 2: Real pose-attributed photo of YOU wearing that matched outfit
        if (!isAi && realLookPhoto != null) {
            val realBmp = DemoLookRenderer.renderRealLookPortrait(context, realLookPhoto, weather)
            if (realBmp != null) {
                BitmapUtils.saveBitmapPng(realBmp, outFile)
                realBmp.recycle()
                modeLabel = "Verified Look on You"
            }
        }

        // Priority 3: On-device Studio Lookboard (enrolled selfie + exact garment crops from your body)
        if (!outFile.exists()) {
            val previewBmp = DemoLookRenderer.renderLookCard(
                context = context,
                recommendation = rec,
                weather = weather,
                userSelfiePath = selfiePath
            )
            BitmapUtils.saveBitmapPng(previewBmp, outFile)
            previewBmp.recycle()
            modeLabel = if (selfiePath != null) "Local Studio Look" else "Studio Preview"
        }

        val look = DailyLook(
            dateKey = LocalDate.now().toString(),
            title = rec.title,
            summary = rec.summary,
            reasoning = rec.reasoning,
            matchScore = rec.matchScore,
            itemIds = rec.items.map { it.id },
            renderedImagePath = outFile.absolutePath,
            isAiGenerated = isAi,
            renderModeLabel = modeLabel,
            weatherSnapshot = weather,
            occasion = settings.preferredStyle.label
        )
        repository.saveDailyLook(look)
        trimOldLookImages(looksDir, keep = outFile.name)
        FitCastWidgetProvider.updateAllWidgets(context)
        return LookGenerationResult(look = look, warning = warning)
    }

    private fun trimOldLookImages(dir: File, keep: String) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(6).forEach { f ->
            if (f.name != keep) f.delete()
        }
    }
}
