package com.apex.island

import android.app.Activity
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.*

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
    private var loading = false

    private fun value(i: Int): Int {
        val k = kinds[kind]; val id = "c_${k.key}_${names[i]}"
        return draft[id] ?: S.int(id, intArrayOf(0, 0, k.w, k.h, k.r)[i])
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); S.init(this)
        val d = resources.displayMetrics.density
        val preview = object : View(this) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                c.drawColor(0xFF2B4A58.toInt())
                val w = value(2) * d; val h = value(3) * d
                val left = width / 2f - w / 2 + (S.x + value(0)) * d
                val top = (S.y + value(1)) * d
                val r = minOf(value(4) * d, h / 2)
                p.color = Color.BLACK; c.drawRoundRect(left, top, left + w, top + h, r, r, p)
                p.color = 0xFF555555.toInt(); c.drawCircle(width / 2f, (S.y + 17) * d, 6 * d, p)
                p.color = Color.WHITE; p.textSize = 12 * d; p.textAlign = Paint.Align.CENTER
                c.drawText(kinds[kind].label, left + w / 2, top + h - 11 * d, p)
            }
        }
        val labels = ArrayList<TextView>(); val bars = ArrayList<SeekBar>()
        fun load() {
            loading = true
            for (i in names.indices) { bars[i].progress = value(i) - lows[i]; labels[i].text = "${titles[i]}: ${value(i)}" }
            loading = false; preview.invalidate()
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (16 * d).toInt(); setPadding(p, p, p, p) }
        col.addView(preview, LinearLayout.LayoutParams(-1, (290 * d).toInt()))
        val pick = Spinner(this)
        pick.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, kinds.map { it.label })
        col.addView(pick)
        for (i in names.indices) {
            val t = TextView(this); val s = SeekBar(this); s.max = highs[i] - lows[i]
            s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, v: Int, user: Boolean) {
                    if (loading) return
                    draft["c_${kinds[kind].key}_${names[i]}"] = v + lows[i]
                    t.text = "${titles[i]}: ${v + lows[i]}"; preview.invalidate()
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
            labels.add(t); bars.add(s); col.addView(t); col.addView(s)
        }
        col.addView(Button(this).apply { text = "Save"; setOnClickListener {
            draft.forEach { S.put(it.key, it.value) }; draft.clear()
            IslandService.inst?.rebuildIsland()
            Toast.makeText(this@CustomizeActivity, "Saved", Toast.LENGTH_SHORT).show()
        } })
        pick.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, pos: Int, id: Long) { kind = pos; load() }
            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(col) })
        load()
    }
}
