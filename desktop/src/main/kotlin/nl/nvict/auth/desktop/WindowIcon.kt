package nl.nvict.auth.desktop

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * Pictogram voor de titelbalk, de taakbalk en het systeemvak. Windows vraagt het in kleine maten (16, 20, 24
 * pixels); één grote afbeelding die verkleind wordt, is daar wazig. Deze schilder kiest de afbeelding die voor die
 * maat getekend is (dikkere lijnen t/m 32 pixels, gemaakt door tools/make_icon.py in `icons/`).
 */
class WindowIcon private constructor(private val frames: List<ImageBitmap>) : Painter() {
    override val intrinsicSize = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        val w = size.width.roundToInt().coerceAtLeast(1)
        val h = size.height.roundToInt().coerceAtLeast(1)
        val frame = frames.firstOrNull { it.width >= w } ?: frames.last()
        drawImage(
            frame, dstSize = IntSize(w, h),
            filterQuality = if (frame.width == w) FilterQuality.None else FilterQuality.High
        )
    }

    companion object {
        private val SIZES = listOf(16, 20, 24, 32, 40, 48, 64, 256)

        /** null als de afbeeldingen ontbreken; gebruik dan het gewone pictogram. */
        fun load(): WindowIcon? = runCatching {
            SIZES.mapNotNull { s ->
                WindowIcon::class.java.getResourceAsStream("/icons/icon_$s.png")?.use { ImageIO.read(it).toComposeImageBitmap() }
            }.sortedBy { it.width }.takeIf { it.isNotEmpty() }?.let { WindowIcon(it) }
        }.getOrNull()
    }
}
