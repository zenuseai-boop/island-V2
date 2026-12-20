package com.apex.island

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import kotlin.math.abs

/** Soft gradient circle with the sender's initial, used when a notification has no large icon. */
class InitialsDrawable(name: String) : Drawable() {
    private val col = PALETTE[abs(name.hashCode()) % PALETTE.size]
    private val letter: String = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = col[2]; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    override fun draw(c: Canvas) {
        val b = bounds
        bg.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), col[0], col[1], Shader.TileMode.CLAMP)
        c.drawRect(b, bg)
        tp.textSize = b.height() * 0.46f
        val y = b.exactCenterY() - (tp.ascent() + tp.descent()) / 2f
        c.drawText(letter, b.exactCenterX(), y, tp)
    }

    override fun setAlpha(alpha: Int) { bg.alpha = alpha; tp.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { bg.colorFilter = cf; tp.colorFilter = cf }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.OPAQUE

    companion object {
        private val PALETTE = arrayOf(
            intArrayOf(0xFFDBEAFE.toInt(), 0xFF93C5FD.toInt(), 0xFF1E3A8A.toInt()),
            intArrayOf(0xFFF3E8FF.toInt(), 0xFFD8B4FE.toInt(), 0xFF581C87.toInt()),
            intArrayOf(0xFFFFE4E6.toInt(), 0xFFFDA4AF.toInt(), 0xFF881337.toInt()),
            intArrayOf(0xFFDCFCE7.toInt(), 0xFF86EFAC.toInt(), 0xFF14532D.toInt()),
            intArrayOf(0xFFFEF3C7.toInt(), 0xFFFCD34D.toInt(), 0xFF78350F.toInt()),
            intArrayOf(0xFFCFFAFE.toInt(), 0xFF67E8F9.toInt(), 0xFF164E63.toInt())
        )
    }
}
