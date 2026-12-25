package com.fitcast.app.scanner

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class AttributionStatus {
    POSE_VERIFIED,
    FACE_ANCHORED,
    REJECTED_OTHER_PERSON_WEARS_OUTFIT,
    REJECTED_FACE_TOO_SMALL,
    REJECTED_TORSO_OUT_OF_FRAME
}

data class SimpleBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    fun area(): Int = width * height
    fun toRect(): Rect = Rect(left, top, right, bottom)
}

data class PersonOutfitZones(
    val status: AttributionStatus,
    val ownerConfidence: Float,
    val fullLookCrop: SimpleBox?,
    val upperGarmentCrop: SimpleBox?,
    val lowerGarmentCrop: SimpleBox?,
    val shoesCrop: SimpleBox?
) {
    val isAccepted: Boolean
        get() = status == AttributionStatus.POSE_VERIFIED || status == AttributionStatus.FACE_ANCHORED
}

/**
 * Verifies that the recognized user face is ACTUALLY the person wearing the outfit being analyzed,
 * rejecting group/background photos where another person owns the foreground body, and extracting
 * anatomically anchored garment crops exclusively from the matched user's body.
 */
class PersonOutfitAttributor {

    private val poseDetector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
            .build()
    )

    suspend fun attributeOutfitToUser(
        bitmap: Bitmap,
        matchedFaceBox: Rect,
        otherFaceBoxes: List<Rect>,
        requireStrictAttribution: Boolean = true
    ): PersonOutfitZones {
        val w = bitmap.width
        val h = bitmap.height
        val target = matchedFaceBox.toSimpleBox()
        val others = otherFaceBoxes.map { it.toSimpleBox() }

        // Guard 1: Reject tiny background faces (unlikely to be the main outfit subject)
        if (target.height < (h * 0.055f).toInt()) {
            return PersonOutfitZones(AttributionStatus.REJECTED_FACE_TOO_SMALL, 0.1f, null, null, null, null)
        }

        // Guard 2: Run ML Kit Pose Detection (100% local, 33 body landmarks)
        val pose = runCatching {
            poseDetector.process(InputImage.fromBitmap(bitmap, 0)).await()
        }.getOrNull()

        if (pose != null && pose.allPoseLandmarks.isNotEmpty()) {
            val headPts = listOf(
                PoseLandmark.NOSE,
                PoseLandmark.LEFT_EYE,
                PoseLandmark.RIGHT_EYE,
                PoseLandmark.LEFT_EAR,
                PoseLandmark.RIGHT_EAR
            ).mapNotNull { pose.getPoseLandmark(it) }
                .filter { it.inFrameLikelihood >= 0.45f }

            if (headPts.isNotEmpty()) {
                val headX = headPts.map { it.position.x }.average().toFloat()
                val headY = headPts.map { it.position.y }.average().toFloat()

                val ownership = evaluatePoseOwnership(
                    headX = headX,
                    headY = headY,
                    targetFace = target,
                    otherFaces = others
                )

                if (ownership == OwnershipCheck.OTHER_PERSON) {
                    return PersonOutfitZones(
                        status = AttributionStatus.REJECTED_OTHER_PERSON_WEARS_OUTFIT,
                        ownerConfidence = 0.08f,
                        fullLookCrop = null,
                        upperGarmentCrop = null,
                        lowerGarmentCrop = null,
                        shoesCrop = null
                    )
                }

                if (ownership == OwnershipCheck.USER_OWNS_POSE) {
                    val ls = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER)?.takeIf { it.inFrameLikelihood >= 0.45f }
                    val rs = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER)?.takeIf { it.inFrameLikelihood >= 0.45f }
                    val lh = pose.getPoseLandmark(PoseLandmark.LEFT_HIP)?.takeIf { it.inFrameLikelihood >= 0.40f }
                    val rh = pose.getPoseLandmark(PoseLandmark.RIGHT_HIP)?.takeIf { it.inFrameLikelihood >= 0.40f }
                    val lk = pose.getPoseLandmark(PoseLandmark.LEFT_KNEE)?.takeIf { it.inFrameLikelihood >= 0.38f }
                    val rk = pose.getPoseLandmark(PoseLandmark.RIGHT_KNEE)?.takeIf { it.inFrameLikelihood >= 0.38f }
                    val la = pose.getPoseLandmark(PoseLandmark.LEFT_ANKLE)?.takeIf { it.inFrameLikelihood >= 0.38f }
                    val ra = pose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE)?.takeIf { it.inFrameLikelihood >= 0.38f }
                    val lHeel = pose.getPoseLandmark(PoseLandmark.LEFT_HEEL)?.takeIf { it.inFrameLikelihood >= 0.35f }
                    val rHeel = pose.getPoseLandmark(PoseLandmark.RIGHT_HEEL)?.takeIf { it.inFrameLikelihood >= 0.35f }

                    val shoulderXs = listOfNotNull(ls?.position?.x, rs?.position?.x)
                    val shoulderYs = listOfNotNull(ls?.position?.y, rs?.position?.y)
                    val hipXs = listOfNotNull(lh?.position?.x, rh?.position?.x)
                    val hipYs = listOfNotNull(lh?.position?.y, rh?.position?.y)
                    val kneeYs = listOfNotNull(lk?.position?.y, rk?.position?.y)
                    val ankleYs = listOfNotNull(la?.position?.y, ra?.position?.y)
                    val footBottomYs = listOfNotNull(lHeel?.position?.y, rHeel?.position?.y, la?.position?.y, ra?.position?.y)

                    if (shoulderYs.isNotEmpty()) {
                        val shoulderTop = shoulderYs.minOrNull()!!
                        val shoulderLeft = shoulderXs.minOrNull() ?: (target.centerX - target.width * 1.1f)
                        val shoulderRight = shoulderXs.maxOrNull() ?: (target.centerX + target.width * 1.1f)
                        val shoulderSpan = max(shoulderRight - shoulderLeft, target.width * 1.6f)
                        val padX = shoulderSpan * 0.32f

                        val torsoBottom = hipYs.maxOrNull()
                            ?: min(h.toFloat(), shoulderTop + shoulderSpan * 1.35f)

                        val rawUpper = SimpleBox(
                            left = (shoulderLeft - padX).toInt(),
                            top = (shoulderTop - target.height * 0.14f).toInt(),
                            right = (shoulderRight + padX).toInt(),
                            bottom = (torsoBottom + shoulderSpan * 0.12f).toInt()
                        )
                        val upperBox = clampBoxAwayFromOtherFaces(rawUpper, target, others, w, h)

                        val lowerBottom = ankleYs.maxOrNull()
                            ?: kneeYs.maxOrNull()?.let { min(h.toFloat(), it + shoulderSpan * 0.9f) }
                        val lowerBox = if (hipYs.isNotEmpty() && lowerBottom != null && (lowerBottom - hipYs.minOrNull()!!) > target.height * 0.7f) {
                            val hipLeft = hipXs.minOrNull() ?: shoulderLeft
                            val hipRight = hipXs.maxOrNull() ?: shoulderRight
                            val rawLower = SimpleBox(
                                left = (min(hipLeft, shoulderLeft) - padX * 0.65f).toInt(),
                                top = (hipYs.minOrNull()!! - target.height * 0.08f).toInt(),
                                right = (max(hipRight, shoulderRight) + padX * 0.65f).toInt(),
                                bottom = (lowerBottom + target.height * 0.12f).toInt()
                            )
                            clampBoxAwayFromOtherFaces(rawLower, target, others, w, h)
                        } else null

                        val shoesBox = if (ankleYs.isNotEmpty() && footBottomYs.isNotEmpty()) {
                            val footTop = ankleYs.minOrNull()!! - target.height * 0.18f
                            val footBot = footBottomYs.maxOrNull()!! + target.height * 0.25f
                            val footXs = listOfNotNull(la?.position?.x, ra?.position?.x, lHeel?.position?.x, rHeel?.position?.x)
                            val fLeft = (footXs.minOrNull() ?: shoulderLeft) - target.width * 0.45f
                            val fRight = (footXs.maxOrNull() ?: shoulderRight) + target.width * 0.45f
                            clampBoxAwayFromOtherFaces(
                                SimpleBox(fLeft.toInt(), footTop.toInt(), fRight.toInt(), footBot.toInt()),
                                target, others, w, h
                            ).takeIf { it.width >= 48 && it.height >= 40 }
                        } else null

                        val bodyBottom = footBottomYs.maxOrNull() ?: lowerBottom ?: torsoBottom
                        val bodyLeft = min(upperBox.left, lowerBox?.left ?: upperBox.left) - (shoulderSpan * 0.18f).toInt()
                        val bodyRight = max(upperBox.right, lowerBox?.right ?: upperBox.right) + (shoulderSpan * 0.18f).toInt()
                        val fullBox = clampBoxAwayFromOtherFaces(
                            SimpleBox(
                                left = bodyLeft,
                                top = (target.top - target.height * 0.55f).toInt(),
                                right = bodyRight,
                                bottom = (bodyBottom + target.height * 0.28f).toInt()
                            ),
                            target, others, w, h
                        )

                        return PersonOutfitZones(
                            status = AttributionStatus.POSE_VERIFIED,
                            ownerConfidence = 0.94f,
                            fullLookCrop = fullBox.takeIf { it.height >= 120 && it.width >= 90 },
                            upperGarmentCrop = upperBox.takeIf { it.height >= 80 && it.width >= 80 },
                            lowerGarmentCrop = lowerBox?.takeIf { it.height >= 90 && it.width >= 70 },
                            shoesCrop = shoesBox
                        )
                    }
                }
            }
        }

        // Guard 3: Fallback when Pose skeleton wasn't detected (e.g. tight mirror selfie)
        val anchorResult = computeFaceAnchoredFallback(target, others, w, h, requireStrictAttribution)
        return anchorResult
    }

    fun cropSafe(src: Bitmap, box: SimpleBox?): Bitmap? {
        if (box == null) return null
        val left = box.left.coerceIn(0, src.width - 1)
        val top = box.top.coerceIn(0, src.height - 1)
        val right = box.right.coerceIn(left + 1, src.width)
        val bottom = box.bottom.coerceIn(top + 1, src.height)
        val cw = right - left
        val ch = bottom - top
        if (cw < 32 || ch < 32) return null
        return runCatching { Bitmap.createBitmap(src, left, top, cw, ch) }.getOrNull()
    }

    fun close() {
        runCatching { poseDetector.close() }
    }

    private fun Rect.toSimpleBox() = SimpleBox(left, top, right, bottom)

    enum class OwnershipCheck { USER_OWNS_POSE, OTHER_PERSON, AMBIGUOUS }

    companion object {
        fun evaluatePoseOwnership(
            headX: Float,
            headY: Float,
            targetFace: SimpleBox,
            otherFaces: List<SimpleBox>
        ): OwnershipCheck {
            val targetDist = hypot(headX - targetFace.centerX, headY - targetFace.centerY)
            val tolerance = max(targetFace.width, targetFace.height) * 0.95f
            val bestOtherDist = otherFaces.minOfOrNull {
                hypot(headX - it.centerX, headY - it.centerY)
            } ?: Float.MAX_VALUE

            // If another person's face sits substantially closer to the detected body skeleton, reject!
            if (bestOtherDist < targetDist * 0.8f && bestOtherDist < tolerance * 1.4f) {
                return OwnershipCheck.OTHER_PERSON
            }
            if (targetDist <= tolerance && targetDist <= bestOtherDist) {
                return OwnershipCheck.USER_OWNS_POSE
            }
            return if (bestOtherDist < targetDist) OwnershipCheck.OTHER_PERSON else OwnershipCheck.AMBIGUOUS
        }

        fun computeFaceAnchoredFallback(
            target: SimpleBox,
            others: List<SimpleBox>,
            imgW: Int,
            imgH: Int,
            requireStrictAttribution: Boolean
        ): PersonOutfitZones {
            // In strict mode on a multi-face photo, reject if another person has a clearly larger face
            if (requireStrictAttribution && others.any { it.area() > target.area() * 1.35f }) {
                return PersonOutfitZones(
                    status = AttributionStatus.REJECTED_OTHER_PERSON_WEARS_OUTFIT,
                    ownerConfidence = 0.25f,
                    fullLookCrop = null,
                    upperGarmentCrop = null,
                    lowerGarmentCrop = null,
                    shoesCrop = null
                )
            }

            val torsoTop = target.bottom + (target.height * 0.14f).toInt()
            if (torsoTop >= (imgH * 0.88f).toInt()) {
                return PersonOutfitZones(
                    status = AttributionStatus.REJECTED_TORSO_OUT_OF_FRAME,
                    ownerConfidence = 0.2f,
                    fullLookCrop = null,
                    upperGarmentCrop = null,
                    lowerGarmentCrop = null,
                    shoesCrop = null
                )
            }

            val halfW = (target.width * 1.35f).toInt()
            val rawUpper = SimpleBox(
                left = target.centerX.toInt() - halfW,
                top = torsoTop,
                right = target.centerX.toInt() + halfW,
                bottom = min(imgH, target.bottom + (target.height * 2.9f).toInt())
            )
            val upper = clampBoxAwayFromOtherFaces(rawUpper, target, others, imgW, imgH)
            val full = clampBoxAwayFromOtherFaces(
                SimpleBox(
                    left = upper.left - (target.width * 0.18f).toInt(),
                    top = max(0, target.top - (target.height * 0.45f).toInt()),
                    right = upper.right + (target.width * 0.18f).toInt(),
                    bottom = min(imgH, target.bottom + (target.height * 4.8f).toInt())
                ),
                target, others, imgW, imgH
            )

            return PersonOutfitZones(
                status = AttributionStatus.FACE_ANCHORED,
                ownerConfidence = if (others.isEmpty()) 0.84f else 0.68f,
                fullLookCrop = full.takeIf { it.height >= 120 && it.width >= 90 },
                upperGarmentCrop = upper.takeIf { it.height >= 80 && it.width >= 80 },
                lowerGarmentCrop = null,
                shoesCrop = null
            )
        }

        /**
         * Horizontally clamps a garment crop box so it never crosses the midpoint toward
         * an adjacent non-user person standing beside the user.
         */
        fun clampBoxAwayFromOtherFaces(
            box: SimpleBox,
            targetFace: SimpleBox,
            otherFaces: List<SimpleBox>,
            imgW: Int,
            imgH: Int
        ): SimpleBox {
            var left = box.left.coerceIn(0, imgW - 1)
            var right = box.right.coerceIn(left + 1, imgW)
            val top = box.top.coerceIn(0, imgH - 1)
            val bottom = box.bottom.coerceIn(top + 1, imgH)

            for (other in otherFaces) {
                // Only guard against faces roughly in the same vertical band (not far background)
                if (other.height < targetFace.height * 0.45f) continue
                val midX = ((targetFace.centerX + other.centerX) / 2f).toInt()
                if (other.centerX < targetFace.centerX) {
                    left = max(left, midX)
                } else if (other.centerX > targetFace.centerX) {
                    right = min(right, midX)
                }
            }
            return SimpleBox(left, top, max(left + 1, right), bottom)
        }
    }
}
