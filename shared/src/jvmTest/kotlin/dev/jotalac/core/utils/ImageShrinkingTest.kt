package dev.jotalac.core.utils

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ImageShrinkingTest {

    /** An image whose left half is transparent and right half is noise, so it doesn't compress well. */
    private fun makeImage(width: Int, height: Int, format: EncodedImageFormat): ByteArray {
        val surface = Surface.makeRasterN32Premul(width, height)
        val random = Random(1)
        val paint = Paint()
        for (x in width / 2 until width step 4) {
            for (y in 0 until height step 4) {
                paint.color = Color.makeRGB(random.nextInt(256), random.nextInt(256), random.nextInt(256))
                surface.canvas.drawRect(Rect.makeXYWH(x.toFloat(), y.toFloat(), 4f, 4f), paint)
            }
        }
        return surface.makeImageSnapshot().encodeToData(format, 95)!!.bytes
    }

    private fun decode(bytes: ByteArray): Bitmap = Bitmap.makeFromImage(Image.makeFromEncoded(bytes))

    /** Puts an EXIF block with the given orientation right after the JPEG start marker. */
    private fun ByteArray.withExifOrientation(orientation: Int): ByteArray {
        val tiff = byteArrayOf(
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8, // big endian header, first IFD at 8
            0, 1, // one entry
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, // orientation, SHORT, count 1
            0, 0, 0, 0, // no next IFD
        )
        val payload = "Exif".encodeToByteArray() + byteArrayOf(0, 0) + tiff
        val length = payload.size + 2
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + payload
        return copyOfRange(0, 2) + app1 + copyOfRange(2, size)
    }

    @Test
    fun `bytes that are not an image come back unchanged`() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        assertSame(bytes, shrinkImage(bytes))
    }

    @Test
    fun `an image under both limits comes back unchanged`() {
        val bytes = makeImage(200, 100, EncodedImageFormat.PNG)
        assertSame(bytes, shrinkImage(bytes, maxSide = 200))
    }

    @Test
    fun `a too wide PNG is scaled down and keeps its transparency`() {
        val bytes = makeImage(800, 400, EncodedImageFormat.PNG)

        val shrunk = shrinkImage(bytes, maxSide = 200)

        assertEquals(".png", shrunk.detectImageExtension())
        val bitmap = decode(shrunk)
        assertEquals(200, bitmap.width)
        assertEquals(100, bitmap.height)
        assertEquals(0, Color.getA(bitmap.getColor(10, 50)))
        assertEquals(255, Color.getA(bitmap.getColor(190, 50)))
    }

    @Test
    fun `a too large JPEG is scaled down until it fits the size limit`() {
        val bytes = makeImage(1000, 1000, EncodedImageFormat.JPEG)
        val maxBytes = bytes.size / 4

        val shrunk = shrinkImage(bytes, maxBytes = maxBytes)

        assertEquals(".jpg", shrunk.detectImageExtension())
        assertTrue(shrunk.size <= maxBytes, "${shrunk.size} > $maxBytes")
        assertTrue(decode(shrunk).width < 1000)
    }

    @Test
    fun `a rotated phone photo stays upright`() {
        // stored as landscape, the EXIF orientation 6 says it is shown rotated to portrait
        val bytes = makeImage(400, 200, EncodedImageFormat.JPEG).withExifOrientation(6)

        val bitmap = decode(shrinkImage(bytes, maxSide = 100))

        assertEquals(50, bitmap.width)
        assertEquals(100, bitmap.height)
    }
}
