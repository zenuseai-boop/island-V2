package com.apex.island

import android.app.Dialog
import android.content.Context
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP

/** A window sized exactly like the pill, placed under it, that blurs whatever is behind (Android 12+). */
class Blur(context: Context, windowType: Int) {
    private val density = context.resources.displayMetrics.density
    val available = Build.VERSION.SDK_INT >= 31 && context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
    private val dialog = if (!available) null else Dialog(ContextThemeWrapper(context, android.R.style.Theme_Translucent_NoTitleBar))
    private var radius = -1
    private var shown = false

    init {
        dialog?.window?.apply {
            setType(windowType)
            addFlags(LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE or LP.FLAG_NOT_TOUCH_MODAL or
                LP.FLAG_LAYOUT_IN_SCREEN or LP.FLAG_LAYOUT_NO_LIMITS or LP.FLAG_HARDWARE_ACCELERATED)
            clearFlags(LP.FLAG_DIM_BEHIND)
            attributes = attributes.apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                width = 1; height = 1; windowAnimations = 0
                if (Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; layoutInDisplayCutoutMode = LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
            }
        }
        // add the window now, so the island's own window (added later) stays on top of it
        runCatching { dialog?.show(); dialog?.hide() }
    }

    fun update(x: Int, y: Int, w: Int, h: Int, r: Float, visible: Boolean) {
        val d = dialog ?: return
        val win = d.window ?: return
        if (!visible) { if (shown) { shown = false; d.hide() }; return }
        val a = win.attributes
        if (a.x != x || a.y != y || a.width != w || a.height != h) {
            a.x = x; a.y = y; a.width = w; a.height = h; win.attributes = a
        }
        if (!shown) { shown = true; runCatching { d.show() }; radius = -1 }
        if (r.toInt() != radius && Build.VERSION.SDK_INT >= 31) {
            radius = r.toInt()
            win.setBackgroundDrawable(roundBg(0x01000000, r))
            win.setBackgroundBlurRadius((28 * density).toInt())
        }
    }

    fun release() { runCatching { dialog?.dismiss() } }
}
