package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

object ImageUtils {
    const val MAX_PERSON_BASE64_CHARS = 30_000
    const val MAX_SNAPSHOT_BASE64_CHARS = 20_000
    private const val LOCAL_PORTRAIT_DIM = 512

    private val decodedBitmapCache = object : LruCache<String, Bitmap>(32) {}

    fun peekCachedBitmap(cacheKey: String): Bitmap? =
        decodedBitmapCache.get(cacheKey)?.takeUnless { it.isRecycled }

    fun decodeBase64Bitmap(cacheKey: String, base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        peekCachedBitmap(cacheKey)?.let { return it }
        return runCatching {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { bmp ->
                decodedBitmapCache.put(cacheKey, bmp)
            }
        }.getOrNull()
    }

    suspend fun decodeBase64BitmapAsync(cacheKey: String, base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        peekCachedBitmap(cacheKey)?.let { return it }
        return withContext(Dispatchers.Default) {
            decodeBase64Bitmap(cacheKey, base64)
        }
    }

    suspend fun loadBitmapFromUri(context: Context, uri: Uri, maxDim: Int = 768): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val largest = maxOf(info.size.width, info.size.height)
                        if (largest > maxDim) {
                            val scale = maxDim.toFloat() / largest.toFloat()
                            decoder.setTargetSize(
                                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                                (info.size.height * scale).roundToInt().coerceAtLeast(1),
                            )
                        }
                    }
                } else {
                    decodeSampledFromStream(context, uri, maxDim)
                } ?: return@withContext null

                val oriented = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                    applyExifOrientation(context, uri, raw)
                } else {
                    raw
                }
                scaleDown(oriented, maxDim)
            }.getOrNull()
        }

    suspend fun loadBitmapFromFile(file: File, rotationDegrees: Int = 0, mirrorHorizontal: Boolean = false, maxDim: Int = 768): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val largest = maxOf(bounds.outWidth, bounds.outHeight)
                val sampleSize = computeInSampleSize(largest, maxDim)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@withContext null

                val exifRotation = readExifRotation(file.absolutePath)
                val totalRotation = if (exifRotation != 0) exifRotation else rotationDegrees
                val transformed = transformBitmap(decoded, totalRotation, mirrorHorizontal)
                scaleDown(transformed, maxDim)
            }.getOrNull()
        }

    fun cropCenterSquare(bitmap: Bitmap): Bitmap {
        val side = min(bitmap.width, bitmap.height)
        val x = (bitmap.width - side) / 2
        val y = (bitmap.height - side) / 2
        return Bitmap.createBitmap(bitmap, x, y, side, side)
    }

    fun scaleDown(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / largest.toFloat()
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    fun encodeCompactThumbnail(bitmap: Bitmap, maxBase64Chars: Int, startDim: Int = 224): String {
        val square = cropCenterSquare(bitmap)
        var dim = min(startDim, square.width)
        val qualities = intArrayOf(68, 56, 44, 34, 24)
        while (dim >= 96) {
            val scaled = if (square.width != dim) {
                Bitmap.createScaledBitmap(square, dim, dim, true)
            } else {
                square
            }
            for (q in qualities) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (encoded.length <= maxBase64Chars) {
                    return encoded
                }
            }
            dim = (dim * 0.78f).roundToInt()
        }
        val tiny = Bitmap.createScaledBitmap(square, 80, 80, true)
        val out = ByteArrayOutputStream()
        tiny.compress(Bitmap.CompressFormat.JPEG, 22, out)
        val fallback = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return if (fallback.length <= maxBase64Chars) fallback else ""
    }

    fun getLocalPortraitFile(context: Context, userId: String, personId: String): File {
        val dir = File(File(context.filesDir, "portraits"), userId)
        return File(dir, "$personId.jpg")
    }

    suspend fun saveLocalPortrait(context: Context, userId: String, personId: String, bitmap: Bitmap): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val square = cropCenterSquare(bitmap)
                val sized = scaleDown(square, LOCAL_PORTRAIT_DIM)
                val file = getLocalPortraitFile(context, userId, personId)
                file.parentFile?.let { parent -> if (!parent.exists()) parent.mkdirs() }
                FileOutputStream(file).use { stream ->
                    sized.compress(Bitmap.CompressFormat.JPEG, 86, stream)
                }
                decodedBitmapCache.put("person_$personId", sized)
                file
            }.getOrNull()
        }

    suspend fun deleteLocalPortrait(context: Context, userId: String, personId: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = getLocalPortraitFile(context, userId, personId)
                if (file.exists()) file.delete()
                decodedBitmapCache.remove("person_$personId")
            }
        }
    }

    suspend fun loadReferenceBitmapForAi(
        context: Context,
        userId: String,
        personId: String,
        fallbackBase64: String?,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val file = getLocalPortraitFile(context, userId, personId)
        if (file.exists()) {
            val local = runCatching {
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }.getOrNull()
            if (local != null) return@withContext scaleDown(local, 320)
        }
        decodeBase64Bitmap("person_$personId", fallbackBase64)?.let { scaleDown(it, 320) }
    }

    private fun decodeSampledFromStream(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        if (largest <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(largest, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> transformBitmap(bitmap, 90, false)
            ExifInterface.ORIENTATION_ROTATE_180 -> transformBitmap(bitmap, 180, false)
            ExifInterface.ORIENTATION_ROTATE_270 -> transformBitmap(bitmap, 270, false)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transformBitmap(bitmap, 0, true)
            else -> bitmap
        }
    }

    private fun readExifRotation(path: String): Int = runCatching {
        when (
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    private fun transformBitmap(bitmap: Bitmap, rotationDegrees: Int, mirrorHorizontal: Boolean): Bitmap {
        if (rotationDegrees == 0 && !mirrorHorizontal) return bitmap
        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
            if (mirrorHorizontal) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun computeInSampleSize(largest: Int, reqMax: Int): Int {
        var sample = 1
        while (largest / (sample * 2) >= reqMax) {
            sample *= 2
        }
        return sample
    }
}
