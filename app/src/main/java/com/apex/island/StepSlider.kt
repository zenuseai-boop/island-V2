package com.apex.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pixel copy of the "Effort" slider used in the preview: grey track, inset near-black fill with a round end,
 * white handle bar, grey step dots, ring on the default step, and a translucent thumb that follows the finger
 * while touching. Sliders with more than 8 steps follow the finger continuously and snap on release.
 */
class StepSlider(
    c: Context, private val label: String, private val min: Int, private val max: Int, private val step: Int,
    private val def: Int, start: Int, private val names: List<String>?, private val unit: String,
    private val onChange: (Int) -> Unit
) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val H = 48f * d
    private val zone = 0.72f * H
    private val n = ((max - min) / step.toFloat()).roundToInt()
    private var value = start
    private var pos = tOf(start)
    private var thumbX = 0f
    private var thumbA = 0f
    private var labA = 1f
    private var dragging = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val sa = SpringAnimation(FloatValueHolder(pos)).apply {
        spring = SpringForce().setStiffness(520f).setDampingRatio(0.78f)
        setMinimumVisibleChange(0.0008f)
        addUpdateListener { _, v, _ -> pos = v; invalidate() }
    }

    init { contentDescription = label }

    private fun tOf(v: Int) = (v - min).toFloat() / (max - min)
    private fun xOf(t: Float) = 0.73f * H + t * (width - 1.04f * H)
    private fun text() = names?.getOrNull((value - min) / step) ?: "$value $unit"

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (zone + H + 12 * d).toInt())

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 0.28f * H
        p.isFakeBoldText = true
        p.color = Color.argb((255 * labA).toInt(), 17, 17, 17)
        c.drawText(label + " · " + text(), width / 2f, zone * 0.62f, p)
        p.isFakeBoldText = false
        c.save(); c.translate(0f, zone)
        rect.set(0f, 0f, width.toFloat(), H); p.color = 0xFFEDEDED.toInt(); c.drawRoundRect(rect, H / 2, H / 2, p)
        val bx = xOf(pos); val ins = 0.05f * H; val end = bx + 0.26f * H
        rect.set(ins, ins, end.coerceAtLeast(H), H - ins); p.color = 0xFF1A1A1A.toInt()
        c.drawRoundRect(rect, (H - 2 * ins) / 2, (H - 2 * ins) / 2, p)
        val defX = xOf(tOf(def))
        if (n <= 8) for (i in 0..n) {
            val x = xOf(i.toFloat() / n)
            if (abs(x - bx) < 0.2f * H) continue
            if (i == (def - min) / step) continue
            p.color = 0xFF8C8C8C.toInt(); c.drawCircle(x, H / 2, 0.037f * H, p)
        }
        if (abs(defX - bx) >= 0.2f * H) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.022f * H
            p.color = if (defX < end) 0xFFDADADA.toInt() else 0xFF8C8C8C.toInt()
            c.drawCircle(defX, H / 2, 0.07f * H, p); p.style = Paint.Style.FILL
        }
        if (thumbA > 0.01f) { p.color = Color.argb((255 * thumbA).toInt(), 58, 58, 58); c.drawCircle(thumbX, H / 2, 0.26f * H, p) }
        p.color = Color.WHITE
        rect.set(bx - 0.028f * H, H / 2 - 0.21f * H, bx + 0.028f * H, H / 2 + 0.21f * H)
        c.drawRoundRect(rect, 0.03f * H, 0.03f * H, p)
        c.restore()
    }

    private fun anim(from: Float, to: Float, set: (Float) -> Unit) = ValueAnimator.ofFloat(from, to).apply {
        duration = 160; addUpdateListener { set(it.animatedValue as Float); invalidate() }; start()
    }

    private fun springTo(t: Float) {
        sa.spring.setStiffness(if (dragging) 780f else 520f).setDampingRatio(if (dragging) 0.92f else 0.78f)
        sa.animateToFinalPosition(t)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); dragging = true; anim(thumbA, 1f) { thumbA = it } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false; anim(thumbA, 0f) { thumbA = it }
                springTo(tOf(value))                       // snap gently onto the exact step
                return true
            }
        }
        val t = ((e.x - 0.73f * H) / (width - 1.04f * H)).coerceIn(0f, 1f)
        thumbX = xOf(t)
        val v = min + (t * n).roundToInt() * step
        if (v != value) {
            value = v; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            anim(0.55f, 1f) { labA = it }
            onChange(v)
        }
        springTo(if (dragging && n > 8) t else tOf(value))
        invalidate(); return true
    }
}
