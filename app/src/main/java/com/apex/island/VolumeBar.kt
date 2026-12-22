package com.apex.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/** Compact volume pill: translucent/dark track, luminous fill, speaker icon, drag horizontally to scrub. */
class VolumeBar(ctx: Context) : View(ctx) {
    /** (percent 0..100, finished) */
    var onScrub: ((Int, Boolean) -> Unit)? = null
    var trackRadiusPx = ctx.dpf(14)
        set(v) { field = v; invalidate() }

    private val pad = ctx.dpf(4)
    private val track = RectF()
    private val clip = Path()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C2C2C.toInt() }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5F5F5.toInt() }
    private var iconOnFill = 0xFF555555.toInt()
    private var iconOnTrack = 0xFFE4E4E7.toInt()
    private val icons = listOf(R.drawable.ic_vol_mute, R.drawable.ic_vol_low, R.drawable.ic_vol_high).map { ctx.getDrawable(it)!!.mutate() }
    private var shown = 56f
    private var pct = 56
    private var scrubbing = false
    private var anim: ValueAnimator? = null

    val isScrubbing get() = scrubbing

    fun applyTheme(p: GlassTheme.Palette) {
        trackPaint.color = p.volTrackBg
        fillPaint.color = p.volFillBg
        iconOnFill = p.volIconOnFill
        iconOnTrack = p.volIconOnTrack
        invalidate()
    }

    fun setLevel(p: Int) {
        if (scrubbing) return
        pct = p.coerceIn(0, 100)
        anim?.cancel()
        anim = ValueAnimator.ofFloat(shown, pct.toFloat()).apply {
            duration = 180
            interpolator = android.view.animation.DecelerateInterpolator(1.5f)
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        track.set(pad, pad, width - pad, height - pad)
        val r = trackRadiusPx.coerceAtMost(track.height() / 2f)
        c.drawRoundRect(track, r, r, trackPaint)
        c.save()
        clip.reset(); clip.addRoundRect(track, r, r, Path.Direction.CW); c.clipPath(clip)
        c.drawRect(track.left, track.top, track.left + track.width() * shown / 100f, track.bottom, fillPaint)
        c.restore()

        val icon = icons[if (shown <= 0.5f) 0 else if (shown < 45f) 1 else 2]
        icon.setTint(if (shown > 16f) iconOnFill else iconOnTrack)
        val s = (16 * resources.displayMetrics.density).toInt()
        val l = (track.left + 10 * resources.displayMetrics.density).toInt()
        val t = (track.centerY() - s / 2f).toInt()
        icon.setBounds(l, t, l + s, t + s)
        icon.draw(c)
    }

    private fun scrubTo(x: Float) {
        val w = (width - 2 * pad).coerceAtLeast(1f)
        pct = (((x - pad) / w).coerceIn(0f, 1f) * 100f).roundToInt()
        shown = pct.toFloat(); invalidate()
        onScrub?.invoke(pct, false)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); anim?.cancel(); scrubbing = true; scrubTo(e.x) }
            MotionEvent.ACTION_MOVE -> if (scrubbing) scrubTo(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (scrubbing) { scrubbing = false; onScrub?.invoke(pct, true) }
        }
        return true
    }
}
