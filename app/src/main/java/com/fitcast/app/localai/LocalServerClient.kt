package com.fitcast.app.localai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.data.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional client for a user's own self-hosted open-source image server on LAN
 * (e.g. Automatic1111 Stable Diffusion WebUI / Forge with `--api`, zero cloud API keys).
 */
class LocalServerClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun pingServer(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(baseUrl)
            val req = Request.Builder().url("$clean/sdapi/v1/sd-models").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Server responded HTTP ${resp.code}")
                val arr = JSONArray(resp.body?.string().orEmpty())
                "Connected to local SD server (${arr.length()} model(s))"
            }
        }
    }

    suspend fun generateStyledPortrait(
        baseUrl: String,
        initImageBase64: String,
        items: List<WardrobeItem>,
        weather: WeatherSnapshot,
        preferredStyle: StyleVibe,
        denoisingStrength: Float = 0.42f
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(baseUrl)
            val outfitDesc = items.joinToString(", ") { "${it.colorName} ${it.name}" }
            val lighting = when {
                weather.isRainy -> "overcast rainy daylight, damp minimalist street"
                weather.tempC >= 26 -> "bright warm sunny daylight, soft shadows"
                weather.tempC <= 12 -> "crisp cool morning golden sunlight"
                else -> "clean natural daylight editorial street photography"
            }
            val prompt = "natural full body editorial fashion photo of the exact same person wearing $outfitDesc, " +
                "${preferredStyle.label} style, $lighting, authentic fabric texture, 50mm lens, sharp focus, high detail"

            val payload = JSONObject().apply {
                put("init_images", JSONArray().put(initImageBase64))
                put("prompt", prompt)
                put("negative_prompt", "deformed face, altered identity, text, watermark, logo, blurry, extra limbs, cartoon")
                put("denoising_strength", denoisingStrength.coerceIn(0.2f, 0.7f))
                put("width", 576)
                put("height", 768)
                put("steps", 22)
                put("cfg_scale", 6.5)
            }

            val req = Request.Builder()
                .url("$clean/sdapi/v1/img2img")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Local SD HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string().orEmpty())
                val images = root.optJSONArray("images") ?: error("No images returned")
                val b64 = images.getString(0).substringAfter(",")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Could not decode image")
            }
        }
    }

    private fun normalizeBaseUrl(raw: String): String =
        raw.trim().trimEnd('/').also {
            if (!it.startsWith("http://") && !it.startsWith("https://")) {
                error("Server URL must start with http:// or https://")
            }
        }
}
