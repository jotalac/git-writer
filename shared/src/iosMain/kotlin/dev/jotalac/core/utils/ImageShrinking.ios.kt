package dev.jotalac.core.utils

import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.max
import kotlin.math.roundToInt

// the same as ImageShrinking.jvm.kt - both use skia

internal actual fun imageLongestSide(bytes: ByteArray): Int? = runCatching {
    val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
    try {
        max(codec.width, codec.height)
    } finally {
        codec.close()
    }
}.getOrNull()

internal actual fun resizeImage(bytes: ByteArray, format: ShrinkableImageFormat, longestSide: Int): ByteArray? =
    runCatching {
        val image = Image.makeFromEncoded(bytes)
        try {
            val scale = longestSide.toFloat() / max(image.width, image.height)
            val width = (image.width * scale).roundToInt().coerceAtLeast(1)
            val height = (image.height * scale).roundToInt().coerceAtLeast(1)
            val surface = Surface.makeRasterN32Premul(width, height)
            try {
                surface.canvas.drawImageRect(
                    image,
                    Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                    Rect.makeWH(width.toFloat(), height.toFloat()),
                    FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                    null,
                    true,
                )
                val skiaFormat = when (format) {
                    ShrinkableImageFormat.PNG -> EncodedImageFormat.PNG
                    ShrinkableImageFormat.JPEG -> EncodedImageFormat.JPEG
                    ShrinkableImageFormat.WEBP -> EncodedImageFormat.WEBP
                }
                val snapshot = surface.makeImageSnapshot()
                try {
                    snapshot.encodeToData(skiaFormat, 90)?.bytes
                } finally {
                    snapshot.close()
                }
            } finally {
                surface.close()
            }
        } finally {
            image.close()
        }
    }.getOrNull()
