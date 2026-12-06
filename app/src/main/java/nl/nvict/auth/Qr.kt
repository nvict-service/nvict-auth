package nl.nvict.auth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

/** QR-codes maken en uit een afbeelding lezen, in de app zelf (ZXing). */
object Qr {

    /** QR-code van [text] als afbeelding van [size] × [size] punten, zwart op wit. */
    fun encode(text: String, size: Int = 720): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) pixels[y * size + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /** Inhoud van de QR-code in een afbeelding (foto of schermafbeelding), of null als er geen te lezen is. */
    fun decode(context: Context, uri: Uri): String? {
        val bitmap = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                // Grote foto's verkleinen: sneller en de code blijft goed leesbaar
                val largest = maxOf(info.size.width, info.size.height)
                if (largest > MAX_SIDE) {
                    val scale = MAX_SIDE.toFloat() / largest
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
            }
        } catch (e: Exception) {
            return null
        }
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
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

    private const val MAX_SIDE = 1600
}
