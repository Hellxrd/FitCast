package com.fitcast.app.localai

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class OpenModelId(
    val filename: String,
    val displayName: String,
    val description: String,
    val licenseNote: String,
    val approxSizeMb: Float,
    val downloadUrl: String,
    val expectedSha256: String
) {
    ARCFACE_MBF(
        filename = "w600k_mbf.onnx",
        displayName = "ArcFace MobileFaceNet",
        description = "512-d neural face recognition model (112×112 aligned faces). Runs fully offline on device.",
        licenseNote = "InsightFace Buffalo-S weights (non-commercial research / personal use)",
        approxSizeMb = 13.6f,
        downloadUrl = "https://huggingface.co/deepghs/insightface/resolve/4e1f33d3fe0e50a0945f3a53ab94ae8977ae7ddb/buffalo_s/w600k_mbf.onnx?download=true",
        expectedSha256 = "9cc6e4a75f0e2bf0b1aed94578f144d15175f357bdc05e815e5c4a02b319eb4f"
    ),
    CLIP_VISION_Q8(
        filename = "clip_vision_quantized.onnx",
        displayName = "CLIP ViT-B/32 Vision (INT8)",
        description = "Zero-shot visual outfit encoder used to classify garments cropped from your body.",
        licenseNote = "OpenAI CLIP ViT-B/32 • MIT License (Xenova ONNX export)",
        approxSizeMb = 89.1f,
        downloadUrl = "https://huggingface.co/Xenova/clip-vit-base-patch32/resolve/d15189d7028b43f1d3e65039190477f6af591c2a/onnx/vision_model_quantized.onnx",
        expectedSha256 = "583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299"
    ),
    CLIP_TEXT_Q8(
        filename = "clip_text_quantized.onnx",
        displayName = "CLIP ViT-B/32 Text (INT8)",
        description = "Computes on-device fashion prompt embeddings once and caches them for fast tagging.",
        licenseNote = "OpenAI CLIP ViT-B/32 • MIT License (Xenova ONNX export)",
        approxSizeMb = 64.0f,
        downloadUrl = "https://huggingface.co/Xenova/clip-vit-base-patch32/resolve/d15189d7028b43f1d3e65039190477f6af591c2a/onnx/text_model_quantized.onnx",
        expectedSha256 = "73baab855d406190da9faa498cfedf65f15cf309f4cc7385b7b032e6d08e5c3a"
    ),
    CLIP_TOKENIZER(
        filename = "clip_tokenizer.json",
        displayName = "CLIP BPE Tokenizer",
        description = "Vocabulary & merge table for local zero-shot garment labels.",
        licenseNote = "OpenAI CLIP • MIT License",
        approxSizeMb = 2.2f,
        downloadUrl = "https://huggingface.co/openai/clip-vit-base-patch32/resolve/3d74acf9a28c67741b2f4f2ea7635f0aaf6f0268/tokenizer.json",
        expectedSha256 = "b556ac8c99757ffb677208af34bc8c6721572114111a6e0aaf5fa69ff0b8d842"
    )
}

data class ModelDownloadState(
    val installed: Map<OpenModelId, Boolean> = emptyMap(),
    val activeDownload: OpenModelId? = null,
    val progress: Float = 0f,
    val statusMessage: String = "",
    val lastError: String? = null
)

/**
 * Manages open-weight ONNX model files inside app-private storage (`filesDir/models/`).
 * Supports one-tap pinned Hugging Face downloads with SHA-256 verification OR manual local import.
 */
class OpenWeightModelManager(private val context: Context) {

    val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    val clipTextCacheFile = File(modelsDir, "clip_fashion_label_embeds_v1.json")

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow(ModelDownloadState(installed = snapshotInstalled()))
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    fun modelFile(id: OpenModelId): File = File(modelsDir, id.filename)

    fun isInstalled(id: OpenModelId): Boolean {
        val f = modelFile(id)
        return f.exists() && f.length() > 10_000L
    }

    fun isFaceModelReady(): Boolean = isInstalled(OpenModelId.ARCFACE_MBF)

    fun isClipReady(): Boolean =
        isInstalled(OpenModelId.CLIP_VISION_Q8) &&
            isInstalled(OpenModelId.CLIP_TEXT_Q8) &&
            isInstalled(OpenModelId.CLIP_TOKENIZER)

    fun snapshotInstalled(): Map<OpenModelId, Boolean> =
        OpenModelId.entries.associateWith { isInstalled(it) }

    fun refreshStatus() {
        _state.value = _state.value.copy(installed = snapshotInstalled())
    }

    suspend fun downloadModel(id: OpenModelId): Result<File> = withContext(Dispatchers.IO) {
        val target = modelFile(id)
        val tmp = File(modelsDir, "${id.filename}.part")
        _state.value = _state.value.copy(
            activeDownload = id,
            progress = 0f,
            statusMessage = "Downloading ${id.displayName}…",
            lastError = null
        )

        runCatching {
            val req = Request.Builder().url(id.downloadUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val body = resp.body ?: error("Empty download response")
                val total = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var readTotal = 0L
                val buf = ByteArray(32 * 1024)

                FileOutputStream(tmp).use { out ->
                    body.byteStream().use { inp ->
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            readTotal += n
                            val pct = if (total > 0) (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                            _state.value = _state.value.copy(
                                progress = pct,
                                statusMessage = "Downloading ${id.displayName} (${(readTotal / 1_048_576f).let { String.format("%.1f", it) }} MB)"
                            )
                        }
                    }
                }

                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!sha.equals(id.expectedSha256, ignoreCase = true)) {
                    tmp.delete()
                    error("SHA-256 verification failed for ${id.filename}. Got $sha")
                }

                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
            if (id == OpenModelId.CLIP_TEXT_Q8 || id == OpenModelId.CLIP_TOKENIZER) {
                clipTextCacheFile.delete()
            }
            _state.value = _state.value.copy(
                installed = snapshotInstalled(),
                activeDownload = null,
                progress = 1f,
                statusMessage = "${id.displayName} verified & ready offline."
            )
            target
        }.onFailure { err ->
            tmp.delete()
            _state.value = _state.value.copy(
                installed = snapshotInstalled(),
                activeDownload = null,
                progress = 0f,
                statusMessage = "",
                lastError = err.message ?: "Download failed"
            )
        }
    }

    suspend fun downloadAllRecommended(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            for (id in OpenModelId.entries) {
                if (!isInstalled(id)) {
                    downloadModel(id).getOrThrow()
                }
            }
        }
    }

    suspend fun importLocalModel(id: OpenModelId, uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = modelFile(id)
            val tmp = File(modelsDir, "${id.filename}.imp")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(tmp).use { out -> inp.copyTo(out) }
            } ?: error("Could not read selected file.")
            if (tmp.length() < 10_000L) {
                tmp.delete()
                error("Selected file looks too small for ${id.displayName}.")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            if (id == OpenModelId.CLIP_TEXT_Q8 || id == OpenModelId.CLIP_TOKENIZER) {
                clipTextCacheFile.delete()
            }
            _state.value = _state.value.copy(
                installed = snapshotInstalled(),
                statusMessage = "Imported ${id.displayName} locally.",
                lastError = null
            )
            dest
        }
    }

    suspend fun deleteModel(id: OpenModelId) = withContext(Dispatchers.IO) {
        val f = modelFile(id)
        if (f.exists()) f.delete()
        if (id == OpenModelId.CLIP_TEXT_Q8 || id == OpenModelId.CLIP_TOKENIZER) {
            clipTextCacheFile.delete()
        }
        _state.value = _state.value.copy(
            installed = snapshotInstalled(),
            statusMessage = "Removed ${id.displayName}."
        )
    }

    fun totalInstalledMb(): Float =
        OpenModelId.entries.sumOf { id ->
            val f = modelFile(id)
            if (f.exists()) f.length() else 0L
        } / 1_048_576f
}
