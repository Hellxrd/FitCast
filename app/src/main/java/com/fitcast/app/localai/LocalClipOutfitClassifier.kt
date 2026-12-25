package com.fitcast.app.localai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import com.fitcast.app.data.GarmentCategory
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.scanner.FaceMatcher
import org.json.JSONArray
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.min

enum class BodyZone { UPPER, LOWER, SHOES }

data class FashionLabelSpec(
    val id: String,
    val zone: BodyZone,
    val displayLabel: String,
    val prompt: String,
    val category: GarmentCategory,
    val warmthLevel: Int,
    val rainSafe: Boolean,
    val formality: Int,
    val styles: List<StyleVibe>
)

data class ClassifiedGarment(
    val label: FashionLabelSpec,
    val confidence: Float,
    val color: DominantGarmentColor,
    val usedClipModel: Boolean
)

/**
 * Local open-weight zero-shot outfit classifier powered by quantized CLIP ViT-B/32 ONNX (MIT License).
 * Precomputes and caches text embeddings once on-device, then runs only the fast vision tower
 * on each anatomically cropped zone of the matched user's body.
 */
class LocalClipOutfitClassifier(private val modelManager: OpenWeightModelManager) {

    private var env: OrtEnvironment? = null
    private var visionSession: OrtSession? = null
    private var visionInputName: String = "pixel_values"
    private var labelEmbeddings: Map<String, List<Float>>? = null

    val isReady: Boolean get() = modelManager.isClipReady()

    fun ensureInitialized(): Boolean {
        if (visionSession != null && !labelEmbeddings.isNullOrEmpty()) return true
        if (!modelManager.isClipReady()) return false
        return runCatching {
            val ortEnv = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val vSession = ortEnv.createSession(
                modelManager.modelFile(OpenModelId.CLIP_VISION_Q8).absolutePath,
                opts
            )
            env = ortEnv
            visionSession = vSession
            visionInputName = vSession.inputNames.firstOrNull() ?: "pixel_values"
            labelEmbeddings = loadOrComputeTextEmbeddings(ortEnv, opts)
            !labelEmbeddings.isNullOrEmpty()
        }.getOrDefault(false)
    }

    fun classifyCrop(crop: Bitmap, zone: BodyZone): ClassifiedGarment? {
        val color = GarmentColorExtractor.extract(crop)
        if (!ensureInitialized()) return null

        val imageEmb = encodeImage(crop) ?: return null
        val embeds = labelEmbeddings ?: return null
        val candidates = FASHION_TAXONOMY.filter { it.zone == zone }

        var best: FashionLabelSpec? = null
        var bestScore = -1f
        for (spec in candidates) {
            val tEmb = embeds[spec.id] ?: continue
            val sim = FaceMatcher.cosineSimilarity(imageEmb, tEmb)
            if (sim > bestScore) {
                bestScore = sim
                best = spec
            }
        }
        val winner = best ?: return null
        return ClassifiedGarment(
            label = winner,
            confidence = bestScore.coerceIn(0f, 1f),
            color = color,
            usedClipModel = true
        )
    }

    private fun encodeImage(bitmap: Bitmap): List<Float>? {
        val session = visionSession ?: return null
        val ortEnv = env ?: return null

        // Resize shorter side to 224 and center crop 224×224
        val minSide = min(bitmap.width, bitmap.height).coerceAtLeast(1)
        val scale = 224f / minSide.toFloat()
        val resizedW = (bitmap.width * scale).toInt().coerceAtLeast(224)
        val resizedH = (bitmap.height * scale).toInt().coerceAtLeast(224)
        val resized = Bitmap.createScaledBitmap(bitmap, resizedW, resizedH, true)
        val xOff = ((resizedW - 224) / 2).coerceAtLeast(0)
        val yOff = ((resizedH - 224) / 2).coerceAtLeast(0)
        val sq = Bitmap.createBitmap(resized, xOff, yOff, 224, 224)
        if (resized !== bitmap && resized !== sq) resized.recycle()

        try {
            val pixels = IntArray(224 * 224)
            sq.getPixels(pixels, 0, 224, 0, 0, 224, 224)
            val stride = 224 * 224
            val data = FloatArray(1 * 3 * stride)
            for (i in 0 until stride) {
                val px = pixels[i]
                val r = ((px shr 16) and 0xFF) / 255f
                val g = ((px shr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                // Exact OpenAI CLIP normalization
                data[i] = (r - CLIP_MEAN[0]) / CLIP_STD[0]
                data[stride + i] = (g - CLIP_MEAN[1]) / CLIP_STD[1]
                data[2 * stride + i] = (b - CLIP_MEAN[2]) / CLIP_STD[2]
            }

            val shape = longArrayOf(1L, 3L, 224L, 224L)
            OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(data), shape).use { tensor ->
                session.run(mapOf(visionInputName to tensor)).use { results ->
                    val raw = extractEmbedVector(results) ?: return null
                    return FaceMatcher.l2Normalize(raw)
                }
            }
        } catch (_: Throwable) {
            return null
        } finally {
            if (sq !== bitmap) sq.recycle()
        }
    }

    private fun loadOrComputeTextEmbeddings(
        ortEnv: OrtEnvironment,
        opts: OrtSession.SessionOptions
    ): Map<String, List<Float>> {
        val cacheFile = modelManager.clipTextCacheFile
        if (cacheFile.exists()) {
            val cached = runCatching {
                val obj = JSONObject(cacheFile.readText())
                val map = mutableMapOf<String, List<Float>>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = obj.getJSONArray(k)
                    map[k] = buildList {
                        for (i in 0 until arr.length()) add(arr.getDouble(i).toFloat())
                    }
                }
                map
            }.getOrNull()
            if (cached != null && FASHION_TAXONOMY.all { it.id in cached }) {
                return cached
            }
        }

        val tokenizer = ClipTokenizer(modelManager.modelFile(OpenModelId.CLIP_TOKENIZER))
        val textSession = ortEnv.createSession(
            modelManager.modelFile(OpenModelId.CLIP_TEXT_Q8).absolutePath,
            opts
        )
        val inputNames = textSession.inputNames
        val resultMap = mutableMapOf<String, List<Float>>()

        try {
            for (spec in FASHION_TAXONOMY) {
                val (inputIds, attentionMask) = tokenizer.encode(spec.prompt)
                val shape = longArrayOf(1L, ClipTokenizer.MAX_LENGTH.toLong())
                val tensors = mutableMapOf<String, OnnxTensor>()
                val idTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(inputIds), shape)
                val maskTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(attentionMask), shape)
                try {
                    if ("input_ids" in inputNames) tensors["input_ids"] = idTensor
                    if ("attention_mask" in inputNames) tensors["attention_mask"] = maskTensor
                    if (tensors.isEmpty()) tensors[inputNames.first()] = idTensor
                    textSession.run(tensors).use { res ->
                        extractEmbedVector(res)?.let { vec ->
                            resultMap[spec.id] = FaceMatcher.l2Normalize(vec)
                        }
                    }
                } finally {
                    idTensor.close()
                    maskTensor.close()
                }
            }
        } finally {
            runCatching { textSession.close() }
        }

        if (resultMap.isNotEmpty()) {
            val root = JSONObject()
            resultMap.forEach { (k, v) -> root.put(k, JSONArray(v.map { it.toDouble() })) }
            cacheFile.writeText(root.toString())
        }
        return resultMap
    }

    private fun extractEmbedVector(results: OrtSession.Result): List<Float>? {
        val preferred = listOf("image_embeds", "text_embeds", "pooler_output")
        val value = preferred.firstNotNullOfOrNull { name ->
            runCatching { results.get(name).orElse(null)?.value }.getOrNull()
        } ?: results[0].value

        return when (value) {
            is Array<*> -> (value.firstOrNull() as? FloatArray)?.toList()
            is FloatArray -> value.toList()
            else -> null
        }
    }

    fun close() {
        runCatching { visionSession?.close() }
        visionSession = null
    }

    companion object {
        private val CLIP_MEAN = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
        private val CLIP_STD = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)

        val FASHION_TAXONOMY: List<FashionLabelSpec> = listOf(
            // Upper body (Tops, Outerwear, Dresses)
            FashionLabelSpec("tee", BodyZone.UPPER, "Crewneck Tee", "a photo of a person wearing a cotton t-shirt", GarmentCategory.TOP, 1, false, 1, listOf(StyleVibe.CASUAL, StyleVibe.MINIMAL, StyleVibe.STREETWEAR)),
            FashionLabelSpec("polo", BodyZone.UPPER, "Polo Shirt", "a photo of a person wearing a collared polo shirt", GarmentCategory.TOP, 1, false, 3, listOf(StyleVibe.SMART, StyleVibe.CLASSIC)),
            FashionLabelSpec("oxford", BodyZone.UPPER, "Button-Down Shirt", "a photo of a person wearing a button down dress shirt", GarmentCategory.TOP, 2, false, 4, listOf(StyleVibe.SMART, StyleVibe.CLASSIC, StyleVibe.MINIMAL)),
            FashionLabelSpec("linen_shirt", BodyZone.UPPER, "Linen Shirt", "a photo of a person wearing a casual relaxed linen shirt", GarmentCategory.TOP, 1, false, 2, listOf(StyleVibe.CASUAL, StyleVibe.MINIMAL)),
            FashionLabelSpec("tank", BodyZone.UPPER, "Sleeveless Top", "a photo of a person wearing a tank top or sleeveless shirt", GarmentCategory.TOP, 1, false, 1, listOf(StyleVibe.CASUAL)),
            FashionLabelSpec("sweater", BodyZone.UPPER, "Knit Sweater", "a photo of a person wearing a knitted wool sweater pullover", GarmentCategory.TOP, 4, false, 3, listOf(StyleVibe.MINIMAL, StyleVibe.CLASSIC, StyleVibe.SMART)),
            FashionLabelSpec("hoodie", BodyZone.UPPER, "Hoodie", "a photo of a person wearing a casual hooded sweatshirt hoodie", GarmentCategory.TOP, 4, false, 1, listOf(StyleVibe.STREETWEAR, StyleVibe.CASUAL)),
            FashionLabelSpec("cardigan", BodyZone.UPPER, "Cardigan", "a photo of a person wearing a button-up knit cardigan", GarmentCategory.TOP, 3, false, 3, listOf(StyleVibe.SMART, StyleVibe.CLASSIC)),
            FashionLabelSpec("denim_jacket", BodyZone.UPPER, "Denim Jacket", "a photo of a person wearing a denim trucker jacket", GarmentCategory.OUTERWEAR, 3, false, 2, listOf(StyleVibe.CASUAL, StyleVibe.STREETWEAR)),
            FashionLabelSpec("leather_jacket", BodyZone.UPPER, "Leather Jacket", "a photo of a person wearing a leather biker jacket", GarmentCategory.OUTERWEAR, 4, true, 3, listOf(StyleVibe.STREETWEAR, StyleVibe.MINIMAL)),
            FashionLabelSpec("bomber", BodyZone.UPPER, "Bomber Jacket", "a photo of a person wearing a cropped bomber jacket", GarmentCategory.OUTERWEAR, 3, true, 2, listOf(StyleVibe.STREETWEAR, StyleVibe.CASUAL)),
            FashionLabelSpec("blazer", BodyZone.UPPER, "Tailored Blazer", "a photo of a person wearing a tailored suit blazer jacket", GarmentCategory.OUTERWEAR, 3, false, 5, listOf(StyleVibe.SMART, StyleVibe.CLASSIC, StyleVibe.MINIMAL)),
            FashionLabelSpec("trench", BodyZone.UPPER, "Trench Coat", "a photo of a person wearing a long belted trench coat", GarmentCategory.OUTERWEAR, 3, true, 4, listOf(StyleVibe.CLASSIC, StyleVibe.MINIMAL, StyleVibe.SMART)),
            FashionLabelSpec("overcoat", BodyZone.UPPER, "Wool Overcoat", "a photo of a person wearing a heavy winter wool overcoat", GarmentCategory.OUTERWEAR, 5, false, 4, listOf(StyleVibe.MINIMAL, StyleVibe.CLASSIC, StyleVibe.SMART)),
            FashionLabelSpec("puffer", BodyZone.UPPER, "Puffer Jacket", "a photo of a person wearing a quilted puffer down jacket", GarmentCategory.OUTERWEAR, 5, true, 1, listOf(StyleVibe.CASUAL, StyleVibe.STREETWEAR)),
            FashionLabelSpec("dress", BodyZone.UPPER, "Dress", "a photo of a person wearing a stylish dress", GarmentCategory.DRESS, 2, false, 4, listOf(StyleVibe.CLASSIC, StyleVibe.MINIMAL, StyleVibe.SMART)),

            // Lower body (Bottoms)
            FashionLabelSpec("jeans", BodyZone.LOWER, "Denim Jeans", "a photo of a person wearing blue or black denim jeans", GarmentCategory.BOTTOM, 3, false, 2, listOf(StyleVibe.CASUAL, StyleVibe.STREETWEAR)),
            FashionLabelSpec("chinos", BodyZone.LOWER, "Chinos", "a photo of a person wearing cotton chino pants", GarmentCategory.BOTTOM, 2, false, 3, listOf(StyleVibe.SMART, StyleVibe.CASUAL, StyleVibe.MINIMAL)),
            FashionLabelSpec("tailored_trousers", BodyZone.LOWER, "Tailored Trousers", "a photo of a person wearing pleated dress trousers", GarmentCategory.BOTTOM, 3, false, 4, listOf(StyleVibe.SMART, StyleVibe.MINIMAL, StyleVibe.CLASSIC)),
            FashionLabelSpec("cargo", BodyZone.LOWER, "Cargo Pants", "a photo of a person wearing utility cargo pants", GarmentCategory.BOTTOM, 3, false, 1, listOf(StyleVibe.STREETWEAR, StyleVibe.CASUAL)),
            FashionLabelSpec("joggers", BodyZone.LOWER, "Joggers", "a photo of a person wearing sweatpants joggers", GarmentCategory.BOTTOM, 3, false, 1, listOf(StyleVibe.CASUAL, StyleVibe.STREETWEAR)),
            FashionLabelSpec("shorts", BodyZone.LOWER, "Shorts", "a photo of a person wearing casual summer shorts", GarmentCategory.BOTTOM, 1, false, 1, listOf(StyleVibe.CASUAL)),
            FashionLabelSpec("skirt", BodyZone.LOWER, "Skirt", "a photo of a person wearing a midi or mini skirt", GarmentCategory.BOTTOM, 2, false, 3, listOf(StyleVibe.CLASSIC, StyleVibe.MINIMAL)),

            // Footwear
            FashionLabelSpec("sneakers", BodyZone.SHOES, "Sneakers", "a close-up photo of low-top leather or canvas sneakers", GarmentCategory.SHOES, 2, true, 2, listOf(StyleVibe.CASUAL, StyleVibe.MINIMAL, StyleVibe.STREETWEAR)),
            FashionLabelSpec("boots", BodyZone.SHOES, "Leather Boots", "a close-up photo of ankle chelsea or combat boots", GarmentCategory.SHOES, 4, true, 3, listOf(StyleVibe.MINIMAL, StyleVibe.SMART, StyleVibe.CLASSIC)),
            FashionLabelSpec("loafers", BodyZone.SHOES, "Loafers", "a close-up photo of leather penny loafers or dress shoes", GarmentCategory.SHOES, 2, true, 4, listOf(StyleVibe.SMART, StyleVibe.CLASSIC, StyleVibe.MINIMAL)),
            FashionLabelSpec("sandals", BodyZone.SHOES, "Sandals", "a close-up photo of open summer sandals", GarmentCategory.SHOES, 1, false, 1, listOf(StyleVibe.CASUAL))
        )
    }
}
