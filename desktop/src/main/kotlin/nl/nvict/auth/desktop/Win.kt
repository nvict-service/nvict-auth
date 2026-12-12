package nl.nvict.auth.desktop

import com.sun.jna.Native
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.awt.Window
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock

/** Windows-eigen zaken van het venster: donkere titelbalk en verbergen voor schermopnames. */
object WinWindow {
    private interface Dwmapi : StdCallLibrary {
        fun DwmSetWindowAttribute(hwnd: HWND, attr: Int, value: IntByReference, size: Int): Int
    }

    private interface User32Extra : StdCallLibrary {
        fun SetWindowDisplayAffinity(hwnd: HWND, affinity: Int): Boolean
    }

    private val dwm: Dwmapi? by lazy {
        runCatching { Native.load("dwmapi", Dwmapi::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val user32: User32Extra? by lazy {
        runCatching { Native.load("user32", User32Extra::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private fun handle(window: Window): HWND? = runCatching { Native.getComponentPointer(window)?.let { HWND(it) } }.getOrNull()

    /**
     * Titelbalk in de kleuren van het thema (Windows 10: alleen licht of donker; Windows 11: ook de kleur).
     * De kleuren zijn 0xRRGGBB.
     */
    fun titleBar(window: Window, dark: Boolean, background: Int, text: Int, border: Int) {
        if (!Hello.isWindows) return
        runCatching {
            val lib = dwm ?: return
            val hwnd = handle(window) ?: return
            fun set(attr: Int, value: Int) {
                lib.DwmSetWindowAttribute(hwnd, attr, IntByReference(value), 4)
            }
            // Windows wil de kleur als 0x00BBGGRR
            fun ref(rgb: Int): Int = ((rgb and 0xFF) shl 16) or (rgb and 0xFF00) or ((rgb shr 16) and 0xFF)
            set(20, if (dark) 1 else 0)
            set(35, ref(background))
            set(36, ref(text))
            set(34, ref(border))
        }
    }

    /** Het venster niet laten zien in schermafbeeldingen, opnames en gedeelde schermen (zoals FLAG_SECURE op Android). */
    fun hideFromCapture(window: Window, hide: Boolean) {
        if (!Hello.isWindows) return
        runCatching {
            val lib = user32 ?: return
            val hwnd = handle(window) ?: return
            // 0x11 = WDA_EXCLUDEFROMCAPTURE (Windows 10 2004 en nieuwer); ouder: 0x01 = zwart vlak
            if (!hide) lib.SetWindowDisplayAffinity(hwnd, 0)
            else if (!lib.SetWindowDisplayAffinity(hwnd, 0x11)) lib.SetWindowDisplayAffinity(hwnd, 0x01)
        }
    }
}

/** NVict Auth maar één keer tegelijk laten draaien: een vergrendeld bestand in de map van het programma. */
object SingleInstance {
    private var channel: FileChannel? = null
    private var lock: FileLock? = null

    /** true = dit is de enige instantie. */
    fun acquire(dir: File): Boolean = runCatching {
        val ch = RandomAccessFile(File(dir, "instance.lock"), "rw").channel
        val l = ch.tryLock()
        if (l == null) {
            ch.close()
            false
        } else {
            channel = ch
            lock = l
            true
        }
    }.getOrDefault(true)
}
