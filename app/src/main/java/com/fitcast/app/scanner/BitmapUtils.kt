package com.fitcast.app.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapUtils {

    fun loadBitmap(context: Context, pathOrUri: String, maxDimension: Int = 1024): Bitmap? {
        return runCatching {
            val isContent = pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (isContent) {
                context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use {
                    BitmapFactory.decodeStream(it, null, boundsOpts)
                }
            } else {
                BitmapFactory.decodeFile(pathOrUri, boundsOpts)
            }

            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (largest / sampleSize > maxDimension * 1.5f) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val raw = if (isContent) {
                context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                }
            } else {
                BitmapFactory.decodeFile(pathOrUri, decodeOpts)
            } ?: return null

            val rotation = readExifRotation(context, pathOrUri, isContent)
            val rotated = if (rotation != 0f) {
                val m = Matrix().apply { postRotate(rotation) }
                val res = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                if (res != raw) raw.recycle()
                res
            } else raw

            val scale = maxDimension.toFloat() / max(rotated.width, rotated.height).toFloat()
            if (scale < 1f) {
                val scaled = Bitmap.createScaledBitmap(
                    rotated,
                    (rotated.width * scale).roundToInt().coerceAtLeast(1),
                    (rotated.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
                if (scaled != rotated) rotated.recycle()
                scaled
            } else {
                rotated
            }
        }.getOrNull()
    }

    private fun readExifRotation(context: Context, pathOrUri: String, isContent: Boolean): Float {
        return runCatching {
            val exif = if (isContent) {
                context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use {
                    ExifInterface(it)
                }
            } else {
                ExifInterface(pathOrUri)
            } ?: return 0f
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
    }

    fun copyUriToInternalFile(
        context: Context,
        uri: Uri,
        destFile: File,
        maxDimension: Int = 1024,
        jpegQuality: Int = 88
    ): File? {
        val bmp = loadBitmap(context, uri.toString(), maxDimension) ?: return null
        destFile.parentFile?.mkdirs()
        return runCatching {
            FileOutputStream(destFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            }
            bmp.recycle()
            destFile
        }.getOrNull()
    }

    fun encodeJpegBase64(bitmap: Bitmap, maxDimension: Int = 768, quality: Int = 82): String {
        val scaled = if (max(bitmap.width, bitmap.height) > maxDimension) {
            val ratio = maxDimension.toFloat() / max(bitmap.width, bitmap.height).toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    fun fileToBase64(context: Context, pathOrUri: String, maxDimension: Int = 768): String? {
        val bmp = loadBitmap(context, pathOrUri, maxDimension) ?: return null
        return try {
            encodeJpegBase64(bmp, maxDimension)
        } finally {
            bmp.recycle()
        }
    }

    fun saveBitmapPng(bitmap: Bitmap, outFile: File): File {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 94, out)
        }
        return outFile
    }
}
