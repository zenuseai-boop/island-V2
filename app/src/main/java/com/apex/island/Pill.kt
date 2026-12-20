package com.apex.island

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

/** The black island. Radius is driven by the spring engine; touches are reported so timers can pause. */
class Pill(ctx: Context) : FrameLayout(ctx) {
    private var radius = 0f
    var touchCb: ((MotionEvent) -> Unit)? = null

    init {
        setBackgroundColor(Color.BLACK)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, radius) }
        }
    }

    fun setRadiusPx(r: Float) {
        if (r != radius) { radius = r; invalidateOutline() }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        touchCb?.invoke(ev)
        return super.dispatchTouchEvent(ev)
    }
}
