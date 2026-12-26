package com.prosperity.soundtrack

import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.prosperity.soundtrack.ui.LocalisedSoundtrackApp
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.LRESULT
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions

private interface Dwmapi : StdCallLibrary {
    fun DwmSetWindowAttribute(hwnd: HWND, dwAttribute: Int, pvAttribute: IntByReference, cbAttribute: Int): Int

    companion object {
        val INSTANCE: Dwmapi? by lazy {
            try { Native.load("dwmapi", Dwmapi::class.java) } catch (_: Throwable) { null }
        }
    }
}

private interface User32Ext : StdCallLibrary {
    fun SetWindowLongPtrW(hWnd: HWND, nIndex: Int, dwNewLong: WinUser.WindowProc): Pointer?
    fun CallWindowProcW(lpPrevWndFunc: Pointer, hWnd: HWND, Msg: Int, wParam: WPARAM, lParam: LPARAM): LRESULT
    fun ShowWindow(hWnd: HWND, nCmdShow: Int): Boolean
    fun GetWindowRect(hWnd: HWND, rect: RECT): Boolean
    fun IsZoomed(hWnd: HWND): Boolean

    companion object {
        val INSTANCE: User32Ext? by lazy {
            try { Native.load("user32", User32Ext::class.java, W32APIOptions.DEFAULT_OPTIONS) } catch (_: Throwable) { null }
        }
    }
}

// Keep strong references so JVM GC never collects the native WndProc callback
private var pinnedOrigProc: Pointer? = null
private var pinnedCustomProc: WinUser.WindowProc? = null
private var installedHwnd: Pointer? = null

private fun applyWindows11DwmStyle(awtWindow: java.awt.Window) {
    try {
        val ptr: Pointer = Native.getWindowPointer(awtWindow)
        if (ptr == installedHwnd) return
        val hwnd = HWND(ptr)
        // DWMWA_USE_IMMERSIVE_DARK_MODE = 20, TRUE = 1
        Dwmapi.INSTANCE?.DwmSetWindowAttribute(hwnd, 20, IntByReference(1), 4)
        // DWMWA_WINDOW_CORNER_PREFERENCE = 33, DWMWCP_ROUND = 2
        Dwmapi.INSTANCE?.DwmSetWindowAttribute(hwnd, 33, IntByReference(2), 4)
        // DWMWA_BORDER_COLOR = 34 (BGR COLORREF: subtle lavender-slate #5A5578 -> 0x0078555A)
        Dwmapi.INSTANCE?.DwmSetWindowAttribute(hwnd, 34, IntByReference(0x0078555A), 4)
        // DWMWA_SYSTEMBACKDROP_TYPE = 38, DWMSBT_TRANSIENTWINDOW (Acrylic) = 3
        Dwmapi.INSTANCE?.DwmSetWindowAttribute(hwnd, 38, IntByReference(3), 4)

        val u32 = User32Ext.INSTANCE ?: return
        val proc = WinUser.WindowProc { h, uMsg, wParam, lParam ->
            val orig = pinnedOrigProc ?: return@WindowProc LRESULT(0)
            when (uMsg) {
                0x0083 /* WM_NCCALCSIZE */ -> {
                    if (wParam.toLong() != 0L) {
                        // When maximized, inset by 8px so content doesn't clip off-screen
                        if (u32.IsZoomed(h)) {
                            val r = Structure.newInstance(RECT::class.java, Pointer(lParam.toLong()))
                            r.read()
                            r.left += 8
                            r.top += 8
                            r.right -= 8
                            r.bottom -= 8
                            r.write()
                        }
                        return@WindowProc LRESULT(0)
                    }
                }
                0x0084 /* WM_NCHITTEST */ -> {
                    val x = (lParam.toLong() and 0xFFFF).toShort().toInt()
                    val y = ((lParam.toLong() shr 16) and 0xFFFF).toShort().toInt()
                    val wr = RECT()
                    if (u32.GetWindowRect(h, wr) && !u32.IsZoomed(h)) {
                        val b = 7
                        val left = x < wr.left + b
                        val right = x >= wr.right - b
                        val top = y < wr.top + b
                        val bottom = y >= wr.bottom - b
                        when {
                            top && left -> return@WindowProc LRESULT(13) // HTTOPLEFT
                            top && right -> return@WindowProc LRESULT(14) // HTTOPRIGHT
                            bottom && left -> return@WindowProc LRESULT(16) // HTBOTTOMLEFT
                            bottom && right -> return@WindowProc LRESULT(17) // HTBOTTOMRIGHT
                            left -> return@WindowProc LRESULT(10) // HTLEFT
                            right -> return@WindowProc LRESULT(11) // HTRIGHT
                            top -> return@WindowProc LRESULT(12) // HTTOP
                            bottom -> return@WindowProc LRESULT(15) // HTBOTTOM
                        }
                    }
                }
            }
            u32.CallWindowProcW(orig, h, uMsg, wParam, lParam)
        }
        val prev = u32.SetWindowLongPtrW(hwnd, -4 /* GWLP_WNDPROC */, proc)
        if (prev != null) {
            pinnedOrigProc = prev
            pinnedCustomProc = proc
            installedHwnd = ptr
            // Force frame recalculation
            awtWindow.setSize(awtWindow.width + 1, awtWindow.height)
            awtWindow.setSize(awtWindow.width - 1, awtWindow.height)
        }
    } catch (_: Throwable) {}
}

fun main() = application {
    val windowState = rememberWindowState(width = 1320.dp, height = 860.dp)

    Window(
        onCloseRequest = ::exitApplication,
        title = "Localised Soundtrack by Prosperity.Music",
        state = windowState,
        undecorated = false,
        transparent = false,
    ) {
        LaunchedEffect(window) {
            applyWindows11DwmStyle(window)
        }

        val isMaximized = windowState.placement == WindowPlacement.Maximized

        LocalisedSoundtrackApp(
            isMaximized = isMaximized,
            onMinimize = {
                val u32 = User32Ext.INSTANCE
                if (u32 != null) {
                    u32.ShowWindow(HWND(Native.getWindowPointer(window)), 6 /* SW_MINIMIZE */)
                } else {
                    windowState.isMinimized = true
                }
            },
            onToggleMaximize = {
                val u32 = User32Ext.INSTANCE
                if (u32 != null) {
                    val hwnd = HWND(Native.getWindowPointer(window))
                    u32.ShowWindow(hwnd, if (u32.IsZoomed(hwnd)) 9 /* SW_RESTORE */ else 3 /* SW_MAXIMIZE */)
                } else {
                    windowState.placement = if (isMaximized) WindowPlacement.Floating else WindowPlacement.Maximized
                }
            },
            onCloseApp = ::exitApplication,
            dragWrapper = { content: @Composable () -> Unit ->
                WindowDraggableArea { content() }
            },
        )
    }
}
