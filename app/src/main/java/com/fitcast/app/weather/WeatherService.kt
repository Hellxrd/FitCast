package com.fitcast.app.weather

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.LocationManager
import com.fitcast.app.data.CitySearchResult
import com.fitcast.app.data.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches live weather and city search results from Open-Meteo (free, no API key required).
 */
class WeatherService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @SuppressLint("MissingPermission")
    suspend fun resolveDeviceLocation(): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
                LocationManager.GPS_PROVIDER
            )
            providers.mapNotNull { p ->
                runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            }.maxByOrNull { it.time }?.let { it.latitude to it.longitude }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    suspend fun reverseCityName(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            val results = geocoder.getFromLocation(lat, lon, 1)
            results?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
        }.getOrNull()
    }

    suspend fun fetchWeather(
        latitude: Double,
        longitude: Double,
        cityName: String
    ): Result<WeatherSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=1"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Weather HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("Empty weather response")
                val json = JSONObject(body)
                val current = json.getJSONObject("current")
                val daily = json.getJSONObject("daily")
                val code = current.optInt("weather_code", 0)
                val precipArr = daily.optJSONArray("precipitation_probability_max")
                val minArr = daily.optJSONArray("temperature_2m_min")
                val maxArr = daily.optJSONArray("temperature_2m_max")

                WeatherSnapshot(
                    cityName = cityName,
                    latitude = latitude,
                    longitude = longitude,
                    tempC = current.optDouble("temperature_2m", 19.0),
                    feelsLikeC = current.optDouble("apparent_temperature", 18.0),
                    minTempC = minArr?.optDouble(0) ?: 12.0,
                    maxTempC = maxArr?.optDouble(0) ?: 23.0,
                    humidityPercent = current.optInt("relative_humidity_2m", 50),
                    windKph = current.optDouble("wind_speed_10m", 12.0),
                    precipProbability = precipArr?.optInt(0) ?: 0,
                    weatherCode = code,
                    conditionLabel = mapWmoCode(code),
                    isDay = current.optInt("is_day", 1) == 1,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    suspend fun searchCities(query: String): Result<List<CitySearchResult>> = withContext(Dispatchers.IO) {
        runCatching {
            if (query.trim().length < 2) return@runCatching emptyList()
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=6&language=en&format=json"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Geocoding HTTP ${resp.code}")
                val body = resp.body?.string() ?: return@runCatching emptyList()
                val results = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.getJSONObject(i)
                        add(
                            CitySearchResult(
                                name = obj.optString("name"),
                                country = obj.optString("country"),
                                admin1 = obj.optString("admin1").takeIf { it.isNotBlank() },
                                latitude = obj.getDouble("latitude"),
                                longitude = obj.getDouble("longitude")
                            )
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun mapWmoCode(code: Int): String = when (code) {
            0 -> "Clear Sky"
            1 -> "Mostly Clear"
            2 -> "Partly Cloudy"
            3 -> "Overcast"
            45, 48 -> "Foggy"
            51, 53, 55 -> "Drizzle"
            56, 57 -> "Freezing Drizzle"
            61 -> "Light Rain"
            63 -> "Rain"
            65 -> "Heavy Rain"
            66, 67 -> "Freezing Rain"
            71, 73, 75, 77 -> "Snow"
            80, 81, 82 -> "Showers"
            85, 86 -> "Snow Showers"
            95 -> "Thunderstorm"
            96, 99 -> "Storm & Hail"
            else -> "Fair"
        }
    }
}
