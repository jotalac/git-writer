package dev.jotalac.core.utils

import kotlin.math.min
import kotlin.math.sqrt

// max 4k image size (longest side)
const val MAX_IMAGE_SIDE = 3840

// max 10MB image file
const val MAX_IMAGE_BYTES = 10 * 1024 * 1024

private const val MAX_SHRINK_ATTEMPTS = 4

/** Image formats that can be saved again in the same format. */
enum class ShrinkableImageFormat { PNG, JPEG, WEBP }

// shrinks image when it is over the specified max side px, or the byte size is bigger
fun shrinkImage(bytes: ByteArray, maxSide: Int = MAX_IMAGE_SIDE, maxBytes: Int = MAX_IMAGE_BYTES): ByteArray {
    val format = when (bytes.detectImageExtension()) {
        ".png" -> ShrinkableImageFormat.PNG
        ".jpg" -> ShrinkableImageFormat.JPEG
        ".webp" -> ShrinkableImageFormat.WEBP
        else -> return bytes
    }
    val longestSide = imageLongestSide(bytes) ?: return bytes
    if (longestSide <= maxSide && bytes.size <= maxBytes) return bytes

    var targetSide = min(longestSide, maxSide)
    var result = bytes
    repeat(MAX_SHRINK_ATTEMPTS) {
        result = resizeImage(bytes, format, targetSide) ?: return bytes
        if (result.size <= maxBytes) return result
        // the file size grows with the pixel count, so both sides shrink by the square root
        targetSide = (targetSide * sqrt(maxBytes.toDouble() / result.size) * 0.9).toInt().coerceAtLeast(1)
    }
    return result
}

/** The longest side of the image in px, or null when the bytes can't be read as an image. */
internal expect fun imageLongestSide(bytes: ByteArray): Int?

/**
 * The image scaled so its longest side is [longestSide] px
 * and encoded again as [format]. Null when it can't be decoded or encoded.
 */
internal expect fun resizeImage(bytes: ByteArray, format: ShrinkableImageFormat, longestSide: Int): ByteArray?
