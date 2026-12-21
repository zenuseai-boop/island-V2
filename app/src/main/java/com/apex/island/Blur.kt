package com.apex.island

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import kotlin.math.abs

/**
 * Hardware cross-window blur layer (Android 12+ SurfaceFlinger).
 *
 * Zero-Lag optimizations vs V7:
 * - Reuses a single GradientDrawable (zero per-frame drawable allocations).
 * - Only calls setBackgroundBlurRadius when blur radius actually changes (not every spring frame).
 * - Quantizes window layout/corner updates to >= 2px during motion so Binder IPCs stay minimal.
 * - Immediately hides when the island is opaque Classic black or blur is turned off.
 */
class Blur(context: Context, windowType: Int) {
    private val density = context.resources.displayMetrics.density
    val available = Build.VERSION.SDK_INT >= 31 &&
        context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
    private val dialog = if (!available) null else Dialog(
        ContextThemeWrapper(context, android.R.style.Theme_Translucent_NoTitleBar)
    )
    private val bgDrawable = GradientDrawable().apply { setColor(0x01000000) }
    private var lastRadius = -1f
    private var lastBlurPx = -1
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var lastW = -1
    private var lastH = -1
    private var shown = false

    init {
        dialog?.window?.apply {
            setType(windowType)
            addFlags(
                LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE or LP.FLAG_NOT_TOUCH_MODAL or
                    LP.FLAG_LAYOUT_IN_SCREEN or LP.FLAG_LAYOUT_NO_LIMITS or LP.FLAG_HARDWARE_ACCELERATED
            )
            clearFlags(LP.FLAG_DIM_BEHIND)
            attributes = attributes.apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                width = 1; height = 1; windowAnimations = 0
                if (Build.VERSION.SDK_INT >= 30) {
                    fitInsetsTypes = 0
                    layoutInDisplayCutoutMode = LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
        }
        // Add the window once now so the island's own window (added later) stays above it.
        runCatching { dialog?.show(); dialog?.hide() }
    }

    fun update(x: Int, y: Int, w: Int, h: Int, r: Float, blurDp: Int, visible: Boolean, exact: Boolean = false) {
        val d = dialog ?: return
        val win = d.window ?: return
        if (!visible || blurDp <= 0 || w < 2 || h < 2) {
            if (shown) {
                shown = false
                d.hide()
            }
            return
        }

        val threshold = if (exact || !shown) 1 else 2
        if (abs(x - lastX) >= threshold || abs(y - lastY) >= threshold ||
            abs(w - lastW) >= threshold || abs(h - lastH) >= threshold
        ) {
            lastX = x; lastY = y; lastW = w; lastH = h
            val a = win.attributes
            a.x = x; a.y = y; a.width = w; a.height = h
            win.attributes = a
        }

        val wasHidden = !shown
        if (wasHidden) {
            shown = true
            runCatching { d.show() }
            lastRadius = -1f
            lastBlurPx = -1
        }

        if (Build.VERSION.SDK_INT >= 31) {
            val rThresh = if (exact || wasHidden) 0.5f else 2f
            if (abs(r - lastRadius) >= rThresh) {
                lastRadius = r
                bgDrawable.cornerRadius = r
                win.setBackgroundDrawable(bgDrawable)
            }
            val blurPx = (blurDp * density).toInt().coerceAtLeast(1)
            if (blurPx != lastBlurPx) {
                lastBlurPx = blurPx
                win.setBackgroundBlurRadius(blurPx)
            }
        }
    }

    fun release() { runCatching { dialog?.dismiss() } }
}
