package nl.nvict.auth.desktop

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.awt.GraphicsEnvironment
import java.awt.Robot
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** QR-codes maken en lezen (uit een afbeelding, van het klembord of van het scherm), in het programma zelf (ZXing). */
object Qr {

    /** QR-code van [text], zwart op wit. */
    fun encode(text: String, size: Int = 480): BufferedImage {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until size) {
            for (x in 0 until size) image.setRGB(x, y, if (matrix.get(x, y)) 0x000000 else 0xFFFFFF)
        }
        return image
    }

    /** Inhoud van de QR-code in [image], of null als er geen te lezen is. */
    fun decode(image: BufferedImage): String? {
        val width = image.width
        val height = image.height
        if (width < 20 || height < 20) return null
        val pixels = image.getRGB(0, 0, width, height, null, 0, width)
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.TRY_HARDER to true
        )
        // Eerst gewoon, daarna met omgekeerde kleuren (lichte code op een donkere achtergrond)
        for (candidate in listOf(source, source.invert())) {
            try {
                return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(candidate)), hints).text
            } catch (e: Exception) {
                // Volgende poging
            }
        }
        return null
    }

    fun decodeFile(file: File): String? = try {
        ImageIO.read(file)?.let { decode(it) }
    } catch (e: Exception) {
        null
    }

    /** Afbeelding op het klembord (bijvoorbeeld na Windows-toets + Shift + S), of null. */
    fun clipboardImage(): BufferedImage? = try {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        if (!clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)) null
        else {
            val image = clipboard.getData(DataFlavor.imageFlavor) as java.awt.Image
            toBuffered(image)
        }
    } catch (e: Exception) {
        null
    }

    /** Tekst op het klembord, of null. */
    fun clipboardText(): String? = try {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) clipboard.getData(DataFlavor.stringFlavor) as String else null
    } catch (e: Exception) {
        null
    }

    /** Zoekt een QR-code op alle beeldschermen (het venster van NVict Auth hoort dan geminimaliseerd te zijn). */
    fun decodeScreens(): String? {
        return try {
            val robot = Robot()
            for (device in GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices) {
                val bounds = device.defaultConfiguration.bounds
                // Eerst op de echte schermresolutie (bij een vergroot scherm is de gewone opname verkleind)
                val sharp = runCatching {
                    robot.createMultiResolutionScreenCapture(bounds).resolutionVariants.lastOrNull()?.let { toBuffered(it) }
                }.getOrNull()
                sharp?.let { image -> decode(image)?.let { return it } }
                decode(robot.createScreenCapture(bounds))?.let { return it }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun toBuffered(image: java.awt.Image): BufferedImage =
        if (image is BufferedImage) image
        else BufferedImage(image.getWidth(null), image.getHeight(null), BufferedImage.TYPE_INT_RGB).also {
            val g = it.createGraphics()
            g.drawImage(image, 0, 0, null)
            g.dispose()
        }
}
