package com.apex.island

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

/** Demo content for the Test buttons (same samples as the preview). */
object Samples {
    fun notifs(): List<Item> {
        val now = System.currentTimeMillis()
        return listOf(
            Item("Telegram", "Zayar Lin", "ငါရောက်ပြီ၊ အပြင်မှာ စောင့်နေတယ်နော် 👍", brand = Brands.TG, time = now),
            Item("Viber", "Aye Aye", "မနေ့က ရိုက်ထားတဲ့ ဓာတ်ပုံတွေ ပို့ပေးလိုက်ပြီနော်", brand = Brands.VB, time = now - 60_000),
            Item("TikTok", "Ko Min", "Liked your AndroidIsland UI video 🔥", brand = Brands.TT, time = now - 180_000)
        )
    }

    val texts = listOf(
        "Address: No. 42, Pyay Road, Yangon",
        "https://github.com/apex/AndroidIsland",
        "Meeting Notes: Design review at 2:00 PM..."
    )

    /** The sunset picture from the preview, drawn with Canvas. */
    fun sunset(): Bitmap {
        val w = 480; val h = 300
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF3B5B92.toInt(), 0xFF8B6FA3.toInt(), 0xFFE98A64.toInt(), 0xFFFFD27D.toInt()),
            floatArrayOf(0f, 0.38f, 0.65f, 0.86f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(w * 0.68f, h * 0.66f, w * 0.32f,
            intArrayOf(0xFFFFF7D6.toInt(), 0xB3FFB85C.toInt(), 0x00FF8A4C), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        fun hill(color: Int, y0: Float, y1: Float, y2: Float) {
            p.color = color
            val path = Path().apply {
                moveTo(0f, h * y0); quadTo(w * 0.28f, h * (y0 - 0.2f), w * 0.55f, h * y1)
                quadTo(w * 0.8f, h * y2, w.toFloat(), h * y1)
                lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close()
            }
            c.drawPath(path, p)
        }
        hill(0xFF463854.toInt(), 0.66f, 0.62f, 0.58f)
        hill(0xFF2C352F.toInt(), 0.78f, 0.74f, 0.7f)
        hill(0xFF1B241D.toInt(), 0.88f, 0.84f, 0.82f)
        return b
    }
}
