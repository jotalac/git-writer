package dev.jotalac.core.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

internal actual fun imageLongestSide(bytes: ByteArray): Int? = runCatching {
    // reads only the header, without decoding the pixels
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth > 0 && options.outHeight > 0) max(options.outWidth, options.outHeight) else null
}.getOrNull()

internal actual fun resizeImage(bytes: ByteArray, format: ShrinkableImageFormat, longestSide: Int): ByteArray? =
    runCatching {
        // ImageDecoder applies the EXIF rotation and decodes straight to the smaller size, so it doesn't
        // need the memory of the full image
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val scale = longestSide.toFloat() / max(info.size.width, info.size.height)
            decoder.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1),
            )
            // a hardware bitmap can't be compressed
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            val compressFormat = when (format) {
                ShrinkableImageFormat.PNG -> Bitmap.CompressFormat.PNG
                ShrinkableImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
                ShrinkableImageFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
            ByteArrayOutputStream().use { out ->
                bitmap.compress(compressFormat, 90, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()
