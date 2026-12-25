package com.fitcast.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitcast.app.FitCastApplication
import com.fitcast.app.data.AppSettings
import com.fitcast.app.data.CitySearchResult
import com.fitcast.app.data.DailyLook
import com.fitcast.app.data.FaceStrictness
import com.fitcast.app.data.GarmentCategory
import com.fitcast.app.data.MatchSource
import com.fitcast.app.data.ScanProgress
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.data.TemperatureUnit
import com.fitcast.app.data.UserFaceProfile
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.data.WeatherSnapshot
import com.fitcast.app.localai.BodyZone
import com.fitcast.app.localai.GarmentColorExtractor
import com.fitcast.app.localai.LocalClipOutfitClassifier
import com.fitcast.app.localai.ModelDownloadState
import com.fitcast.app.localai.OpenModelId
import com.fitcast.app.scanner.BitmapUtils
import com.fitcast.app.scanner.FaceMatcher
import com.fitcast.app.widget.DailyOutfitWorker
import com.fitcast.app.widget.FitCastWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class FitCastViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FitCastApplication
    private val repo = app.repository
    private val modelManager = app.modelManager
    private val weatherService = app.weatherService
    private val localServer = app.localServerClient
    private val scanner = app.galleryScanner
    private val lookGen = app.lookGenerator

    val settings: StateFlow<AppSettings> = repo.settings
    val wardrobe: StateFlow<List<WardrobeItem>> = repo.wardrobe
    val dailyLook: StateFlow<DailyLook?> = repo.dailyLook
    val weather: StateFlow<WeatherSnapshot?> = repo.weather
    val faceProfile: StateFlow<UserFaceProfile?> = repo.faceProfile
    val modelState: StateFlow<ModelDownloadState> = modelManager.state

    private val _isGeneratingLook = MutableStateFlow(false)
    val isGeneratingLook: StateFlow<Boolean> = _isGeneratingLook.asStateFlow()

    private val _scanProgress = MutableStateFlow(ScanProgress())
    val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _cityResults = MutableStateFlow<List<CitySearchResult>>(emptyList())
    val cityResults: StateFlow<List<CitySearchResult>> = _cityResults.asStateFlow()

    private val _isTestingServer = MutableStateFlow(false)
    val isTestingServer: StateFlow<Boolean> = _isTestingServer.asStateFlow()

    private val _serverTestResult = MutableStateFlow<Pair<Boolean, String>?>(null)
    val serverTestResult: StateFlow<Pair<Boolean, String>?> = _serverTestResult.asStateFlow()

    init {
        viewModelScope.launch {
            repo.initialize()
            modelManager.refreshStatus()
            if (repo.dailyLook.value == null) {
                generateDailyLook(tryLocalSd = false)
            } else {
                refreshWeatherOnly()
            }
        }
    }

    fun consumeToast() {
        _statusToast.value = null
    }

    fun refreshWeatherOnly() {
        viewModelScope.launch {
            val s = repo.getSettingsSnapshot()
            var lat = s.latitude
            var lon = s.longitude
            var city = s.cityName
            if (s.useGpsLocation) {
                val coords = weatherService.resolveDeviceLocation()
                if (coords != null) {
                    lat = coords.first
                    lon = coords.second
                    city = weatherService.reverseCityName(lat, lon) ?: city
                }
            }
            weatherService.fetchWeather(lat, lon, city).onSuccess {
                repo.saveWeather(it)
                FitCastWidgetProvider.updateAllWidgets(app)
            }
        }
    }

    fun generateDailyLook(tryLocalSd: Boolean = true, shuffleSeed: Long = System.currentTimeMillis()) {
        if (_isGeneratingLook.value) return
        viewModelScope.launch {
            _isGeneratingLook.value = true
            try {
                val result = lookGen.generateTodayLook(tryLocalSd = tryLocalSd, seed = shuffleSeed)
                result.warning?.let { _statusToast.value = it }
            } catch (t: Throwable) {
                _statusToast.value = "Could not update look: ${t.message}"
            } finally {
                _isGeneratingLook.value = false
            }
        }
    }

    fun regenerateWithItemSwapped(oldItemId: String, newItem: WardrobeItem) {
        val look = repo.dailyLook.value ?: return
        val map = repo.wardrobe.value.associateBy { it.id }
        val updatedItems = look.itemIds.mapNotNull { id ->
            if (id == oldItemId) newItem else map[id]
        }
        viewModelScope.launch {
            _isGeneratingLook.value = true
            try {
                val res = lookGen.regenerateWithCustomItems(updatedItems)
                res.warning?.let { _statusToast.value = it }
            } finally {
                _isGeneratingLook.value = false
            }
        }
    }

    /**
     * Multi-reference enrollment (up to 5 selfies). Computes 5-point aligned ArcFace 512-d embeddings
     * (or fallback descriptor) and updates the L2-normalized centroid vector.
     */
    fun addReferenceSelfie(uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val dest = File(repo.mediaDir, "ref_selfie_${UUID.randomUUID().toString().take(6)}.jpg")
                BitmapUtils.copyUriToInternalFile(app, uri, dest, maxDimension = 1024, jpegQuality = 92)
            } ?: run {
                _statusToast.value = "Couldn't read that photo. Try another selfie."
                return@launch
            }

            val bmp = withContext(Dispatchers.IO) { BitmapUtils.loadBitmap(app, saved.absolutePath, 1024) }
            if (bmp == null) {
                _statusToast.value = "Couldn't decode selfie."
                return@launch
            }

            val matcher = FaceMatcher(modelManager)
            val extracted = try {
                matcher.extractPrimaryFaceEmbedding(bmp)
            } finally {
                bmp.recycle()
                matcher.close()
            }

            if (extracted == null) {
                saved.delete()
                _statusToast.value = "No clear face detected. Use a bright, front-facing selfie."
                return@launch
            }

            val (emb, modelKind) = extracted
            val existing = repo.faceProfile.value
            val sameModel = existing != null && existing.modelKind == modelKind

            val paths = if (sameModel) (existing!!.referencePhotoPaths + saved.absolutePath).takeLast(5) else listOf(saved.absolutePath)
            val embs = if (sameModel) (existing!!.embeddings + listOf(emb)).takeLast(5) else listOf(emb)
            val centroid = FaceMatcher.computeCentroid(embs)

            repo.saveFaceProfile(
                UserFaceProfile(
                    referencePhotoPaths = paths,
                    embeddings = embs,
                    centroidEmbedding = centroid,
                    modelKind = modelKind,
                    updatedAt = System.currentTimeMillis(),
                    matchedPhotosCount = if (sameModel) existing!!.matchedPhotosCount else 0
                )
            )
            _statusToast.value = "Saved selfie ${paths.size}/5 using ${modelKind.label}."
            generateDailyLook(tryLocalSd = false)
        }
    }

    fun clearFaceProfile() {
        viewModelScope.launch {
            repo.clearFaceProfile()
            _statusToast.value = "Face profile cleared."
        }
    }

    fun startGalleryScan() {
        if (_scanProgress.value.isScanning) return
        viewModelScope.launch {
            _scanProgress.value = ScanProgress(isScanning = true, statusMessage = "Starting local gallery scan…")
            try {
                val found = scanner.scanGallery { progress ->
                    _scanProgress.value = progress
                }
                if (found.isNotEmpty()) {
                    _statusToast.value = "Added ${found.size} verified outfit piece(s) from photos of you!"
                    generateDailyLook(tryLocalSd = false)
                }
            } catch (t: Throwable) {
                _scanProgress.value = ScanProgress(
                    isScanning = false,
                    statusMessage = "Scan error: ${t.message}"
                )
            }
        }
    }

    fun addManualPhoto(uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val dest = File(repo.mediaDir, "manual_${UUID.randomUUID().toString().take(8)}.jpg")
                BitmapUtils.copyUriToInternalFile(app, uri, dest, maxDimension = 1024, jpegQuality = 88)
            } ?: run {
                _statusToast.value = "Could not import photo."
                return@launch
            }

            val item = withContext(Dispatchers.IO) {
                val bmp = BitmapUtils.loadBitmap(app, saved.absolutePath, 640)
                if (bmp != null) {
                    val clip = LocalClipOutfitClassifier(modelManager)
                    try {
                        val classified = clip.classifyCrop(bmp, BodyZone.UPPER)
                        if (classified != null) {
                            WardrobeItem(
                                name = "${classified.color.name} ${classified.label.displayLabel}",
                                category = classified.label.category,
                                colorName = classified.color.name,
                                colorHex = classified.color.hex,
                                warmthLevel = classified.label.warmthLevel,
                                rainSafe = classified.label.rainSafe,
                                formality = classified.label.formality,
                                styles = classified.label.styles,
                                description = "Tagged locally with CLIP (${(classified.confidence * 100).toInt()}%)",
                                imagePath = saved.absolutePath,
                                matchSource = MatchSource.MANUAL_UPLOAD,
                                isDemo = false
                            )
                        } else {
                            val color = GarmentColorExtractor.extract(bmp)
                            WardrobeItem(
                                name = "${color.name} Wardrobe Piece",
                                category = GarmentCategory.TOP,
                                colorName = color.name,
                                colorHex = color.hex,
                                warmthLevel = 2,
                                description = "Imported locally — tap to edit category & tags.",
                                imagePath = saved.absolutePath,
                                matchSource = MatchSource.MANUAL_UPLOAD,
                                isDemo = false
                            )
                        }
                    } finally {
                        clip.close()
                        bmp.recycle()
                    }
                } else null
            }

            if (item != null) {
                repo.upsertWardrobeItem(item)
                _statusToast.value = "Added ${item.name}!"
            }
        }
    }

    fun updateWardrobeItem(item: WardrobeItem) {
        viewModelScope.launch { repo.upsertWardrobeItem(item) }
    }

    fun toggleFavorite(itemId: String) {
        viewModelScope.launch { repo.toggleFavorite(itemId) }
    }

    fun deleteWardrobeItem(itemId: String) {
        viewModelScope.launch {
            repo.deleteWardrobeItem(itemId)
            _statusToast.value = "Item removed."
        }
    }

    fun clearDemoItems() {
        viewModelScope.launch {
            repo.clearDemoItems()
            repo.updateSettings { it.copy(demoModeEnabled = false) }
            _statusToast.value = "Demo wardrobe cleared."
        }
    }

    fun restoreDemoItems() {
        viewModelScope.launch {
            repo.updateSettings { it.copy(demoModeEnabled = true) }
            repo.ensureDemoSeeded()
            generateDailyLook(tryLocalSd = false)
            _statusToast.value = "Demo wardrobe restored."
        }
    }

    // Open-weight ONNX model management
    fun downloadModel(id: OpenModelId) {
        viewModelScope.launch {
            val res = modelManager.downloadModel(id)
            if (res.isSuccess) {
                _statusToast.value = "${id.displayName} ready offline!"
            } else {
                _statusToast.value = res.exceptionOrNull()?.message ?: "Download failed"
            }
        }
    }

    fun downloadAllModels() {
        viewModelScope.launch {
            val res = modelManager.downloadAllRecommended()
            _statusToast.value = if (res.isSuccess) {
                "All open-weight local AI models verified & ready!"
            } else {
                res.exceptionOrNull()?.message ?: "Download interrupted"
            }
        }
    }

    fun importLocalModel(id: OpenModelId, uri: Uri) {
        viewModelScope.launch {
            val res = modelManager.importLocalModel(id, uri)
            _statusToast.value = if (res.isSuccess) {
                "Imported ${id.displayName}!"
            } else {
                res.exceptionOrNull()?.message ?: "Import failed"
            }
        }
    }

    fun deleteModel(id: OpenModelId) {
        viewModelScope.launch {
            modelManager.deleteModel(id)
            _statusToast.value = "Deleted ${id.displayName}."
        }
    }

    // Optional self-hosted open-source SD LAN server
    fun saveLocalSdConfig(enabled: Boolean, url: String, strength: Float) {
        repo.updateSettings {
            it.copy(
                localSdEnabled = enabled,
                localSdServerUrl = url.trim(),
                localSdDenoisingStrength = strength
            )
        }
        _serverTestResult.value = null
        _statusToast.value = "Local SD server settings saved."
    }

    fun testLocalSdServer(url: String) {
        if (url.trim().isBlank()) {
            _serverTestResult.value = false to "Enter your LAN server URL (e.g. http://192.168.1.50:7860)."
            return
        }
        viewModelScope.launch {
            _isTestingServer.value = true
            val res = localServer.pingServer(url)
            _serverTestResult.value = if (res.isSuccess) true to res.getOrThrow()
            else false to (res.exceptionOrNull()?.message ?: "Connection failed")
            _isTestingServer.value = false
        }
    }

    fun searchCities(query: String) {
        viewModelScope.launch {
            if (query.trim().length < 2) {
                _cityResults.value = emptyList()
                return@launch
            }
            weatherService.searchCities(query).onSuccess { _cityResults.value = it }
        }
    }

    fun selectCity(city: CitySearchResult) {
        repo.updateSettings {
            it.copy(cityName = city.name, latitude = city.latitude, longitude = city.longitude, useGpsLocation = false)
        }
        _cityResults.value = emptyList()
        refreshWeatherOnly()
        _statusToast.value = "Weather city set to ${city.name}."
    }

    fun setUseGps(enabled: Boolean) {
        repo.updateSettings { it.copy(useGpsLocation = enabled) }
        if (enabled) refreshWeatherOnly()
    }

    fun setTempUnit(unit: TemperatureUnit) {
        repo.updateSettings { it.copy(tempUnit = unit) }
        FitCastWidgetProvider.updateAllWidgets(app)
    }

    fun setPreferredStyle(style: StyleVibe) {
        repo.updateSettings { it.copy(preferredStyle = style) }
    }

    fun setRefreshTime(hour: Int, minute: Int) {
        repo.updateSettings { it.copy(refreshHour = hour, refreshMinute = minute) }
        DailyOutfitWorker.scheduleDaily(app, hour, minute)
    }

    fun setFaceStrictness(strictness: FaceStrictness) {
        repo.updateSettings { it.copy(faceStrictness = strictness) }
    }

    fun setRequirePersonAttribution(enabled: Boolean) {
        repo.updateSettings { it.copy(requirePersonAttribution = enabled) }
    }

    fun setUseRealLookPhotos(enabled: Boolean) {
        repo.updateSettings { it.copy(useRealLookPhotos = enabled) }
    }

    fun pinHomeWidget() {
        val ok = FitCastWidgetProvider.requestPinWidget(app)
        _statusToast.value = if (ok) {
            "Confirm the FitCast widget prompt on your home screen!"
        } else {
            "Long-press your home screen → Widgets → FitCast Daily Look."
        }
    }
}
