package dev.fileagent.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.ptr.IntByReference
import java.awt.Window

/**
 * Paints Windows 11's own title bar in the sidebar's colour, as in the design. Keeping the real
 * bar means snapping, resizing and the window menu all work as people expect. Windows 10 only
 * knows light or dark, and anything older ignores this.
 */
object WindowsTitleBar {
    private interface Dwm : Library {
        // The name is Windows' own.
        @Suppress("ktlint:standard:function-naming", "FunctionName")
        fun DwmSetWindowAttribute(window: HWND, attribute: Int, value: IntByReference, size: Int): Int
    }

    private const val USE_DARK = 20
    private const val CAPTION_COLOUR = 35

    fun paint(window: Window, dark: Boolean, rgb: Int) {
        runCatching {
            val dwm = Native.load("dwmapi", Dwm::class.java)
            val handle = HWND(Native.getWindowPointer(window))
            dwm.DwmSetWindowAttribute(handle, USE_DARK, IntByReference(if (dark) 1 else 0), Int.SIZE_BYTES)
            // Windows wants blue first.
            val bgr = (rgb and 0xFF shl 16) or (rgb and 0xFF00) or (rgb shr 16 and 0xFF)
            dwm.DwmSetWindowAttribute(handle, CAPTION_COLOUR, IntByReference(bgr), Int.SIZE_BYTES)
        }
    }
}
