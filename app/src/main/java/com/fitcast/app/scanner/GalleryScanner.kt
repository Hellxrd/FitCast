package com.fitcast.app.scanner

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import com.fitcast.app.data.FaceEmbeddingModel
import com.fitcast.app.data.FitCastRepository
import com.fitcast.app.data.GarmentCategory
import com.fitcast.app.data.MatchSource
import com.fitcast.app.data.ScanProgress
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.localai.BodyZone
import com.fitcast.app.localai.GarmentColorExtractor
import com.fitcast.app.localai.LocalClipOutfitClassifier
import com.fitcast.app.localai.OpenWeightModelManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * 100% local gallery scanner (zero cloud API keys):
 * 1. Matches EVERY face in each photo against the enrolled user profile (ArcFace 512-d ONNX + 5-pt alignment).
 * 2. Verifies via ML Kit Pose Detection that the MATCHED face is actually the person wearing the outfit
 *    (rejecting group/background photos where someone else wears the foreground clothes).
 * 3. Crops upper/lower/shoes zones exclusively from the matched user's body (clamped away from adjacent people).
 * 4. Classifies each garment crop locally using open-weight CLIP ViT-B/32 ONNX + non-skin color extraction.
 */
class GalleryScanner(
    private val context: Context,
    private val repository: FitCastRepository,
    private val modelManager: OpenWeightModelManager
) {
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder()
            .setConfidenceThreshold(0.55f)
            .build()
    )

    suspend fun scanGallery(
        onProgress: (ScanProgress) -> Unit
    ): List<WardrobeItem> = withContext(Dispatchers.IO) {
        val settings = repository.getSettingsSnapshot()
        val faceProfile = repository.faceProfile.value
        if (faceProfile == null) {
            onProgress(
                ScanProgress(
                    isScanning = false,
                    statusMessage = "Enroll at least one reference selfie first so FitCast can recognize you."
                )
            )
            return@withContext emptyList()
        }

        val uris = queryRecentPhotoUris(limit = settings.maxScanPhotos)
        if (uris.isEmpty()) {
            onProgress(
                ScanProgress(
                    isScanning = false,
                    statusMessage = "No accessible photos found. Grant gallery permission to scan."
                )
            )
            return@withContext emptyList()
        }

        val matcher = FaceMatcher(modelManager)
        val attributor = PersonOutfitAttributor()
        val clipClassifier = LocalClipOutfitClassifier(modelManager)

        val faceEngineLabel = if (matcher.activeModelKind == FaceEmbeddingModel.ARCFACE_MBF_512) "ArcFace" else "Landmark"
        val clipEngineLabel = if (clipClassifier.isReady) "CLIP ViT-B/32" else "ML Kit"
        val engineSummary = "$faceEngineLabel + Pose + $clipEngineLabel"

        if (matcher.activeModelKind != faceProfile.modelKind) {
            onProgress(
                ScanProgress(
                    isScanning = false,
                    activeEngineLabel = engineSummary,
                    statusMessage = "Face model changed (${faceProfile.modelKind.label} → ${matcher.activeModelKind.label}). Please re-enroll your selfie first."
                )
            )
            matcher.close()
            attributor.close()
            clipClassifier.close()
            return@withContext emptyList()
        }

        val threshold = if (faceProfile.modelKind == FaceEmbeddingModel.ARCFACE_MBF_512) {
            settings.faceStrictness.arcFaceThreshold
        } else {
            settings.faceStrictness.fallbackThreshold
        }

        val imported = mutableListOf<WardrobeItem>()
        var faceMatches = 0
        var attributedCount = 0
        var rejectedOther = 0
        var outfitCount = 0

        try {
            uris.forEachIndexed { index, uri ->
                onProgress(
                    ScanProgress(
                        isScanning = true,
                        scannedCount = index + 1,
                        totalCount = uris.size,
                        faceMatchCount = faceMatches,
                        attributedCount = attributedCount,
                        rejectedOtherPersonCount = rejectedOther,
                        outfitCount = outfitCount,
                        activeEngineLabel = engineSummary,
                        statusMessage = "Scanning ${index + 1}/${uris.size} locally ($engineSummary)…"
                    )
                )

                val bmp = BitmapUtils.loadBitmap(context, uri.toString(), maxDimension = 1024)
                    ?: return@forEachIndexed

                try {
                    // Step 1: Detect ALL faces and score against user's enrolled profile
                    val faceSummary = matcher.matchAllFaces(bmp, faceProfile, threshold)
                    val matchedFace = faceSummary.bestMatch?.takeIf { it.isMatch } ?: return@forEachIndexed
                    faceMatches++

                    // Step 2: Verify the matched face IS the person wearing the outfit being recognized
                    val otherBoxes = faceSummary.allFaces
                        .filter { it.boundingBox != matchedFace.boundingBox }
                        .map { it.boundingBox }

                    val zones = attributor.attributeOutfitToUser(
                        bitmap = bmp,
                        matchedFaceBox = matchedFace.boundingBox,
                        otherFaceBoxes = otherBoxes,
                        requireStrictAttribution = settings.requirePersonAttribution
                    )

                    if (!zones.isAccepted) {
                        rejectedOther++
                        return@forEachIndexed
                    }
                    attributedCount++

                    val photoTag = UUID.randomUUID().toString().take(8)
                    val fullLookPath = attributor.cropSafe(bmp, zones.fullLookCrop)?.let { fullBmp ->
                        val file = File(repository.mediaDir, "full_${photoTag}.jpg")
                        saveJpeg(fullBmp, file, 90)
                        fullBmp.recycle()
                        file.absolutePath
                    }

                    val matchSource = when {
                        matchedFace.modelUsed == FaceEmbeddingModel.ARCFACE_MBF_512 && zones.status == com.fitcast.app.scanner.AttributionStatus.POSE_VERIFIED ->
                            MatchSource.FACE_ARCFACE_POSE_VERIFIED
                        matchedFace.modelUsed == FaceEmbeddingModel.ARCFACE_MBF_512 ->
                            MatchSource.FACE_ARCFACE_ANCHORED
                        zones.status == com.fitcast.app.scanner.AttributionStatus.POSE_VERIFIED ->
                            MatchSource.FACE_LOCAL_POSE_VERIFIED
                        else -> MatchSource.FACE_LOCAL_MATCH
                    }

                    val photoItems = mutableListOf<WardrobeItem>()

                    // Step 3: Classify each attributed body zone separately
                    zones.upperGarmentCrop?.let { box ->
                        attributor.cropSafe(bmp, box)?.let { crop ->
                            val saved = saveCropAndClassify(
                                crop = crop,
                                zone = BodyZone.UPPER,
                                filePrefix = "upper_${photoTag}",
                                fullLookPath = fullLookPath,
                                matchSource = matchSource,
                                similarity = matchedFace.similarity,
                                ownerConfidence = zones.ownerConfidence,
                                clipClassifier = clipClassifier
                            )
                            crop.recycle()
                            saved?.let { photoItems.add(it) }
                        }
                    }

                    zones.lowerGarmentCrop?.let { box ->
                        attributor.cropSafe(bmp, box)?.let { crop ->
                            val saved = saveCropAndClassify(
                                crop = crop,
                                zone = BodyZone.LOWER,
                                filePrefix = "lower_${photoTag}",
                                fullLookPath = fullLookPath,
                                matchSource = matchSource,
                                similarity = matchedFace.similarity,
                                ownerConfidence = zones.ownerConfidence,
                                clipClassifier = clipClassifier
                            )
                            crop.recycle()
                            saved?.let { photoItems.add(it) }
                        }
                    }

                    zones.shoesCrop?.let { box ->
                        attributor.cropSafe(bmp, box)?.let { crop ->
                            val saved = saveCropAndClassify(
                                crop = crop,
                                zone = BodyZone.SHOES,
                                filePrefix = "shoes_${photoTag}",
                                fullLookPath = fullLookPath,
                                matchSource = matchSource,
                                similarity = matchedFace.similarity,
                                ownerConfidence = zones.ownerConfidence,
                                clipClassifier = clipClassifier
                            )
                            crop.recycle()
                            saved?.let { photoItems.add(it) }
                        }
                    }

                    if (photoItems.isNotEmpty()) {
                        imported.addAll(photoItems)
                        outfitCount += photoItems.size
                        repository.upsertWardrobeItems(photoItems)
                    }
                } finally {
                    bmp.recycle()
                }
            }

            if (faceMatches > 0) {
                repository.saveFaceProfile(
                    faceProfile.copy(matchedPhotosCount = faceProfile.matchedPhotosCount + attributedCount)
                )
            }

            val message = when {
                outfitCount > 0 ->
                    "Verified $attributedCount look(s) of you wearing $outfitCount garment(s) (skipped $rejectedOther group/background)."
                faceMatches > 0 && rejectedOther > 0 ->
                    "Found $faceMatches face match(es), skipped $rejectedOther where another person or background owned the outfit."
                else ->
                    "Scanned ${uris.size} photos with $engineSummary — no new matching looks found."
            }
            onProgress(
                ScanProgress(
                    isScanning = false,
                    scannedCount = uris.size,
                    totalCount = uris.size,
                    faceMatchCount = faceMatches,
                    attributedCount = attributedCount,
                    rejectedOtherPersonCount = rejectedOther,
                    outfitCount = outfitCount,
                    activeEngineLabel = engineSummary,
                    statusMessage = message
                )
            )
            imported
        } finally {
            matcher.close()
            attributor.close()
            clipClassifier.close()
        }
    }

    private suspend fun saveCropAndClassify(
        crop: Bitmap,
        zone: BodyZone,
        filePrefix: String,
        fullLookPath: String?,
        matchSource: MatchSource,
        similarity: Float,
        ownerConfidence: Float,
        clipClassifier: LocalClipOutfitClassifier
    ): WardrobeItem? {
        val outFile = File(repository.mediaDir, "${filePrefix}.jpg")
        saveJpeg(crop, outFile, 88)

        val clipResult = clipClassifier.classifyCrop(crop, zone)
        if (clipResult != null) {
            val spec = clipResult.label
            val color = clipResult.color
            return WardrobeItem(
                name = "${color.name} ${spec.displayLabel}",
                category = spec.category,
                colorName = color.name,
                colorHex = color.hex,
                warmthLevel = spec.warmthLevel,
                rainSafe = spec.rainSafe,
                formality = spec.formality,
                styles = spec.styles,
                description = "CLIP ${(clipResult.confidence * 100).toInt()}% • Verified on you (${(ownerConfidence * 100).toInt()}%)",
                imagePath = outFile.absolutePath,
                attributedFullLookPath = fullLookPath,
                matchSource = matchSource,
                faceSimilarity = similarity,
                ownerConfidence = ownerConfidence,
                isUserInPhoto = true,
                isDemo = false
            )
        }

        // Fallback: ML Kit local labeling + skin-filtered dominant color extraction
        val color = GarmentColorExtractor.extract(crop)
        val labels = runCatching {
            labeler.process(InputImage.fromBitmap(crop, 0)).await()
        }.getOrNull().orEmpty().map { it.text.lowercase() }
        val joined = labels.joinToString(" ")

        val (cat, title, warmth, rainSafe) = when (zone) {
            BodyZone.UPPER -> when {
                joined.contains("coat") || joined.contains("jacket") || joined.contains("outerwear") ->
                    Quad(GarmentCategory.OUTERWEAR, "Jacket", 4, true)
                joined.contains("blazer") || joined.contains("suit") ->
                    Quad(GarmentCategory.OUTERWEAR, "Blazer", 3, false)
                joined.contains("sweater") || joined.contains("hoodie") ->
                    Quad(GarmentCategory.TOP, "Knit / Hoodie", 4, false)
                joined.contains("dress") ->
                    Quad(GarmentCategory.DRESS, "Dress", 2, false)
                else -> Quad(GarmentCategory.TOP, "Top", 2, false)
            }
            BodyZone.LOWER -> when {
                joined.contains("shorts") -> Quad(GarmentCategory.BOTTOM, "Shorts", 1, false)
                joined.contains("skirt") -> Quad(GarmentCategory.BOTTOM, "Skirt", 2, false)
                joined.contains("jeans") || joined.contains("denim") -> Quad(GarmentCategory.BOTTOM, "Jeans", 3, false)
                else -> Quad(GarmentCategory.BOTTOM, "Trousers", 3, false)
            }
            BodyZone.SHOES -> when {
                joined.contains("boot") -> Quad(GarmentCategory.SHOES, "Boots", 4, true)
                joined.contains("sandal") -> Quad(GarmentCategory.SHOES, "Sandals", 1, false)
                else -> Quad(GarmentCategory.SHOES, "Sneakers", 2, true)
            }
        }

        return WardrobeItem(
            name = "${color.name} $title",
            category = cat,
            colorName = color.name,
            colorHex = color.hex,
            warmthLevel = warmth,
            rainSafe = rainSafe,
            formality = 2,
            styles = listOf(StyleVibe.CASUAL, StyleVibe.MINIMAL),
            description = "On-device crop verified on you (${(ownerConfidence * 100).toInt()}%)",
            imagePath = outFile.absolutePath,
            attributedFullLookPath = fullLookPath,
            matchSource = matchSource,
            faceSimilarity = similarity,
            ownerConfidence = ownerConfidence,
            isUserInPhoto = true,
            isDemo = false
        )
    }

    private fun saveJpeg(bitmap: Bitmap, dest: File, quality: Int) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    private fun queryRecentPhotoUris(limit: Int): List<Uri> {
        val result = mutableListOf<Uri>()
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getLong(idCol)
                    result.add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id))
                }
            }
        }
        return result
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
