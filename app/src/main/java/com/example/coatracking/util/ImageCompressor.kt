package com.example.coatracking.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

/**
 * Kompres foto JPEG hingga ukuran file ≤ [maxBytes] (default 500 KB).
 *
 * Strategi:
 *  1) Decode dengan inSampleSize untuk turunkan resolusi sampai sisi terpanjang ≤ [maxDimension].
 *  2) Re-encode JPEG dengan turunkan quality bertahap (90 → 50) hingga lolos batas ukuran.
 *  3) Bila masih > limit pada quality 50, downscale 0.85x dan ulangi.
 *  4) Hasil ditulis ulang ke [file] yang sama (in-place), juga membenahi orientasi EXIF
 *     supaya foto tidak miring saat ditampilkan di server.
 */
object ImageCompressor {

    private const val DEFAULT_MAX_BYTES = 500 * 1024
    private const val DEFAULT_MAX_DIMENSION = 1600
    private const val MIN_QUALITY = 50
    private const val START_QUALITY = 90

    fun compressInPlace(
        file: File,
        maxBytes: Int = DEFAULT_MAX_BYTES,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
    ): File {
        if (!file.exists() || file.length() == 0L) return file
        // Sudah cukup kecil → skip
        if (file.length() <= maxBytes) return file

        val rotation = readExifRotation(file)
        var bitmap = decodeSampled(file, maxDimension) ?: return file
        if (rotation != 0) bitmap = rotate(bitmap, rotation)

        try {
            var quality = START_QUALITY
            while (true) {
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.flush()
                }
                if (file.length() <= maxBytes) return file
                if (quality > MIN_QUALITY) {
                    quality -= 10
                    continue
                }
                // Quality sudah minimal: downscale 0.85x lalu mulai ulang dari quality awal.
                val newW = (bitmap.width * 0.85f).toInt().coerceAtLeast(320)
                val newH = (bitmap.height * 0.85f).toInt().coerceAtLeast(320)
                if (newW == bitmap.width && newH == bitmap.height) return file
                val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
                quality = START_QUALITY
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeSampled(file: File, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val (w, h) = bounds.outWidth to bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (w / sample > maxDim || h / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun readExifRotation(file: File): Int = try {
        val exif = ExifInterface(file.absolutePath)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90  -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) { 0 }

    private fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }
}
