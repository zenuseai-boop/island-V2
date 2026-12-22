package com.apex.island

import android.app.Activity
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity

/** Per-island position / size / corner editor with preview. Values are stored only on Save. */
class CustomizeActivity : Activity() {
    private class Kind(val key: String, val label: String, val w: Int, val h: Int, val r: Int)
    private val kinds by lazy { listOf(
        Kind("compact", "Notification island", S.cw, S.ch, S.cr), Kind("expanded", "Notification card", S.ew, 78, S.cr),
        Kind("music_mini", "Music island", S.cw, 34, S.cr), Kind("music_card", "Music card", 334, 166, S.int("cr_card", 24)),
        Kind("dl_mini", "Download island", 114, 34, S.cr), Kind("dl_card", "Download card", 276, 78, S.int("cr_card", 24)),
        Kind("torch_mini", "Flashlight island", 126, 34, S.cr), Kind("torch_card", "Flashlight control", 296, 62, S.int("cr_card", 24)),
        Kind("bat_mini", "Battery island", S.cw.coerceAtLeast(148), 34, S.cr), Kind("bat_card", "Battery card", 320, 214, S.int("cr_card", 24)),
        Kind("bt", "Bluetooth island", 220, 34, S.cr),
        Kind("volume", "Volume", 186, 36, S.cr), Kind("clipboard", "Clipboard", S.kw, 196, S.cr)) }
    private val names = arrayOf("x", "y", "w", "h", "r")
    private val titles = arrayOf("Horizontal", "Down", "Width", "Height", "Corner radius")
    private val lows = intArrayOf(-80, 0, 60, 24, 4)
    private val highs = intArrayOf(80, 60, 360, 220, 60)
    private val draft = HashMap<String, Int>()
    private var kind = 0
    
    private fun value(i: Int): Int {
        val k = kinds[kind]; val id = "c_${k.key}_${names[i]}"
        return draft[id] ?: S.int(id, intArrayOf(0, 0, k.w, k.h, k.r)[i])
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); S.init(this)
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        fun box(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = r * d }

        val preview = object : View(this) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val screen = RectF()
            val clip = Path()
            override fun onDraw(c: Canvas) {
                val W = width.toFloat(); val H = height.toFloat()
                screen.set(0f, 0f, W, H)
                clip.reset(); clip.addRoundRect(screen, 28 * d, 28 * d, Path.Direction.CW); c.clipPath(clip)
                p.shader = LinearGradient(0f, 0f, W, H, 0xFF1E3A4C.toInt(), 0xFF4A7486.toInt(), Shader.TileMode.CLAMP)
                c.drawRect(screen, p); p.shader = null
                p.color = Color.WHITE; p.textSize = 12 * d; p.isFakeBoldText = true; p.textAlign = Paint.Align.LEFT
                c.drawText("9:41", 18 * d, 24 * d, p)
                p.textAlign = Paint.Align.RIGHT; c.drawText("100%", W - 18 * d, 24 * d, p); p.isFakeBoldText = false
                val w = value(2) * d; val h = value(3) * d
                val dx = (S.x + value(0)) * d
                val top = (S.y + value(1)) * d
                // shrink only when the island would not fit the preview
                val k = minOf(1f, (W - 16 * d) / (w + 2 * kotlin.math.abs(dx)), (H - 16 * d) / (top + h))
                c.save(); c.scale(k, k, W / 2f, 0f)
                val left = W / 2f - w / 2 + dx
                val r = minOf(value(4) * d, h / 2)
                p.color = 0x55000000; c.drawRoundRect(left, top + 4 * d, left + w, top + h + 4 * d, r, r, p)
                p.color = 0xF2101014.toInt(); c.drawRoundRect(left, top, left + w, top + h, r, r, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = 0x55FFFFFF
                c.drawRoundRect(left, top, left + w, top + h, r, r, p); p.style = Paint.Style.FILL
                p.color = Color.WHITE; p.textSize = 12 * d; p.textAlign = Paint.Align.CENTER
                c.drawText(kinds[kind].label, left + w / 2, top + h / 2 - (p.ascent() + p.descent()) / 2, p)
                c.restore()
            }
        }

        val sliders = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = box(Color.WHITE, 24); setPadding(px(12), px(8), px(12), px(8))
        }
        fun load() {
            sliders.removeAllViews()
            val defaults = intArrayOf(0, 0, kinds[kind].w, kinds[kind].h, kinds[kind].r)
            for (i in names.indices) {
                val key = "c_${kinds[kind].key}_${names[i]}"
                sliders.addView(StepSlider(this, titles[i], lows[i], highs[i], 1,
                    defaults[i].coerceIn(lows[i], highs[i]), value(i).coerceIn(lows[i], highs[i]), null, "dp") {
                    draft[key] = it; preview.invalidate()
                }, LinearLayout.LayoutParams(-1, -2))
            }
            preview.invalidate()
        }

        val chips = ArrayList<TextView>()
        fun paintChips() = chips.forEachIndexed { i, t ->
            t.background = box(if (i == kind) 0xFF1A1A1A.toInt() else Color.WHITE, 18)
            t.setTextColor(if (i == kind) Color.WHITE else 0xFF333333.toInt())
        }
        val grid = GridLayout(this).apply { columnCount = 2 }
        kinds.forEachIndexed { i, k ->
            val t = TextView(this).apply {
                text = k.label; textSize = 13f; gravity = Gravity.CENTER
                setOnClickListener { kind = i; paintChips(); load() }
            }
            chips.add(t)
            grid.addView(t, GridLayout.LayoutParams(GridLayout.spec(i / 2), GridLayout.spec(i % 2, 1f)).apply {
                width = 0; height = px(42); setMargins(px(4), px(4), px(4), px(4))
            })
        }
        fun heading(s: String) = TextView(this).apply {
            text = s; textSize = 12f; letterSpacing = 0.08f; setTextColor(0xFF777777.toInt()); setPadding(px(6), px(18), 0, px(8))
        }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(16), 0, px(16), px(16))
            addView(heading("ISLAND")); addView(grid)
            addView(heading("POSITION & SHAPE")); addView(sliders)
        }
        val save = TextView(this).apply {
            text = "Save"; textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = box(0xFF1A1A1A.toInt(), 26)
            setOnClickListener {
                draft.forEach { S.put(it.key, it.value) }; draft.clear()
                IslandService.inst?.rebuildIsland()
                Toast.makeText(this@CustomizeActivity, "Saved", Toast.LENGTH_SHORT).show()
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(0xFFF3F2EE.toInt())
            addView(preview, LinearLayout.LayoutParams(-1, px(240)).apply { setMargins(px(16), px(12), px(16), 0) })
            addView(ScrollView(this@CustomizeActivity).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(save, LinearLayout.LayoutParams(-1, px(52)).apply { setMargins(px(16), px(8), px(16), px(12)) })
        })
        paintChips(); load()
    }
}
