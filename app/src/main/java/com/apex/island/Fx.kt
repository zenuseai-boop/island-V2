package com.apex.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import java.util.WeakHashMap

fun Context.dpf(v: Number): Float = v.toFloat() * resources.displayMetrics.density
fun Context.dpi(v: Number): Int = dpf(v).toInt()

/** Solid rounded rectangle drawable. */
fun roundBg(color: Int, radiusPx: Float, strokePx: Int = 0, strokeColor: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color); cornerRadius = radiusPx
        if (strokePx > 0) setStroke(strokePx, strokeColor)
    }

/** Clip a view to an oval. */
fun ovalClip(v: View) {
    v.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, o: Outline) { o.setOval(0, 0, view.width, view.height) }
    }
    v.clipToOutline = true
}

object Fx {
    private val EASE = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private val running = WeakHashMap<View, ValueAnimator>()

    private fun set(v: View, a: Float, s: Float, ty: Float, blurPx: Float) {
        v.alpha = a.coerceIn(0f, 1f); v.scaleX = s; v.scaleY = s; v.translationY = ty
        if (Build.VERSION.SDK_INT >= 31) {
            v.setRenderEffect(if (blurPx > 0.5f) RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP) else null)
        }
    }

    /**
     * Staggered "blur reveal" (port of blurSeqIn / blurBadgeIn in the preview):
     * fades in from blur + smaller scale + small downward offset, after [delayMs].
     */
    fun seq(v: View, delayMs: Long, durMs: Long, blurDp: Float = 12f, scale0: Float = 0.92f, dyDp: Float = 6f,
            ease: android.animation.TimeInterpolator = EASE) {
        running.remove(v)?.cancel()
        val d = v.resources.displayMetrics.density
        set(v, 0f, scale0, dyDp * d, blurDp * d)
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.startDelay = delayMs; a.duration = durMs; a.interpolator = ease
        a.addUpdateListener {
            val p = it.animatedValue as Float
            set(v, p, scale0 + (1f - scale0) * p, dyDp * d * (1f - p), blurDp * d * (1f - p))
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { set(v, 1f, 1f, 0f, 0f) }
        })
        running[v] = a
        a.start()
    }

    /** Reverse of [seq]: fade + blur + shrink away, then [onEnd]. */
    fun out(v: View, delayMs: Long, durMs: Long, blurDp: Float = 8f, scale1: Float = 0.9f, dyDp: Float = -4f, onEnd: (() -> Unit)? = null) {
        running.remove(v)?.cancel()
        val d = v.resources.displayMetrics.density
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.startDelay = delayMs; a.duration = durMs; a.interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        a.addUpdateListener {
            val p = it.animatedValue as Float
            set(v, 1f - p, 1f + (scale1 - 1f) * p, dyDp * d * p, blurDp * d * p)
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { set(v, 1f, 1f, 0f, 0f); onEnd?.invoke() }
        })
        running[v] = a
        a.start()
    }

    fun badge(v: View, delayMs: Long, durMs: Long) = seq(v, delayMs, durMs, 8f, 0.45f, 0f)

    fun ago(t: Long): String {
        val s = (System.currentTimeMillis() - t) / 1000
        return when {
            s < 60 -> "now"
            s < 3600 -> "${s / 60}m"
            s < 86400 -> "${s / 3600}h"
            else -> "${s / 86400}d"
        }
    }
}
