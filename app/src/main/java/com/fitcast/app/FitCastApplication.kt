package com.fitcast.app

import android.app.Application
import com.fitcast.app.data.FitCastRepository
import com.fitcast.app.engine.LookGenerator
import com.fitcast.app.localai.LocalServerClient
import com.fitcast.app.localai.OpenWeightModelManager
import com.fitcast.app.scanner.GalleryScanner
import com.fitcast.app.weather.WeatherService
import com.fitcast.app.widget.DailyOutfitWorker

class FitCastApplication : Application() {

    lateinit var repository: FitCastRepository
        private set
    lateinit var modelManager: OpenWeightModelManager
        private set
    lateinit var weatherService: WeatherService
        private set
    lateinit var localServerClient: LocalServerClient
        private set
    lateinit var galleryScanner: GalleryScanner
        private set
    lateinit var lookGenerator: LookGenerator
        private set

    override fun onCreate() {
        super.onCreate()
        repository = FitCastRepository(this)
        modelManager = OpenWeightModelManager(this)
        weatherService = WeatherService(this)
        localServerClient = LocalServerClient()
        galleryScanner = GalleryScanner(this, repository, modelManager)
        lookGenerator = LookGenerator(this, repository, weatherService, localServerClient)

        val settings = repository.getSettingsSnapshot()
        DailyOutfitWorker.scheduleDaily(this, settings.refreshHour, settings.refreshMinute)
    }
}
