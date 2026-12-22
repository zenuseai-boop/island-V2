package com.apex.island

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

private fun TextView.style(sp: Float, color: Int, bold: Boolean, lines: Int) {
    textSize = sp; setTextColor(color)
    typeface = Typeface.create(if (bold) "sans-serif" else "sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
    maxLines = lines; ellipsize = TextUtils.TruncateAt.END
}

private fun TextView.applyShadow(ctx: Context, shadowColor: Int) {
    if (shadowColor != 0) setShadowLayer(ctx.dpf(4), 0f, ctx.dpf(1), shadowColor)
    else setShadowLayer(0f, 0f, 0f, 0)
}

private fun dotView(ctx: Context, sizeDp: Int): View = View(ctx).apply {
    layoutParams = LinearLayout.LayoutParams(ctx.dpi(sizeDp), ctx.dpi(sizeDp))
}

private fun paintDot(v: View, color: Int) {
    v.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
}

/** Small pill content: avatar · name · colour dot. */
class NotifCompactView(private val ctx: Context) : LinearLayout(ctx) {
    private val avatar = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; ovalClip(this) }
    private val name = TextView(ctx).apply { style(12.5f, Color.WHITE, true, 1); includeFontPadding = false }
    private val dot = dotView(ctx, 6)

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.dpi(8), 0, ctx.dpi(12), 0)
        addView(avatar, LayoutParams(ctx.dpi(22), ctx.dpi(22)))
        addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dpi(8); marginEnd = ctx.dpi(8) })
        addView(dot)
    }

    fun applyTheme(p: GlassTheme.Palette) {
        name.setTextColor(p.fgPrimary)
        name.applyShadow(ctx, p.textShadowColor)
    }

    fun bind(item: Item) {
        avatar.setImageDrawable(item.avatar ?: InitialsDrawable(item.sender.ifBlank { item.app }))
        name.text = item.sender.ifBlank { item.app }
        paintDot(dot, item.dot)
    }

    fun playSequence() {
        Fx.seq(avatar, 40, 380)
        Fx.seq(name, 130, 400)
        Fx.badge(dot, 220, 360)
    }
}

/** Rich notification: avatar + app badge · sender / message · time+dot / counter / crisp Reply pill. */
class NotifExpandedView(private val ctx: Context) : LinearLayout(ctx) {
    private val avatar = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; ovalClip(this) }
    private val badge = FrameLayout(ctx)
    private val glyph = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }
    private val sender = TextView(ctx).apply { style(14f, 0xFF111114.toInt(), true, 1); includeFontPadding = false }
    private val msg = TextView(ctx).apply { style(12.5f, 0xFF45454C.toInt(), false, 2) }
    private val time = TextView(ctx).apply { style(11f, 0xFF6E6E73.toInt(), false, 1); includeFontPadding = false }
    private val dot = dotView(ctx, 7)
    private val count = TextView(ctx).apply { style(10f, 0xFF6E6E73.toInt(), false, 1); includeFontPadding = false; visibility = GONE }
    private val meta = LinearLayout(ctx)
    private val body = LinearLayout(ctx)

    var onReply: ((Item) -> Unit)? = null
    private val replyBtn = TextView(ctx).apply {
        style(11.5f, 0xFF111114.toInt(), true, 1)
        text = "Reply"
        ctx.getDrawable(R.drawable.ic_reply)!!.mutate().let { it.setBounds(0, 0, ctx.dpi(12), ctx.dpi(12)); setCompoundDrawables(it, null, null, null) }
        compoundDrawablePadding = ctx.dpi(3)
        gravity = Gravity.CENTER
        setPadding(ctx.dpi(10), ctx.dpi(5), ctx.dpi(10), ctx.dpi(5))
        includeFontPadding = false
        isClickable = true
        isFocusable = false
    }
    private var badgeBorderColor = Color.BLACK
    private var lastItem: Item? = null
    private var lastCounter = ""

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false
        setPadding(ctx.dpi(14), ctx.dpi(10), ctx.dpi(14), ctx.dpi(10))

        val wrap = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        wrap.addView(avatar, FrameLayout.LayoutParams(ctx.dpi(44), ctx.dpi(44)))
        badge.addView(glyph, FrameLayout.LayoutParams(ctx.dpi(11), ctx.dpi(11), Gravity.CENTER))
        wrap.addView(badge, FrameLayout.LayoutParams(ctx.dpi(19), ctx.dpi(19), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = -ctx.dpi(2); bottomMargin = -ctx.dpi(2)
        })
        addView(wrap, LayoutParams(ctx.dpi(44), ctx.dpi(44)))

        body.orientation = VERTICAL; body.gravity = Gravity.CENTER_VERTICAL
        body.addView(sender)
        body.addView(msg, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(2) })
        addView(body, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dpi(12) })

        // Compact right-hand meta column: top row [time · dot], optional counter, and cleanly fitted Reply pill!
        meta.orientation = VERTICAL; meta.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        val topMeta = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(time)
            addView(dot, LayoutParams(ctx.dpi(7), ctx.dpi(7)).apply { marginStart = ctx.dpi(6) })
        }
        meta.addView(topMeta)
        meta.addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(2) })
        meta.addView(replyBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(5) })
        addView(meta, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpi(8) })
    }

    fun applyTheme(p: GlassTheme.Palette) {
        if (p.isSoftFluid) {
            sender.setTextColor(p.fgPrimary)
            msg.setTextColor(p.fgSecondary)
            time.setTextColor(p.fgMuted)
            count.setTextColor(p.fgMuted)
            sender.applyShadow(ctx, p.textShadowColor)
            msg.applyShadow(ctx, p.textShadowColor)
            replyBtn.setTextColor(p.chipText); replyBtn.compoundDrawables[0]?.setTint(p.chipText)
            replyBtn.background = roundBg(p.chipBg, ctx.dpf(999), if (p.chipStroke != 0) ctx.dpi(1) else 0, p.chipStroke)
            badgeBorderColor = p.badgeBorder
        } else {
            sender.setTextColor(0xFF111114.toInt())
            msg.setTextColor(0xFF45454C.toInt())
            time.setTextColor(0xFF6E6E73.toInt())
            count.setTextColor(0xFF6E6E73.toInt())
            sender.applyShadow(ctx, 0)
            msg.applyShadow(ctx, 0)
            replyBtn.setTextColor(0xFF111114.toInt()); replyBtn.compoundDrawables[0]?.setTint(0xFF111114.toInt())
            replyBtn.background = roundBg(0x16000000, ctx.dpf(999))
            badgeBorderColor = Color.BLACK
        }
        lastItem?.let { bind(it, lastCounter) }
    }

    fun bind(item: Item, counter: String) {
        lastItem = item; lastCounter = counter
        avatar.setImageDrawable(item.avatar ?: InitialsDrawable(item.sender.ifBlank { item.app }))
        val brand = item.brand
        when {
            brand != null -> {
                badge.visibility = VISIBLE
                badge.background = roundBg(brand.bg, ctx.dpf(6), ctx.dpi(2), badgeBorderColor)
                glyph.setImageResource(brand.glyph); glyph.layoutParams = FrameLayout.LayoutParams(ctx.dpi(11), ctx.dpi(11), Gravity.CENTER)
            }
            item.badge != null -> {
                badge.visibility = VISIBLE
                badge.background = roundBg(0xFF222222.toInt(), ctx.dpf(6), ctx.dpi(2), badgeBorderColor)
                glyph.setImageDrawable(item.badge); glyph.layoutParams = FrameLayout.LayoutParams(ctx.dpi(14), ctx.dpi(14), Gravity.CENTER)
            }
            else -> badge.visibility = GONE
        }
        sender.text = item.sender.ifBlank { item.app }
        msg.text = item.msg
        time.text = Fx.ago(item.time)
        paintDot(dot, item.dot)
        count.text = counter
        count.visibility = if (counter.isNotEmpty()) VISIBLE else GONE
        replyBtn.visibility = if (item.canReply) VISIBLE else GONE
        replyBtn.setOnClickListener { onReply?.invoke(item) }
    }

    /** Avatar → badge → sender → message → time/dot, each with the soft blur reveal. */
    fun playSequence() {
        Fx.seq(avatar, 50, 440)
        Fx.badge(badge, 140, 380)
        Fx.seq(sender, 220, 440)
        Fx.seq(msg, 320, 480)
        Fx.seq(meta, 420, 420)
    }
}
