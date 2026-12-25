package com.fitcast.app.scanner

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.fitcast.app.data.FaceEmbeddingModel
import com.fitcast.app.data.UserFaceProfile
import com.fitcast.app.localai.OpenModelId
import com.fitcast.app.localai.OpenWeightModelManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.tasks.await
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

data class DetectedFaceMatch(
    val face: Face,
    val boundingBox: Rect,
    val similarity: Float,
    val isMatch: Boolean,
    val embedding: List<Float>,
    val modelUsed: FaceEmbeddingModel
)

data class FaceMatchSummary(
    val allFaces: List<DetectedFaceMatch>,
    val bestMatch: DetectedFaceMatch?,
    val modelUsed: FaceEmbeddingModel
) {
    val faceCount: Int get() = allFaces.size
    val hasMatch: Boolean get() = bestMatch?.isMatch == true
}

data class Point2D(val x: Float, val y: Float)

data class SimilarityTransform2D(
    val a: Float,
    val b: Float,
    val tx: Float,
    val ty: Float
) {
    fun apply(p: Point2D): Point2D = Point2D(a * p.x - b * p.y + tx, b * p.x + a * p.y + ty)
}

/**
 * Local neural face recognition powered by open-weight ArcFace MobileFaceNet (`w600k_mbf.onnx`, 512-d)
 * with exact 5-point Umeyama similarity alignment and multi-reference centroid matching.
 * Gracefully falls back to an offline landmark+color descriptor if the ONNX file isn't installed yet.
 */
class FaceMatcher(private val modelManager: OpenWeightModelManager? = null) {

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.055f)
            .build()
    )

    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var inputName: String = "input.1"

    val activeModelKind: FaceEmbeddingModel
        get() = if (ensureArcFaceSession() != null) FaceEmbeddingModel.ARCFACE_MBF_512
        else FaceEmbeddingModel.LANDMARK_FALLBACK

    private fun ensureArcFaceSession(): OrtSession? {
        if (ortSession != null) return ortSession
        val mgr = modelManager ?: return null
        if (!mgr.isFaceModelReady()) return null
        return runCatching {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val session = env.createSession(mgr.modelFile(OpenModelId.ARCFACE_MBF).absolutePath, opts)
            ortEnv = env
            ortSession = session
            inputName = session.inputNames.firstOrNull() ?: "input.1"
            session
        }.getOrNull()
    }

    suspend fun extractPrimaryFaceEmbedding(bitmap: Bitmap): Pair<List<Float>, FaceEmbeddingModel>? {
        val faces = detectFaces(bitmap)
        val primary = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() } ?: return null
        val kind = activeModelKind
        val emb = extractEmbeddingForFace(bitmap, primary, kind) ?: return null
        return emb to kind
    }

    suspend fun matchAllFaces(
        bitmap: Bitmap,
        profile: UserFaceProfile,
        threshold: Float
    ): FaceMatchSummary {
        val faces = detectFaces(bitmap)
        val activeKind = activeModelKind
        // Only run ArcFace comparison when profile embeddings match dimension; otherwise use compatible fallback
        val useKind = if (activeKind == profile.modelKind) activeKind else FaceEmbeddingModel.LANDMARK_FALLBACK

        if (faces.isEmpty()) {
            return FaceMatchSummary(emptyList(), null, useKind)
        }

        val matches = faces.mapNotNull { face ->
            val emb = extractEmbeddingForFace(bitmap, face, useKind) ?: return@mapNotNull null
            val sim = if (useKind == profile.modelKind) {
                scoreAgainstProfile(emb, profile)
            } else {
                // If user upgraded/downgraded model without re-enrolling, score cannot compare spaces
                0f
            }
            DetectedFaceMatch(
                face = face,
                boundingBox = face.boundingBox,
                similarity = sim,
                isMatch = sim >= threshold,
                embedding = emb,
                modelUsed = useKind
            )
        }

        val best = matches.maxByOrNull { it.similarity }
        return FaceMatchSummary(allFaces = matches, bestMatch = best, modelUsed = useKind)
    }

    suspend fun detectFaces(bitmap: Bitmap): List<Face> {
        val image = InputImage.fromBitmap(bitmap, 0)
        return runCatching { detector.process(image).await() }.getOrNull().orEmpty()
    }

    private fun extractEmbeddingForFace(
        bitmap: Bitmap,
        face: Face,
        modelKind: FaceEmbeddingModel
    ): List<Float>? {
        return if (modelKind == FaceEmbeddingModel.ARCFACE_MBF_512) {
            extractArcFaceEmbedding(bitmap, face)
        } else {
            computeFallbackDescriptor(bitmap, face)
        }
    }

    private fun extractArcFaceEmbedding(bitmap: Bitmap, face: Face): List<Float>? {
        val session = ensureArcFaceSession() ?: return null
        val env = ortEnv ?: return null
        val aligned = alignFaceTo112(bitmap, face)
        try {
            val tensorData = FloatArray(1 * 3 * 112 * 112)
            val pixels = IntArray(112 * 112)
            aligned.getPixels(pixels, 0, 112, 0, 0, 112, 112)
            val channelStride = 112 * 112
            for (i in 0 until channelStride) {
                val px = pixels[i]
                val r = ((px shr 16) and 0xFF).toFloat()
                val g = ((px shr 8) and 0xFF).toFloat()
                val b = (px and 0xFF).toFloat()
                // Standard InsightFace ArcFace normalization: (RGB - 127.5) / 127.5 in NCHW
                tensorData[i] = (r - 127.5f) / 127.5f
                tensorData[channelStride + i] = (g - 127.5f) / 127.5f
                tensorData[2 * channelStride + i] = (b - 127.5f) / 127.5f
            }

            val shape = longArrayOf(1L, 3L, 112L, 112L)
            OnnxTensor.createTensor(env, FloatBuffer.wrap(tensorData), shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { results ->
                    val rawOut = results[0].value
                    val vec = when (rawOut) {
                        is Array<*> -> {
                            val first = rawOut.firstOrNull()
                            if (first is FloatArray) first.toList() else return null
                        }
                        is FloatArray -> rawOut.toList()
                        else -> return null
                    }
                    return l2Normalize(vec)
                }
            }
        } catch (_: Throwable) {
            return null
        } finally {
            aligned.recycle()
        }
    }

    /**
     * Aligns face to canonical ArcFace 112×112 template via exact 5-point Umeyama similarity transform.
     * Sorts eyes & mouth corners by x-coordinate so viewer-left maps cleanly to template-left.
     */
    private fun alignFaceTo112(src: Bitmap, face: Face): Bitmap {
        val eyeA = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val eyeB = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mouthA = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
        val mouthB = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position

        if (eyeA != null && eyeB != null && nose != null && mouthA != null && mouthB != null) {
            val (leftEye, rightEye) = if (eyeA.x <= eyeB.x) eyeA to eyeB else eyeB to eyeA
            val (leftMouth, rightMouth) = if (mouthA.x <= mouthB.x) mouthA to mouthB else mouthB to mouthA

            val srcPts = listOf(
                Point2D(leftEye.x, leftEye.y),
                Point2D(rightEye.x, rightEye.y),
                Point2D(nose.x, nose.y),
                Point2D(leftMouth.x, leftMouth.y),
                Point2D(rightMouth.x, rightMouth.y)
            )
            val t = fitSimilarityTransform(srcPts, ARCFACE_TEMPLATE_112)
            if (t != null) {
                val matrix = Matrix().apply {
                    setValues(
                        floatArrayOf(
                            t.a, -t.b, t.tx,
                            t.b, t.a, t.ty,
                            0f, 0f, 1f
                        )
                    )
                }
                val out = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(src, matrix, paint)
                return out
            }
        }

        // Fallback padded bounding box crop
        val box = face.boundingBox
        val padX = (box.width() * 0.18f).toInt()
        val padY = (box.height() * 0.22f).toInt()
        val left = (box.left - padX).coerceIn(0, src.width - 1)
        val top = (box.top - padY).coerceIn(0, src.height - 1)
        val right = (box.right + padX).coerceIn(left + 1, src.width)
        val bottom = (box.bottom + padY).coerceIn(top + 1, src.height)
        val crop = Bitmap.createBitmap(src, left, top, right - left, bottom - top)
        val scaled = Bitmap.createScaledBitmap(crop, 112, 112, true)
        if (crop !== scaled) crop.recycle()
        return scaled
    }

    private fun computeFallbackDescriptor(bitmap: Bitmap, face: Face): List<Float> {
        val box = face.boundingBox
        val bw = box.width().coerceAtLeast(1).toFloat()
        val bh = box.height().coerceAtLeast(1).toFloat()

        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mouthL = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
        val mouthR = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
        val mouthB = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position

        val eyeDist = if (leftEye != null && rightEye != null) {
            hypot((rightEye.x - leftEye.x).toDouble(), (rightEye.y - leftEye.y).toDouble()).toFloat().coerceAtLeast(1f)
        } else bw * 0.4f

        val eyeMidX = if (leftEye != null && rightEye != null) (leftEye.x + rightEye.x) / 2f else box.exactCenterX()
        val eyeMidY = if (leftEye != null && rightEye != null) (leftEye.y + rightEye.y) / 2f else box.top + bh * 0.35f

        val geom = listOf(
            (bw / bh).coerceIn(0.4f, 1.8f),
            if (nose != null) hypot((nose.x - eyeMidX).toDouble(), (nose.y - eyeMidY).toDouble()).toFloat() / eyeDist else 0.7f,
            if (mouthL != null && mouthR != null) hypot((mouthR.x - mouthL.x).toDouble(), (mouthR.y - mouthL.y).toDouble()).toFloat() / eyeDist else 0.9f,
            if (mouthB != null && nose != null) abs(mouthB.y - nose.y) / eyeDist else 0.55f,
            if (mouthB != null) abs(mouthB.y - eyeMidY) / eyeDist else 1.25f,
            (face.headEulerAngleY / 90f).coerceIn(-1f, 1f) * 0.1f,
            (face.headEulerAngleZ / 90f).coerceIn(-1f, 1f) * 0.1f
        )

        val left = box.left.coerceIn(0, bitmap.width - 1)
        val top = box.top.coerceIn(0, bitmap.height - 1)
        val cropW = box.width().coerceIn(1, bitmap.width - left)
        val cropH = box.height().coerceIn(1, bitmap.height - top)
        val crop = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
        val thumb = Bitmap.createScaledBitmap(crop, 4, 4, true)
        if (crop !== bitmap) crop.recycle()

        val hsv = FloatArray(3)
        val appearance = mutableListOf<Float>()
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                Color.colorToHSV(thumb.getPixel(x, y), hsv)
                appearance.add(hsv[0] / 360f * 0.5f)
                appearance.add(hsv[1] * 0.6f)
                appearance.add(hsv[2] * 0.6f)
            }
        }
        thumb.recycle()
        return l2Normalize(geom.map { it * 1.4f } + appearance)
    }

    fun close() {
        runCatching { detector.close() }
        runCatching { ortSession?.close() }
        ortSession = null
    }

    companion object {
        // Canonical InsightFace ArcFace 112×112 5-point template
        val ARCFACE_TEMPLATE_112 = listOf(
            Point2D(38.2946f, 51.6963f), // left eye (viewer left)
            Point2D(73.5318f, 51.5014f), // right eye (viewer right)
            Point2D(56.0252f, 71.7366f), // nose tip
            Point2D(41.5493f, 92.3655f), // mouth left
            Point2D(70.7299f, 92.2041f)  // mouth right
        )

        /**
         * Closed-form 2D similarity transform (scale + rotation + translation) via least-squares.
         */
        fun fitSimilarityTransform(src: List<Point2D>, dst: List<Point2D>): SimilarityTransform2D? {
            if (src.size != dst.size || src.size < 2) return null
            val n = src.size.toFloat()
            val smx = src.sumOf { it.x.toDouble() }.toFloat() / n
            val smy = src.sumOf { it.y.toDouble() }.toFloat() / n
            val dmx = dst.sumOf { it.x.toDouble() }.toFloat() / n
            val dmy = dst.sumOf { it.y.toDouble() }.toFloat() / n

            var denom = 0f
            var sumA = 0f
            var sumB = 0f
            for (i in src.indices) {
                val sx = src[i].x - smx
                val sy = src[i].y - smy
                val dx = dst[i].x - dmx
                val dy = dst[i].y - dmy
                denom += sx * sx + sy * sy
                sumA += sx * dx + sy * dy
                sumB += sx * dy - sy * dx
            }
            if (denom <= 1e-6f) return null
            val a = sumA / denom
            val b = sumB / denom
            val tx = dmx - (a * smx - b * smy)
            val ty = dmy - (b * smx + a * smy)
            return SimilarityTransform2D(a, b, tx, ty)
        }

        fun scoreAgainstProfile(candidate: List<Float>, profile: UserFaceProfile): Float {
            val centroidSim = cosineSimilarity(candidate, profile.centroidEmbedding)
            val bestSampleSim = profile.embeddings.maxOfOrNull { cosineSimilarity(candidate, it) } ?: centroidSim
            return (0.6f * centroidSim + 0.4f * bestSampleSim).coerceIn(0f, 1f)
        }

        fun computeCentroid(embeddings: List<List<Float>>): List<Float> {
            if (embeddings.isEmpty()) return emptyList()
            val dim = embeddings.first().size
            val sum = FloatArray(dim)
            embeddings.forEach { vec ->
                if (vec.size == dim) {
                    for (i in 0 until dim) sum[i] += vec[i]
                }
            }
            return l2Normalize(sum.toList())
        }

        fun cosineSimilarity(a: List<Float>, b: List<Float>): Float {
            if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
            var dot = 0f
            var normA = 0f
            var normB = 0f
            for (i in a.indices) {
                dot += a[i] * b[i]
                normA += a[i] * a[i]
                normB += b[i] * b[i]
            }
            val denom = sqrt(normA) * sqrt(normB)
            return if (denom <= 1e-6f) 0f else (dot / denom).coerceIn(0f, 1f)
        }

        fun l2Normalize(vec: List<Float>): List<Float> {
            val norm = sqrt(vec.fold(0f) { acc, v -> acc + v * v })
            return if (norm <= 1e-6f) vec else vec.map { it / norm }
        }
    }
}
