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

    /** Titelbalk in de kleuren van de huisstijl (Windows 10: alleen donker; Windows 11: ook de kleur). */
    fun darkTitleBar(window: Window) {
        if (!Hello.isWindows) return
        runCatching {
            val lib = dwm ?: return
            val hwnd = handle(window) ?: return
            fun set(attr: Int, value: Int) {
                lib.DwmSetWindowAttribute(hwnd, attr, IntByReference(value), 4)
            }
            set(20, 1)              // donkere modus
            set(35, 0x001A0D0D)     // titelbalk #0D0D1A (COLORREF = 0x00BBGGRR)
            set(36, 0x00E0E0E0)     // tekst #E0E0E0
            set(34, 0x00402E2E)     // rand #2E2E40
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
