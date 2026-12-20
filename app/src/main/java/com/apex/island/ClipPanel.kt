package com.apex.island

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** Clipboard drawer: header (count · Clear All · settings), swipeable cards, "Tap to Paste" footer. */
class ClipPanel(private val ctx: Context) : LinearLayout(ctx) {
    interface Listener {
        fun onPaste(c: Clip)
        fun onClear()
        fun onSettings()
        fun onDragOut(card: View, c: Clip)
        fun onActivity()
    }

    var listener: Listener? = null
    private var cardRadius = ctx.dpf(13)
    private var innerWidthPx = ctx.dpi(274)
    private var selectedId: String? = null
    private var newId: String? = null
    private var introDelay = 0L

    private val count = TextView(ctx).apply { textSize = 12f; setTextColor(0xFF8E8E93.toInt()); includeFontPadding = false }
    private val row = LinearLayout(ctx).apply { orientation = HORIZONTAL }
    private val scroll = HorizontalScrollView(ctx).apply {
        isHorizontalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true
    }
    private val dropIcon = ImageView(ctx).apply { setImageResource(R.drawable.ic_upload); setColorFilter(0xFF60A5FA.toInt()) }
    private val dropText = TextView(ctx).apply {
        textSize = 12f; setTextColor(0xFFE0F2FE.toInt()); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
    }
    private val drop = LinearLayout(ctx).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER; alpha = 0f; visibility = GONE; isClickable = false
        addView(dropIcon, LayoutParams(ctx.dpi(24), ctx.dpi(24)))
        addView(dropText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(6) })
    }
    private lateinit var pasteBtn: TextView
    private lateinit var headV: View
    private lateinit var hostV: View
    private lateinit var footV: View
    private val chip = TextView(ctx).apply {
        textSize = 11f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false
        background = roundBg(0xFF2563EB.toInt(), ctx.dpf(999)); visibility = GONE
        setPadding(ctx.dpi(12), ctx.dpi(6), ctx.dpi(12), ctx.dpi(6))
    }

    init {
        orientation = VERTICAL
        setPadding(ctx.dpi(13), ctx.dpi(13), ctx.dpi(13), ctx.dpi(11))

        // header
        val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        val titleWrap = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        titleWrap.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_clipboard) }, LayoutParams(ctx.dpi(16), ctx.dpi(16)))
        titleWrap.addView(TextView(ctx).apply {
            text = "Clipboard"; textSize = 14f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpi(7) })
        titleWrap.addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpi(6) })
        head.addView(titleWrap, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        val clear = TextView(ctx).apply {
            text = "Clear All"; textSize = 11f; setTextColor(0xFFD4D4D8.toInt()); typeface = Typeface.DEFAULT_BOLD
            background = roundBg(0xFF1C1C1E.toInt(), ctx.dpf(999))
            setPadding(ctx.dpi(10), ctx.dpi(5), ctx.dpi(10), ctx.dpi(5)); includeFontPadding = false
            setOnClickListener { listener?.onActivity(); listener?.onClear() }
        }
        val gear = FrameLayout(ctx).apply {
            background = roundBg(0xFF1C1C1E.toInt(), ctx.dpf(999)); contentDescription = "Island settings"
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_gear); setColorFilter(0xFFA1A1AA.toInt()) },
                FrameLayout.LayoutParams(ctx.dpi(13), ctx.dpi(13), Gravity.CENTER))
            setOnClickListener { listener?.onSettings() }
        }
        head.addView(clear, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        head.addView(gear, LayoutParams(ctx.dpi(26), ctx.dpi(26)).apply { marginStart = ctx.dpi(6) })
        addView(head, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        headV = head

        // cards + drop overlay
        scroll.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val host = FrameLayout(ctx)
        host.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        host.addView(drop, FrameLayout.LayoutParams(-1, -1).apply { setMargins(ctx.dpi(6), ctx.dpi(6), ctx.dpi(6), ctx.dpi(6)) })
        host.addView(chip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = ctx.dpi(4) })
        hostV = host
        addView(host, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = ctx.dpi(10); bottomMargin = ctx.dpi(10) })

        // footer
        val foot = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        fun line() = View(ctx).apply { background = roundBg(0xFF232326.toInt(), ctx.dpf(2)) }
        pasteBtn = TextView(ctx).apply {
            text = "Tap to Paste"; textSize = 11f; setTextColor(0xFFD4D4D8.toInt()); typeface = Typeface.DEFAULT_BOLD
            background = roundBg(0xFF1C1C1E.toInt(), ctx.dpf(999))
            setPadding(ctx.dpi(14), ctx.dpi(5), ctx.dpi(14), ctx.dpi(5)); includeFontPadding = false
            setOnClickListener {
                listener?.onActivity()
                val all = ClipStore.all()
                (all.firstOrNull { it.id == selectedId } ?: all.firstOrNull())?.let { listener?.onPaste(it) }
            }
        }
        foot.addView(line(), LayoutParams(0, ctx.dpi(2), 1f))
        foot.addView(pasteBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpi(10); marginEnd = ctx.dpi(10) })
        foot.addView(line(), LayoutParams(0, ctx.dpi(2), 1f))
        addView(foot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        footV = foot
    }

    /** Called by the island when width / radius settings change. */
    fun configure(widthPx: Int, cardRadiusPx: Float) {
        innerWidthPx = widthPx - ctx.dpi(26)
        cardRadius = cardRadiusPx
        drop.background = GradientDrawable().apply {
            setColor(0xD60F172A.toInt()); cornerRadius = cardRadiusPx + ctx.dpf(4)
            setStroke(ctx.dpi(2), 0xFF60A5FA.toInt(), ctx.dpf(6), ctx.dpf(4))
        }
        render()
    }

    fun render(newClipId: String? = null, select: String? = null, delayMs: Long = 0) {
        introDelay = delayMs
        if (select != null) selectedId = select
        newId = newClipId
        val clips = ClipStore.all()
        if (selectedId == null || clips.none { it.id == selectedId }) selectedId = clips.firstOrNull()?.id
        count.text = "· ${clips.size} item${if (clips.size == 1) "" else "s"}"
        row.removeAllViews()
        if (clips.isEmpty()) {
            row.addView(empty(), LayoutParams(innerWidthPx, LayoutParams.MATCH_PARENT))
            return
        }
        val gap = ctx.dpi(7)
        val cardW = (innerWidthPx - 2 * gap) / 3
        if (newId != null) scroll.scrollTo(0, 0)
        clips.forEach { c ->
            val v = card(c)
            row.addView(v, LayoutParams(cardW, LayoutParams.MATCH_PARENT).apply { marginEnd = gap })
            if (newId != null && c.id != newId) {
                // existing cards glide one slot to the right to make room
                v.translationX = -(cardW + gap).toFloat()
                v.animate().translationX(0f).setStartDelay(introDelay).setDuration(480)
                    .setInterpolator(android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)).start()
            }
        }
        newId = null
    }

    private fun empty() = LinearLayout(ctx).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT); cornerRadius = cardRadius
            setStroke(ctx.dpi(1), 0xFF2A2A2C.toInt(), ctx.dpf(4), ctx.dpf(3))
        }
        addView(TextView(ctx).apply { text = "Clipboard is empty"; textSize = 12f; setTextColor(0xFF71717A.toInt()) })
        addView(TextView(ctx).apply { text = "Drag any photo or message up here"; textSize = 10f; setTextColor(0xFF52525B.toInt()) })
    }

    private fun card(c: Clip): View {
        val selected = c.id == selectedId
        val photo = c.type == "photo"
        val card = FrameLayout(ctx)
        card.background = GradientDrawable().apply {
            setColor(0xFF151517.toInt()); cornerRadius = cardRadius
            if (selected) setStroke(ctx.dpi(1.5f), 0xFF60A5FA.toInt())
            else setStroke(ctx.dpi(1), if (photo) 0x1FFFFFFF else 0xFF2A2A2C.toInt())
        }
        card.clipToOutline = true
        card.isClickable = true
        card.setOnClickListener { selectedId = c.id; listener?.onActivity(); render() }
        card.setOnLongClickListener { listener?.onDragOut(card, c); true }

        if (photo) {
            card.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(ClipStore.thumb(ctx, c)) },
                FrameLayout.LayoutParams(-1, -1))
            val strip = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = roundBg(0xAD121216.toInt(), ctx.dpf(8))
                setPadding(ctx.dpi(5), ctx.dpi(3), ctx.dpi(5), ctx.dpi(3))
            }
            strip.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_image); setColorFilter(0xFFF4F4F5.toInt()) }, LayoutParams(ctx.dpi(10), ctx.dpi(10)))
            strip.addView(TextView(ctx).apply {
                text = c.label ?: c.content; textSize = 9f; setTextColor(0xFFF4F4F5.toInt()); maxLines = 1
                ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpi(4) })
            card.addView(strip, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(ctx.dpi(4), 0, ctx.dpi(4), ctx.dpi(4)) })
        } else {
            val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(ctx.dpi(8), ctx.dpi(8), ctx.dpi(8), ctx.dpi(6)) }
            col.addView(TextView(ctx).apply {
                text = c.content; textSize = 10f; setTextColor(0xFFE4E4E7.toInt()); maxLines = 3
                ellipsize = TextUtils.TruncateAt.END; setLineSpacing(0f, 1.05f)
            }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            val foot = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            foot.addView(ImageView(ctx).apply {
                setImageResource(if (c.type == "link") R.drawable.ic_link else R.drawable.ic_doc); setColorFilter(0xFF8E8E93.toInt())
            }, LayoutParams(ctx.dpi(11), ctx.dpi(11)))
            foot.addView(View(ctx), LayoutParams(0, 1, 1f))
            foot.addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_copy); setColorFilter(0xFFA1A1AA.toInt()); setPadding(ctx.dpi(3), ctx.dpi(3), ctx.dpi(3), ctx.dpi(3))
                contentDescription = "Paste now"
                setOnClickListener { selectedId = c.id; listener?.onActivity(); listener?.onPaste(c) }
            }, LayoutParams(ctx.dpi(20), ctx.dpi(20)))
            col.addView(foot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpi(4) })
            card.addView(col, FrameLayout.LayoutParams(-1, -1))
        }
        // the saved card drops in from the top, un-blurring with a soft overshoot
        if (c.id == newId) Fx.seq(card, introDelay, 640, 10f, 0.55f, -30f, android.view.animation.OvershootInterpolator(1.15f))
        return card
    }

    /** Drawer opening: header → cards → footer reveal with blur, one after another. */
    fun playIn() {
        Fx.seq(headV, 30, 380)
        Fx.seq(hostV, 100, 440, 12f, 0.96f, 6f)
        Fx.seq(footV, 200, 380)
    }

    /** "✓ Saved" chip that blurs in over the cards, then blurs out. */
    fun showSaved(msg: String, delayMs: Long = 0) {
        chip.removeCallbacks(null)
        chip.text = "✓  $msg"; chip.visibility = VISIBLE
        Fx.seq(chip, delayMs + 120, 420, 8f, 0.7f, -8f, android.view.animation.OvershootInterpolator(1.2f))
        chip.postDelayed({ Fx.out(chip, 0, 360, 8f, 0.85f, -6f) { chip.visibility = GONE } }, delayMs + 1900)
    }

    fun showDrop(show: Boolean, text: String? = null) {
        if (text != null) dropText.text = text
        drop.animate().cancel()
        if (show) {
            drop.visibility = VISIBLE
            drop.animate().alpha(1f).setDuration(160).start()
        } else if (drop.visibility == VISIBLE) {
            drop.animate().alpha(0f).setDuration(160).withEndAction { drop.visibility = GONE }.start()
        }
    }
}
