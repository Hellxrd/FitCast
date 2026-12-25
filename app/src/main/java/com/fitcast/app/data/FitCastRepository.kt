package com.fitcast.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Atomic JSON-backed repository for fast startup and zero schema migration issues.
 */
class FitCastRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("fitcast_prefs", Context.MODE_PRIVATE)
    private val storeDir = File(context.filesDir, "fitcast_store").apply { mkdirs() }
    private val wardrobeFile = File(storeDir, "wardrobe.json")
    private val dailyLookFile = File(storeDir, "daily_look.json")
    private val weatherFile = File(storeDir, "weather.json")
    private val faceProfileFile = File(storeDir, "face_profile_v2.json")
    val mediaDir = File(context.filesDir, "media").apply { mkdirs() }

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _wardrobe = MutableStateFlow<List<WardrobeItem>>(emptyList())
    val wardrobe: StateFlow<List<WardrobeItem>> = _wardrobe.asStateFlow()

    private val _dailyLook = MutableStateFlow<DailyLook?>(null)
    val dailyLook: StateFlow<DailyLook?> = _dailyLook.asStateFlow()

    private val _weather = MutableStateFlow<WeatherSnapshot?>(null)
    val weather: StateFlow<WeatherSnapshot?> = _weather.asStateFlow()

    private val _faceProfile = MutableStateFlow<UserFaceProfile?>(null)
    val faceProfile: StateFlow<UserFaceProfile?> = _faceProfile.asStateFlow()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        val loadedWeather = readWeather()
        val loadedProfile = readFaceProfile()
        var loadedWardrobe = readWardrobe()
        val loadedLook = readDailyLook()

        if (loadedWardrobe.isEmpty() && _settings.value.demoModeEnabled) {
            loadedWardrobe = DemoWardrobeSeeder.seedDemoWardrobe(mediaDir)
            writeWardrobe(loadedWardrobe)
        }

        _weather.value = loadedWeather ?: defaultWeather(_settings.value)
        _faceProfile.value = loadedProfile
        _wardrobe.value = loadedWardrobe
        _dailyLook.value = loadedLook
    }

    fun getSettingsSnapshot(): AppSettings = _settings.value

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        saveSettings(next)
    }

    suspend fun upsertWardrobeItem(item: WardrobeItem) = withContext(Dispatchers.IO) {
        val current = _wardrobe.value.toMutableList()
        val idx = current.indexOfFirst { it.id == item.id }
        if (idx >= 0) current[idx] = item else current.add(0, item)
        _wardrobe.value = current
        writeWardrobe(current)
    }

    suspend fun upsertWardrobeItems(items: List<WardrobeItem>) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val current = _wardrobe.value.toMutableList()
        for (item in items) {
            val idx = current.indexOfFirst { it.id == item.id }
            if (idx >= 0) current[idx] = item else current.add(0, item)
        }
        _wardrobe.value = current
        writeWardrobe(current)
    }

    suspend fun deleteWardrobeItem(itemId: String) = withContext(Dispatchers.IO) {
        val next = _wardrobe.value.filterNot { it.id == itemId }
        _wardrobe.value = next
        writeWardrobe(next)
    }

    suspend fun toggleFavorite(itemId: String) = withContext(Dispatchers.IO) {
        val next = _wardrobe.value.map {
            if (it.id == itemId) it.copy(isFavorite = !it.isFavorite) else it
        }
        _wardrobe.value = next
        writeWardrobe(next)
    }

    suspend fun clearDemoItems() = withContext(Dispatchers.IO) {
        val next = _wardrobe.value.filterNot { it.isDemo }
        _wardrobe.value = next
        writeWardrobe(next)
    }

    suspend fun ensureDemoSeeded() = withContext(Dispatchers.IO) {
        if (_wardrobe.value.none { !it.isDemo } && _wardrobe.value.isEmpty()) {
            val seeded = DemoWardrobeSeeder.seedDemoWardrobe(mediaDir)
            _wardrobe.value = seeded
            writeWardrobe(seeded)
        }
    }

    suspend fun saveWeather(snapshot: WeatherSnapshot) = withContext(Dispatchers.IO) {
        _weather.value = snapshot
        writeAtomic(weatherFile, weatherToJson(snapshot).toString())
    }

    suspend fun saveDailyLook(look: DailyLook) = withContext(Dispatchers.IO) {
        _dailyLook.value = look
        writeAtomic(dailyLookFile, dailyLookToJson(look).toString())
    }

    suspend fun saveFaceProfile(profile: UserFaceProfile) = withContext(Dispatchers.IO) {
        _faceProfile.value = profile
        writeAtomic(faceProfileFile, faceProfileToJson(profile).toString())
    }

    suspend fun clearFaceProfile() = withContext(Dispatchers.IO) {
        _faceProfile.value = null
        if (faceProfileFile.exists()) faceProfileFile.delete()
    }

    fun getCurrentDailyLookSync(): DailyLook? = _dailyLook.value ?: readDailyLook()

    fun getCurrentWeatherSync(): WeatherSnapshot =
        _weather.value ?: readWeather() ?: defaultWeather(loadSettings())

    fun getCurrentWardrobeSync(): List<WardrobeItem> {
        val mem = _wardrobe.value
        return if (mem.isNotEmpty()) mem else readWardrobe()
    }

    fun defaultWeather(s: AppSettings): WeatherSnapshot = WeatherSnapshot(
        cityName = s.cityName,
        latitude = s.latitude,
        longitude = s.longitude,
        tempC = 19.0,
        feelsLikeC = 18.0,
        minTempC = 12.0,
        maxTempC = 22.0,
        humidityPercent = 48,
        windKph = 14.0,
        precipProbability = 10,
        weatherCode = 1,
        conditionLabel = "Mostly Clear",
        isDay = true
    )

    private fun loadSettings(): AppSettings {
        return AppSettings(
            demoModeEnabled = prefs.getBoolean("demo_mode", true),
            cityName = prefs.getString("city_name", "Cairo") ?: "Cairo",
            latitude = prefs.getFloat("latitude", 30.0444f).toDouble(),
            longitude = prefs.getFloat("longitude", 31.2357f).toDouble(),
            useGpsLocation = prefs.getBoolean("use_gps", true),
            tempUnit = runCatching {
                TemperatureUnit.valueOf(prefs.getString("temp_unit", "CELSIUS") ?: "CELSIUS")
            }.getOrDefault(TemperatureUnit.CELSIUS),
            preferredStyle = runCatching {
                StyleVibe.valueOf(prefs.getString("preferred_style", "MINIMAL") ?: "MINIMAL")
            }.getOrDefault(StyleVibe.MINIMAL),
            refreshHour = prefs.getInt("refresh_hour", 7),
            refreshMinute = prefs.getInt("refresh_minute", 0),
            faceStrictness = runCatching {
                FaceStrictness.valueOf(prefs.getString("face_strictness", "BALANCED") ?: "BALANCED")
            }.getOrDefault(FaceStrictness.BALANCED),
            requirePersonAttribution = prefs.getBoolean("require_person_attr", true),
            useRealLookPhotos = prefs.getBoolean("use_real_look_photos", true),
            maxScanPhotos = prefs.getInt("max_scan_photos", 100),
            localSdEnabled = prefs.getBoolean("local_sd_enabled", false),
            localSdServerUrl = prefs.getString("local_sd_url", "") ?: "",
            localSdDenoisingStrength = prefs.getFloat("local_sd_strength", 0.42f)
        )
    }

    private fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putBoolean("demo_mode", s.demoModeEnabled)
            .putString("city_name", s.cityName)
            .putFloat("latitude", s.latitude.toFloat())
            .putFloat("longitude", s.longitude.toFloat())
            .putBoolean("use_gps", s.useGpsLocation)
            .putString("temp_unit", s.tempUnit.name)
            .putString("preferred_style", s.preferredStyle.name)
            .putInt("refresh_hour", s.refreshHour)
            .putInt("refresh_minute", s.refreshMinute)
            .putString("face_strictness", s.faceStrictness.name)
            .putBoolean("require_person_attr", s.requirePersonAttribution)
            .putBoolean("use_real_look_photos", s.useRealLookPhotos)
            .putInt("max_scan_photos", s.maxScanPhotos)
            .putBoolean("local_sd_enabled", s.localSdEnabled)
            .putString("local_sd_url", s.localSdServerUrl.trim())
            .putFloat("local_sd_strength", s.localSdDenoisingStrength)
            .apply()
    }

    private fun writeAtomic(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            file.writeText(content)
            tmp.delete()
        }
    }

    private fun writeWardrobe(items: List<WardrobeItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(itemToJson(it)) }
        writeAtomic(wardrobeFile, arr.toString())
    }

    private fun readWardrobe(): List<WardrobeItem> {
        if (!wardrobeFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(wardrobeFile.readText())
            buildList {
                for (i in 0 until arr.length()) add(itemFromJson(arr.getJSONObject(i)))
            }
        }.getOrDefault(emptyList())
    }

    private fun readWeather(): WeatherSnapshot? {
        if (!weatherFile.exists()) return null
        return runCatching { weatherFromJson(JSONObject(weatherFile.readText())) }.getOrNull()
    }

    private fun readDailyLook(): DailyLook? {
        if (!dailyLookFile.exists()) return null
        return runCatching { dailyLookFromJson(JSONObject(dailyLookFile.readText())) }.getOrNull()
    }

    private fun readFaceProfile(): UserFaceProfile? {
        if (!faceProfileFile.exists()) return null
        return runCatching { faceProfileFromJson(JSONObject(faceProfileFile.readText())) }.getOrNull()
    }

    private fun itemToJson(item: WardrobeItem) = JSONObject().apply {
        put("id", item.id)
        put("name", item.name)
        put("category", item.category.name)
        put("colorName", item.colorName)
        put("colorHex", item.colorHex)
        put("warmthLevel", item.warmthLevel)
        put("rainSafe", item.rainSafe)
        put("formality", item.formality)
        put("styles", JSONArray(item.styles.map { it.name }))
        put("description", item.description)
        put("imagePath", item.imagePath)
        put("attributedFullLookPath", item.attributedFullLookPath ?: JSONObject.NULL)
        put("matchSource", item.matchSource.name)
        put("faceSimilarity", item.faceSimilarity.toDouble())
        put("ownerConfidence", item.ownerConfidence.toDouble())
        put("isUserInPhoto", item.isUserInPhoto)
        put("isFavorite", item.isFavorite)
        put("isDemo", item.isDemo)
        put("lastWornDate", item.lastWornDate ?: JSONObject.NULL)
        put("createdAt", item.createdAt)
    }

    private fun itemFromJson(obj: JSONObject): WardrobeItem {
        val styleArr = obj.optJSONArray("styles")
        val styles = mutableListOf<StyleVibe>()
        if (styleArr != null) {
            for (i in 0 until styleArr.length()) {
                runCatching { StyleVibe.valueOf(styleArr.getString(i)) }.getOrNull()?.let { styles.add(it) }
            }
        }
        return WardrobeItem(
            id = obj.getString("id"),
            name = obj.getString("name"),
            category = runCatching { GarmentCategory.valueOf(obj.getString("category")) }.getOrDefault(GarmentCategory.TOP),
            colorName = obj.optString("colorName", "Neutral"),
            colorHex = obj.optString("colorHex", "#8E8A84"),
            warmthLevel = obj.optInt("warmthLevel", 2).coerceIn(1, 5),
            rainSafe = obj.optBoolean("rainSafe", false),
            formality = obj.optInt("formality", 2).coerceIn(1, 5),
            styles = if (styles.isEmpty()) listOf(StyleVibe.CASUAL) else styles,
            description = obj.optString("description", ""),
            imagePath = obj.getString("imagePath"),
            attributedFullLookPath = if (obj.isNull("attributedFullLookPath")) null else obj.optString("attributedFullLookPath"),
            matchSource = runCatching { MatchSource.valueOf(obj.optString("matchSource", "MANUAL_UPLOAD")) }
                .getOrDefault(MatchSource.MANUAL_UPLOAD),
            faceSimilarity = obj.optDouble("faceSimilarity", 0.0).toFloat(),
            ownerConfidence = obj.optDouble("ownerConfidence", 0.0).toFloat(),
            isUserInPhoto = obj.optBoolean("isUserInPhoto", false),
            isFavorite = obj.optBoolean("isFavorite", false),
            isDemo = obj.optBoolean("isDemo", false),
            lastWornDate = if (obj.isNull("lastWornDate")) null else obj.optString("lastWornDate"),
            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
        )
    }

    private fun weatherToJson(w: WeatherSnapshot) = JSONObject().apply {
        put("cityName", w.cityName)
        put("latitude", w.latitude)
        put("longitude", w.longitude)
        put("tempC", w.tempC)
        put("feelsLikeC", w.feelsLikeC)
        put("minTempC", w.minTempC)
        put("maxTempC", w.maxTempC)
        put("humidityPercent", w.humidityPercent)
        put("windKph", w.windKph)
        put("precipProbability", w.precipProbability)
        put("weatherCode", w.weatherCode)
        put("conditionLabel", w.conditionLabel)
        put("isDay", w.isDay)
        put("updatedAt", w.updatedAt)
    }

    private fun weatherFromJson(obj: JSONObject) = WeatherSnapshot(
        cityName = obj.optString("cityName", "Cairo"),
        latitude = obj.optDouble("latitude", 30.0444),
        longitude = obj.optDouble("longitude", 31.2357),
        tempC = obj.optDouble("tempC", 19.0),
        feelsLikeC = obj.optDouble("feelsLikeC", 18.0),
        minTempC = obj.optDouble("minTempC", 12.0),
        maxTempC = obj.optDouble("maxTempC", 22.0),
        humidityPercent = obj.optInt("humidityPercent", 48),
        windKph = obj.optDouble("windKph", 14.0),
        precipProbability = obj.optInt("precipProbability", 10),
        weatherCode = obj.optInt("weatherCode", 1),
        conditionLabel = obj.optString("conditionLabel", "Clear"),
        isDay = obj.optBoolean("isDay", true),
        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun dailyLookToJson(look: DailyLook) = JSONObject().apply {
        put("id", look.id)
        put("dateKey", look.dateKey)
        put("title", look.title)
        put("summary", look.summary)
        put("reasoning", look.reasoning)
        put("matchScore", look.matchScore)
        put("itemIds", JSONArray(look.itemIds))
        put("renderedImagePath", look.renderedImagePath ?: JSONObject.NULL)
        put("isAiGenerated", look.isAiGenerated)
        put("renderModeLabel", look.renderModeLabel)
        put("weatherSnapshot", weatherToJson(look.weatherSnapshot))
        put("occasion", look.occasion)
        put("generatedAt", look.generatedAt)
    }

    private fun dailyLookFromJson(obj: JSONObject): DailyLook {
        val idsArr = obj.optJSONArray("itemIds")
        val ids = buildList {
            if (idsArr != null) {
                for (i in 0 until idsArr.length()) add(idsArr.getString(i))
            }
        }
        return DailyLook(
            id = obj.getString("id"),
            dateKey = obj.getString("dateKey"),
            title = obj.getString("title"),
            summary = obj.getString("summary"),
            reasoning = obj.optString("reasoning", ""),
            matchScore = obj.optInt("matchScore", 90),
            itemIds = ids,
            renderedImagePath = if (obj.isNull("renderedImagePath")) null else obj.optString("renderedImagePath"),
            isAiGenerated = obj.optBoolean("isAiGenerated", false),
            renderModeLabel = obj.optString("renderModeLabel", "Local Lookbook"),
            weatherSnapshot = weatherFromJson(obj.getJSONObject("weatherSnapshot")),
            occasion = obj.optString("occasion", "Everyday"),
            generatedAt = obj.optLong("generatedAt", System.currentTimeMillis())
        )
    }

    private fun faceProfileToJson(p: UserFaceProfile) = JSONObject().apply {
        put("referencePhotoPaths", JSONArray(p.referencePhotoPaths))
        put("embeddings", JSONArray(p.embeddings.map { vec -> JSONArray(vec.map { it.toDouble() }) }))
        put("centroidEmbedding", JSONArray(p.centroidEmbedding.map { it.toDouble() }))
        put("modelKind", p.modelKind.name)
        put("updatedAt", p.updatedAt)
        put("matchedPhotosCount", p.matchedPhotosCount)
    }

    private fun faceProfileFromJson(obj: JSONObject): UserFaceProfile {
        val pathsArr = obj.optJSONArray("referencePhotoPaths") ?: JSONArray()
        val paths = buildList { for (i in 0 until pathsArr.length()) add(pathsArr.getString(i)) }
        val embsArr = obj.optJSONArray("embeddings") ?: JSONArray()
        val embs = buildList {
            for (i in 0 until embsArr.length()) {
                val inner = embsArr.getJSONArray(i)
                add(buildList { for (j in 0 until inner.length()) add(inner.getDouble(j).toFloat()) })
            }
        }
        val centArr = obj.optJSONArray("centroidEmbedding") ?: JSONArray()
        val centroid = buildList { for (i in 0 until centArr.length()) add(centArr.getDouble(i).toFloat()) }
        return UserFaceProfile(
            referencePhotoPaths = paths,
            embeddings = embs,
            centroidEmbedding = centroid,
            modelKind = runCatching {
                FaceEmbeddingModel.valueOf(obj.optString("modelKind", "LANDMARK_FALLBACK"))
            }.getOrDefault(FaceEmbeddingModel.LANDMARK_FALLBACK),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
            matchedPhotosCount = obj.optInt("matchedPhotosCount", 0)
        )
    }
}
