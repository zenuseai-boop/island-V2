package com.apex.island

import android.app.*
import android.content.*
import android.graphics.*
import android.hardware.camera2.*
import android.media.MediaMetadata
import android.media.session.*
import android.media.session.MediaController
import android.os.*
import android.text.TextUtils
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Download (compact), Flashlight (fixed slider + mini pill), Quick Reply (fixed RemoteInput + IME),
 * and Music Player (Image-2 sleek Soft Fluid design, zero continuous GPU drift animator).
 */
class Cards(private val ctx: Context, private val island: Island) {
    private val GREEN = 0xFF34C759.toInt()
    private val AMBER = 0xFFFFB830.toInt()
    private val BLACK = 0xFF000000.toInt()
    private var pal = GlassTheme.resolve(ctx, false)
    var replying = false
    private val h = Handler(Looper.getMainLooper())
    private fun d(v: Int) = ctx.dpi(v)
    private fun df(v: Float) = ctx.dpf(v)

    private fun text(s: String, sp: Float = 13f, bold: Boolean = false) = TextView(ctx).apply {
        text = s; textSize = sp; setTextColor(Color.WHITE)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
    }
    private fun row(vararg v: View) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        v.forEach {
            addView(
                it,
                if (it is EditText || it.tag == "w") LinearLayout.LayoutParams(0, -2, 1f)
                else LinearLayout.LayoutParams(-2, -2)
            )
        }
    }
    private fun column(vararg v: View) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(d(14), d(6), d(14), d(6)); v.forEach { addView(it, LinearLayout.LayoutParams(-1, -2)) }
    }

    fun applyTheme(p: GlassTheme.Palette) {
        pal = p
        // Download
        dlName.setTextColor(p.fgPrimary)
        dlInfo.setTextColor(p.fgMuted)
        dlPauseIco.tint = p.fgPrimary
        dlCloseIco.tint = p.fgPrimary
        dlBar.invalidate()
        ring.invalidate()
        // Flashlight
        torchBar.invalidate()
        torchOffBtn.invalidate()
        torchMiniLbl.setTextColor(p.fgPrimary)
        // Music
        title.setTextColor(p.fgPrimary)
        artist.setTextColor(p.fgMuted)
        miniTitle.setTextColor(p.fgPrimary)
        time.setTextColor(p.fgMuted)
        total.setTextColor(p.fgMuted)
        if (p.textShadowColor != 0) {
            title.setShadowLayer(df(4f), 0f, df(1f), p.textShadowColor)
            miniTitle.setShadowLayer(df(3f), 0f, df(1f), p.textShadowColor)
        } else {
            title.setShadowLayer(0f, 0f, 0f, 0)
            miniTitle.setShadowLayer(0f, 0f, 0f, 0)
        }
        castIco.tint = p.fgPrimary
        shuffleIco.tint = p.fgPrimary
        prevIco.tint = p.fgPrimary
        playIco.tint = p.fgPrimary
        nextIco.tint = p.fgPrimary
        repeatIco.tint = p.fgPrimary
        musicSeek.invalidate()
        musicAuraView.invalidate()
        // Battery & Charging
        batMini.applyTheme(p)
        batCard.applyTheme(p)
    }

    // =====================================================================================
    // 1. DOWNLOAD — Compact 112x34 pill + sleek 276x78 expanded card
    // =====================================================================================
    private var dlKey = ""
    private var dlPct = 0
    private var dlIndeterminate = false
    private val dismissedDl = HashSet<String>()
    private val dlIcon = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        background = roundBg(0x26FFFFFF, df(8f))
    }
    private val dlName = text("", 13f, bold = true)
    private val dlInfo = text("", 11f).apply { tag = "w" }
    private val dlBig = text("", 12f, bold = true).apply { setTextColor(GREEN) }
    private val dlBar = SlimProgressBar()
    private var dlAction: PendingIntent? = null
    private var dlDemoTimer: Runnable? = null
    private val dlPauseIco = Ico("pause", 30) { runCatching { dlAction?.send() } }
    private val dlCloseIco = Ico("close", 30) { dismissDl() }

    private val ring by lazy {
        Ring().apply {
            setOnClickListener { island.card(dlCard, 78, 5500, if (pal.isSoftFluid) 0 else BLACK, 276) }
            setOnLongClickListener { dismissDl(); true }
        }
    }
    private val dlCard by lazy {
        val names = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(10), 0, d(6), 0)
            addView(dlName, LinearLayout.LayoutParams(-1, -2))
            addView(
                row(dlInfo, dlBig).apply { setPadding(0, d(2), 0, 0) },
                LinearLayout.LayoutParams(-1, -2)
            )
            tag = "w"
        }
        val top = row(dlIcon, names, dlPauseIco, dlCloseIco)
        top.getChildAt(0).layoutParams = LinearLayout.LayoutParams(d(34), d(34))
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(12), d(10), d(10), d(10))
            addView(top, LinearLayout.LayoutParams(-1, -2))
            addView(dlBar, LinearLayout.LayoutParams(-1, d(8)).apply { topMargin = d(8) })
        }
    }

    private inner class SlimProgressBar : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), d(8))
        override fun onDraw(c: Canvas) {
            val barH = df(4f)
            val top = (height - barH) * 0.5f
            val r = barH * 0.5f
            rect.set(0f, top, width.toFloat(), top + barH)
            p.color = pal.ringTrack
            c.drawRoundRect(rect, r, r, p)
            val frac = (if (dlIndeterminate) 0.35f else dlPct / 100f).coerceIn(0f, 1f)
            if (frac > 0.01f) {
                rect.set(0f, top, max(barH, width * frac), top + barH)
                p.color = GREEN
                c.drawRoundRect(rect, r, r, p)
            }
        }
    }

    private inner class Ring : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val part = Path()
        override fun onDraw(c: Canvas) {
            val m = df(3f)
            val r = max(1f, height / 2f - m)
            path.reset(); path.addRoundRect(m, m, width - m, height - m, r, r, Path.Direction.CW)
            p.style = Paint.Style.STROKE; p.strokeWidth = df(2.2f); p.strokeCap = Paint.Cap.ROUND
            p.color = pal.ringTrack; c.drawPath(path, p)
            val pm = PathMeasure(path, false); part.reset()
            pm.getSegment(0f, pm.length * dlPct.coerceIn(0, 100) / 100f, part, true)
            p.color = GREEN; c.drawPath(part, p)

            // Crisp small downward arrow + percentage inside compact 112x34 pill
            p.style = Paint.Style.FILL; p.color = pal.fgPrimary; p.textAlign = Paint.Align.CENTER
            p.textSize = df(12f); p.isFakeBoldText = true
            val cy = height / 2f - (p.ascent() + p.descent()) / 2f
            c.drawText("↓", df(18f), cy, p)
        }
    }

    val shownKey: String get() = when (island.shown) {
        mini -> "music_mini"; musicCard -> "music_card"; ring -> "dl_mini"; dlCard -> "dl_card"
        torchMini -> "torch_mini"; torchCard -> "torch_card"
        batMini -> "bat_mini"; batCard -> "bat_card"
        else -> if (island.shown is BtView) "bt" else ""
    }
    val ringShown get() = island.shown === ring
    val percent get() = if (dlIndeterminate) "…" else "$dlPct%"
    private fun showRing() { ring.invalidate(); island.card(ring, 34, null, if (pal.isSoftFluid) 0 else BLACK, 114) }
    private fun dismissDl() {
        dlDemoTimer?.let { h.removeCallbacks(it) }; dlDemoTimer = null
        dismissedDl.add(dlKey); dlKey = ""
        island.close(); restoreActive()
    }

    fun download(key: String, name: String, site: String, info: String, pct: Int, icon: android.graphics.drawable.Drawable?, action: PendingIntent?) {
        if (key in dismissedDl) return
        val fresh = key != dlKey
        dlKey = key; dlIndeterminate = pct < 0; dlPct = pct.coerceIn(0, 100); dlAction = action
        dlName.text = name.ifBlank { "Downloading…" }
        dlInfo.text = info.ifEmpty { site }
        dlBig.text = if (pct < 0) "" else "$dlPct%"
        if (icon != null) dlIcon.setImageDrawable(icon) else dlIcon.setImageResource(R.drawable.ic_doc)
        dlBar.invalidate(); ring.invalidate(); island.refresh()
        if (fresh && !replying) showRing()
    }

    fun downloadGone(key: String) {
        dismissedDl.remove(key)
        if (key != dlKey) return
        dlKey = ""
        if (island.shown === ring || island.shown === dlCard) { island.close(); restoreActive() }
    }

    fun showDemoDownload() {
        dlDemoTimer?.let { h.removeCallbacks(it) }
        dismissedDl.remove("demo_dl")
        var p = 24
        download("demo_dl", "AndroidIsland_v2.3.apk", "github.com", "8.6 MB / 35.8 MB", p, null, null)
        val step = object : Runnable {
            override fun run() {
                if (dlKey != "demo_dl") return
                p = (p + 6).coerceAtMost(100)
                val mb = String.format("%.1f MB / 35.8 MB", p * 0.358f)
                download("demo_dl", "AndroidIsland_v2.3.apk", "github.com", mb, p, null, null)
                if (p < 100) h.postDelayed(this, 350)
                else h.postDelayed({ downloadGone("demo_dl") }, 1400)
            }
        }
        dlDemoTimer = step
        h.postDelayed(step, 350)
    }

    // =====================================================================================
    // 2. FLASHLIGHT — Fixed Camera2 callback, reliable TorchSlider, mini active pill
    // =====================================================================================
    private val cam: CameraManager? = runCatching { ctx.getSystemService(CameraManager::class.java) }.getOrNull()
    private var torchId = ""
    private var torchOn = false
    private var torchDemo = false
    private val torchBar = TorchSlider()
    private val torchOffBtn = PowerBtn { turnTorchOff() }

    private val torchMiniIcon = object : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(d(16), d(16))
        override fun onDraw(c: Canvas) {
            drawFlashGlyph(c, width / 2f, height / 2f, min(width, height) * 0.44f, AMBER, p)
        }
    }
    private val torchMiniLbl = text("Flash", 12f, bold = true)
    private val torchMini by lazy {
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(d(12), 0, d(12), 0)
            addView(torchMiniIcon, LinearLayout.LayoutParams(d(16), d(16)))
            addView(torchMiniLbl, LinearLayout.LayoutParams(-2, -2).apply { marginStart = d(6) })
            setOnClickListener { showTorchCard() }
        }
    }

    private val torchCard by lazy {
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(10), d(9), d(10), d(9))
            addView(torchBar, LinearLayout.LayoutParams(0, d(44), 1f))
            addView(torchOffBtn, LinearLayout.LayoutParams(d(44), d(44)).apply { marginStart = d(10) })
        }
    }

    private fun findFlashCameraId(): String? {
        val cm = cam ?: return null
        return runCatching {
            val ids = cm.cameraIdList
            // Prefer back-facing camera with flash unit
            ids.firstOrNull { id ->
                val ch = cm.getCameraCharacteristics(id)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    private fun maxStrengthFor(id: String): Int {
        if (Build.VERSION.SDK_INT < 33) return 1
        return runCatching {
            cam?.getCameraCharacteristics(id)
                ?.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
        }.getOrDefault(1).coerceAtLeast(1)
    }

    private fun currentStrengthFor(id: String, maxLvl: Int): Int {
        if (Build.VERSION.SDK_INT < 33 || maxLvl <= 1) return maxLvl
        return runCatching { cam?.getTorchStrengthLevel(id) ?: maxLvl }.getOrDefault(maxLvl).coerceIn(1, maxLvl)
    }

    private fun updateTorchMiniLabel() {
        torchMiniLbl.text = if (torchBar.maxLevel > 1) {
            val pct = (torchBar.level * 100f / torchBar.maxLevel).roundToInt().coerceIn(1, 100)
            "Flash · $pct%"
        } else "Flash · ON"
    }

    private fun showTorchCard() {
        updateTorchMiniLabel()
        torchBar.invalidate()
        island.card(torchCard, 62, 6000, if (pal.isSoftFluid) 0 else 0xCC302C3C.toInt(), 296)
    }

    private fun showTorchMini() {
        updateTorchMiniLabel()
        island.card(torchMini, 34, null, if (pal.isSoftFluid) 0 else BLACK, 126)
    }

    private fun turnTorchOff() {
        torchOn = false
        torchDemo = false
        val id = torchId.ifEmpty { findFlashCameraId().orEmpty() }
        if (id.isNotEmpty()) runCatching { cam?.setTorchMode(id, false) }
        if (island.shown === torchCard || island.shown === torchMini) {
            island.close()
            restoreActive()
        }
    }

    /** Public toggle for Settings test button: turns on/off real device flashlight (or shows slider preview). */
    fun toggleRealTorch() {
        val cm = cam
        val id = torchId.ifEmpty { findFlashCameraId().orEmpty() }
        if (cm == null || id.isEmpty()) {
            // No flash hardware (e.g. emulator): run interactive preview slider
            torchDemo = !torchDemo
            torchOn = torchDemo
            if (torchDemo) {
                torchBar.maxLevel = 5; torchBar.level = 3; torchBar.syncFrac()
                showTorchCard()
            } else turnTorchOff()
            return
        }
        torchId = id
        val next = !torchOn
        val ok = runCatching { cm.setTorchMode(id, next) }.isSuccess
        if (!ok) {
            Toast.makeText(ctx, "Camera flash is busy right now", Toast.LENGTH_SHORT).show()
            return
        }
        // In case an OEM delays the callback, update UI immediately too
        if (next) {
            torchOn = true
            torchBar.maxLevel = maxStrengthFor(id)
            torchBar.level = currentStrengthFor(id, torchBar.maxLevel)
            torchBar.syncFrac()
            showTorchCard()
        } else {
            turnTorchOff()
        }
    }

    private val flashPath = Path()
    private fun drawFlashGlyph(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, p: Paint) {
        val g = ctx.getDrawable(R.drawable.ic_flash)!!.mutate()
        g.setTint(color)
        val h = (r * 1.25f).toInt()
        g.setBounds(cx.toInt() - h, cy.toInt() - h, cx.toInt() + h, cy.toInt() + h); g.draw(c)
    }

    private inner class PowerBtn(private val onClick: () -> Unit) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arc = RectF()
        init { setOnClickListener { onClick() } }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(d(44), d(44))
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val rad = min(cx, cy)
            p.style = Paint.Style.FILL
            p.color = if (pal.isSoftFluid) pal.chipBg else Color.WHITE
            c.drawCircle(cx, cy, rad, p)
            if (pal.isSoftFluid && pal.chipStroke != 0) {
                p.style = Paint.Style.STROKE; p.strokeWidth = df(1f); p.color = pal.chipStroke
                c.drawCircle(cx, cy, rad - df(0.5f), p)
            }
            val fg = if (pal.isSoftFluid) pal.fgPrimary else Color.BLACK
            p.style = Paint.Style.STROKE; p.strokeWidth = df(2.2f); p.strokeCap = Paint.Cap.ROUND; p.color = fg
            val ir = rad * 0.36f
            arc.set(cx - ir, cy - ir, cx + ir, cy + ir)
            c.drawArc(arc, -55f, 290f, false, p)
            c.drawLine(cx, cy - ir * 1.15f, cx, cy - ir * 0.15f, p)
        }
    }

    private inner class TorchSlider : View(ctx) {
        var maxLevel = 1
        var level = 1
        var isScrubbing = false
            private set
        private var visualFrac = 1f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val clip = Path()

        fun syncFrac() {
            visualFrac = if (maxLevel > 1) (level.toFloat() / maxLevel).coerceIn(0.12f, 1f) else 1f
            invalidate()
        }

        override fun onMeasure(w: Int, h: Int) {
            val mw = MeasureSpec.getSize(w).coerceAtLeast(d(120))
            setMeasuredDimension(mw, d(44))
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 2f || h <= 2f) return
            val r = h / 2f

            // Track
            rect.set(0f, 0f, w, h)
            p.style = Paint.Style.FILL
            p.color = pal.volTrackBg
            c.drawRoundRect(rect, r, r, p)

            // Filled luminous bar (clipped cleanly to pill)
            val fillW = max(h, w * visualFrac.coerceIn(0f, 1f))
            c.save()
            clip.reset(); clip.addRoundRect(rect, r, r, Path.Direction.CW); c.clipPath(clip)
            p.color = pal.volFillBg
            c.drawRoundRect(0f, 0f, fillW, h, r, r, p)
            c.restore()

            // Crisp vector flashlight icon on left
            drawFlashGlyph(c, h * 0.50f, h * 0.52f, h * 0.24f, pal.volIconOnFill, p)

            // Subtle level / hint label
            val label = when {
                visualFrac < 0.08f -> "Release to turn off"
                maxLevel > 1 -> "${(visualFrac * 100f).roundToInt().coerceIn(1, 100)}%"
                isScrubbing && visualFrac < 0.32f -> "Release to turn off"
                else -> "ON · Slide ← Off"
            }
            p.style = Paint.Style.FILL
            p.textSize = df(11.5f); p.isFakeBoldText = true; p.textAlign = Paint.Align.RIGHT
            p.color = if (fillW > w * 0.62f) pal.volIconOnFill else pal.volIconOnTrack
            val ty = h * 0.5f - (p.ascent() + p.descent()) * 0.5f
            c.drawText(label, w - df(14f), ty, p)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
            val w = width.toFloat().coerceAtLeast(1f)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isScrubbing = true
                    island.hold()
                    updateFromX(e.x, w)
                }
                MotionEvent.ACTION_MOVE -> {
                    updateFromX(e.x, w)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isScrubbing = false
                    if ((maxLevel > 1 && visualFrac < 0.08f) || (maxLevel <= 1 && visualFrac < 0.32f)) {
                        turnTorchOff()
                    } else {
                        if (maxLevel <= 1) syncFrac()
                        island.release(6000)
                    }
                }
            }
            return true
        }

        private fun updateFromX(x: Float, w: Float) {
            val f = (x / w).coerceIn(0f, 1f)
            visualFrac = f
            if (maxLevel > 1) {
                val target = (f * maxLevel).roundToInt().coerceIn(1, maxLevel)
                if (target != level && f >= 0.08f) {
                    level = target
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (!torchDemo && Build.VERSION.SDK_INT >= 33 && torchId.isNotEmpty()) {
                        runCatching { cam?.turnOnTorchWithStrengthLevel(torchId, level) }
                    }
                    updateTorchMiniLabel()
                }
            }
            invalidate()
        }
    }

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, on: Boolean) {
            // Only track cameras that actually have a flash unit
            val hasFlash = runCatching {
                cam?.getCameraCharacteristics(id)?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }.getOrDefault(false)
            if (!hasFlash && id != torchId) return
            if (torchBar.isScrubbing) return

            if (on) {
                torchId = id
                torchOn = true
                torchDemo = false
                torchBar.maxLevel = maxStrengthFor(id)
                torchBar.level = currentStrengthFor(id, torchBar.maxLevel)
                torchBar.syncFrac()
                if (!replying) showTorchCard()
            } else if (id == torchId || torchId.isEmpty()) {
                torchOn = false
                if (island.shown === torchCard || island.shown === torchMini) {
                    island.close()
                    restoreActive()
                }
            }
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            if (cameraId != torchId || torchBar.isScrubbing) return
            torchBar.maxLevel = maxStrengthFor(cameraId)
            torchBar.level = newStrengthLevel.coerceIn(1, torchBar.maxLevel)
            torchBar.syncFrac()
            updateTorchMiniLabel()
        }
    }

    // =====================================================================================
    // 3. QUICK REPLY — Fixed RemoteInput + Android 14+ PendingIntent + IME Keyboard Focus
    // =====================================================================================
    private var replyInputRef: EditText? = null

    private inner class BtView(private val kind: Int, private val battery: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val start = android.os.SystemClock.uptimeMillis()
        override fun onDraw(c: Canvas) {
            val t = (android.os.SystemClock.uptimeMillis() - start) / 1000f
            val cy = height / 2f
            val icon = df(12f)
            c.save(); c.translate(df(22f), cy)
            val pop = min(1f, t * 3f); c.scale(pop, pop)
            p.shader = null; p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = df(2f); p.strokeCap = Paint.Cap.ROUND
            when (kind) {
                1 -> ctx.getDrawable(R.drawable.ic_headphone)!!.run {
                    val r = icon.toInt(); setBounds(-r, -r, r, r); draw(c) }
                2 -> { c.drawRoundRect(-icon * .6f, -icon, icon * .6f, icon, df(4f), df(4f), p); c.drawCircle(0f, icon * .35f, icon * .3f, p); c.drawCircle(0f, -icon * .45f, df(1f), p) }
                3 -> { c.drawRoundRect(-icon * .65f, -icon * .65f, icon * .65f, icon * .65f, df(4f), df(4f), p)
                    c.drawLine(-icon * .3f, -icon, icon * .3f, -icon, p); c.drawLine(-icon * .3f, icon, icon * .3f, icon, p) }
                else -> { val q = Path(); q.moveTo(-icon * .45f, -icon * .45f); q.lineTo(icon * .45f, icon * .45f); q.lineTo(0f, icon * .85f)
                    q.lineTo(0f, -icon * .85f); q.lineTo(icon * .45f, -icon * .45f); q.lineTo(-icon * .45f, icon * .45f); c.drawPath(q, p) }
            }
            c.restore()
            val rr = (height / 2f - df(4f)).coerceAtLeast(df(8f))
            val col = if (battery in 0..20) 0xFFFF5A5A.toInt() else GREEN
            drawPercentRing(c, width - rr - df(6f), cy, rr, if (battery < 0) 0f else battery * min(1f, t * 2f),
                if (battery < 0) "--" else "$battery", col, Color.WHITE, p)
            if (t < 0.6f) postInvalidateOnAnimation()
        }
    }

    fun bluetooth(kind: Int, battery: Int) {
        if (replying) return
        island.card(BtView(kind, battery), 34, 4500, if (pal.isSoftFluid) 0 else BLACK, 220)
    }

    fun reply(item: Item) {
        if (!item.canReply) return
        val soft = pal.isSoftFluid
        val fg = if (soft) pal.fgPrimary else Color.BLACK
        val inputBg = if (soft) pal.replyInputBg else 0x16000000
        val hintCol = if (soft) pal.replyHint else 0xFF77777F.toInt()
        val accent = 0xFF3D9BFF.toInt()

        lateinit var doSend: () -> Unit

        val input = EditText(ctx).apply {
            hint = "Reply to ${item.sender.ifBlank { item.app }}…"
            textSize = 13.5f
            setTextColor(fg)
            setHintTextColor(hintCol)
            isSingleLine = true
            isFocusable = true
            isFocusableInTouchMode = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = null
            setPadding(d(16), 0, d(10), 0)
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND ||
                    (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    doSend(); true
                } else false
            }
        }
        replyInputRef = input

        val sendBtn = SendBtn(accent) { doSend() }
        var sent = false
        doSend = {
            val s = input.text.toString().trim()
            if (s.isNotEmpty() && !sent) {
                if (sendReplyPayload(item, s)) {
                    sent = true
                    if (S.bool("hidesys", true)) NotifListener.cancelKey(item.sbnKey)
                    sendBtn.playSent()
                    input.animate().alpha(0f).translationX(df(24f)).setDuration(280)
                        .setInterpolator(android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f))
                        .withEndAction { input.setText(""); input.hint = "Sent"; input.translationX = -df(12f)
                            input.animate().alpha(1f).translationX(0f).setDuration(280).start() }.start()
                    h.postDelayed({ if (replyInputRef === input) closeReply() }, 1100)
                } else {
                    Toast.makeText(ctx, "Couldn't send reply — open the app to reply", Toast.LENGTH_SHORT).show()
                }
            }
        }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { sendBtn.setReady(!s.isNullOrBlank()) }
            override fun afterTextChanged(e: android.text.Editable?) {}
        })

        val closeBtn = Ico("close", 30) { closeReply() }.apply { tint = fg }

        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(text(item.sender.ifBlank { item.app }, 13.5f, bold = true).apply { setTextColor(fg) },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(closeBtn, LinearLayout.LayoutParams(d(30), d(30)))
        }
        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = roundBg(inputBg, df(23f), d(1), 0x553D9BFF)
            setPadding(0, d(4), d(4), d(4))
            addView(input, LinearLayout.LayoutParams(0, d(38), 1f))
            addView(sendBtn, LinearLayout.LayoutParams(d(38), d(38)))
        }
        val cardView = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(12), d(8), d(12), d(10))
            // same kind of soft colour wash as the battery island, in blue
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0x403D9BFF, 0x1A6FC3FF, 0x2E3D9BFF)
            ).apply { cornerRadius = df(S.int("cr_card", 24).toFloat()) }
            addView(headerRow.apply { setPadding(d(4), 0, 0, 0) }, LinearLayout.LayoutParams(-1, -2))
            addView(inputRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(6) })
        }

        replying = true
        island.card(cardView, 104, null, if (soft) 0 else 0xF2F4F8FF.toInt(), 328)
        island.focus(true)
        inputRow.alpha = 0f; inputRow.translationY = df(10f)
        inputRow.animate().alpha(1f).translationY(0f).setStartDelay(80).setDuration(420)
            .setInterpolator(android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)).start()
        // Show IME reliably once window focus arrives (and retry once for slower OEM WMs)
        val showIme = {
            if (replying && replyInputRef === input) {
                input.requestFocus()
                val imm = ctx.getSystemService(InputMethodManager::class.java)
                imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        h.postDelayed(showIme, 120)
        h.postDelayed(showIme, 320)
    }

    /** Round send button: dim until there is text; the plane flies off and a check draws itself. */
    private inner class SendBtn(private val color: Int, private val onClick: () -> Unit) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val plane = ctx.getDrawable(R.drawable.ic_send)!!.mutate()
        private var ready = 0f
        private var sent = 0f
        private var anim: android.animation.ValueAnimator? = null
        private val ease = android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)

        init {
            contentDescription = "Send"
            setOnClickListener { onClick() }
        }

        private fun run(from: Float, to: Float, ms: Long, set: (Float) -> Unit) =
            android.animation.ValueAnimator.ofFloat(from, to).apply {
                duration = ms; interpolator = ease
                addUpdateListener { set(it.animatedValue as Float); invalidate() }
                start()
            }

        fun setReady(on: Boolean) {
            if (sent > 0f) return
            anim?.cancel()
            anim = run(ready, if (on) 1f else 0f, 260) { ready = it }
        }

        fun playSent() {
            anim?.cancel(); ready = 1f
            anim = run(0f, 1f, 620) { sent = it }
        }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val r = width / 2f * (0.88f + 0.12f * ready)
            p.style = Paint.Style.FILL
            p.color = (color and 0x00FFFFFF) or ((110 + 145 * ready).toInt() shl 24)
            c.drawCircle(cx, cy, r, p)

            val fly = (sent / 0.45f).coerceIn(0f, 1f)
            if (fly < 1f) {
                val s = df(9f)
                c.save(); c.translate(cx + fly * df(22f), cy - fly * df(22f))
                plane.setBounds(-s.toInt(), -s.toInt(), s.toInt(), s.toInt())
                plane.alpha = (255 * (1f - fly)).toInt()
                plane.draw(c); c.restore()
            }
            val t = ((sent - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (t > 0f) {
                val full = Path().apply { moveTo(cx - df(7f), cy); lineTo(cx - df(2f), cy + df(5f)); lineTo(cx + df(8f), cy - df(5f)) }
                val pm = PathMeasure(full, false); val part = Path()
                pm.getSegment(0f, pm.length * t, part, true)
                p.style = Paint.Style.STROKE; p.strokeWidth = df(2.4f); p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND; p.color = Color.WHITE
                c.drawPath(part, p)
            }
        }
    }

    private fun sendReplyPayload(item: Item, text: String): Boolean {
        item.onDemoReply?.let { it(text); return true }
        val action = item.reply ?: return false
        val inputs = action.remoteInputs ?: return false
        val intent = Intent()
        val extras = Bundle()
        inputs.forEach { extras.putCharSequence(it.resultKey, text) }
        RemoteInput.addResultsToIntent(inputs, intent, extras)
        if (Build.VERSION.SDK_INT >= 28) {
            RemoteInput.setResultsSource(intent, RemoteInput.SOURCE_FREE_FORM_INPUT)
        }
        return if (Build.VERSION.SDK_INT >= 34) {
            runCatching {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                action.actionIntent.send(ctx, 0, intent, null, null, null, opts)
            }.isSuccess || runCatching { action.actionIntent.send(ctx, 0, intent) }.isSuccess
        } else {
            runCatching { action.actionIntent.send(ctx, 0, intent) }.isSuccess
        }
    }

    fun closeReply() {
        if (!replying) return
        replyInputRef?.let { inp ->
            runCatching {
                ctx.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(inp.windowToken, 0)
            }
        }
        replyInputRef = null
        replying = false
        island.focus(false)
        island.close()
        restoreActive()
    }

    // =====================================================================================
    // 4. MUSIC PLAYER — Exact Image 2 Sleek Design + Soft Fluid Blend (Zero Lag!)
    // =====================================================================================
    private var player: MediaController? = null
    private var dismissedTrack = ""
    private var lastMediaKey = ""
    private var big = false
    private var demoMusic = false
    private var demoPlaying = false
    private var demoPosSec = 19
    private var demoDurSec = 227 // 03:47
    private var auraColorA = 0x00000000
    private var auraColorB = 0x00000000

    val isScrubbing: Boolean get() = musicSeek.scrubbing || torchBar.isScrubbing
    val isMusicShown: Boolean get() = island.shown === musicCard || island.shown === mini
    val isMusicExpanded: Boolean get() = island.shown === musicCard
    val isBatteryExpanded: Boolean get() = island.shown === batCard

    /** Dismisses whichever card is currently displayed (used by swipe-up & punch-hole tap). */
    fun dismissShown() {
        when (island.shown) {
            musicCard, mini -> {
                dismissedTrack = title.text.toString()
                demoMusic = false
                demoPlaying = false
                h.removeCallbacks(tick)
                island.close()
            }
            ring, dlCard -> dismissDl()
            torchCard, torchMini -> turnTorchOff()
            batCard, batMini -> dismissBattery()
            else -> {
                if (replying) closeReply() else island.close()
            }
        }
    }

    fun collapseBatteryIfExpanded() {
        if (island.shown === batCard) {
            stopBatDemo()
            if (batState.charging && S.bool("bat_keep", true) && !batState.isDemo) showBatteryMini(playMorph = false, persist = true)
            else dismissBattery()
        }
    }

    /** Collapses expanded music card to mini pill (or closes demo music). */
    fun collapseMusicIfExpanded() {
        if (island.shown === musicCard) {
            if (demoMusic) dismissShown() else showMusic(false)
        }
    }

    private val musicAuraView = object : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var cacheW = -1
        private var cacheH = -1
        private var cacheKey = 0
        override fun onDraw(c: Canvas) {
            if (!pal.isSoftFluid) {
                c.drawColor(pal.musicScrim)
                return
            }
            if (auraColorA == 0 && auraColorB == 0) return
            val key = auraColorA * 31 + auraColorB
            if (width != cacheW || height != cacheH || key != cacheKey) {
                cacheW = width; cacheH = height; cacheKey = key
                // Ultra-subtle static ambient color wash (~15% alpha) so real Soft Fluid wallpaper still glows through!
                p.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(auraColorA, 0x00000000, auraColorB),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }
    }

    private fun cover(r: Int) = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        background = roundBg(0xFF3A3A44.toInt(), df(r.toFloat()))
    }
    private val thumb = cover(12)
    private val miniThumb = cover(12)
    private val title = text("", 16.5f, bold = true)
    private val miniTitle = text("", 12f, bold = true)
    private val artist = text("", 12.5f)
    private val time = text("00:00", 11.5f)
    private val total = text("00:00", 11.5f)

    private val castIco = Ico("cast", 36) {
        runCatching {
            ctx.startActivity(
                Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
                    .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", player?.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }.apply { alpha = 0.88f }

    private var shuffleOn = true
    private var repeatOn = false
    private val shuffleIco = Ico("shuffle", 38) {
        shuffleOn = !shuffleOn
        it.alpha = if (shuffleOn) 0.92f else 0.45f
        if (!demoMusic) custom("shuffle")
    }.apply { alpha = 0.92f }

    private val prevIco = Ico("prev", 40) {
        if (demoMusic) { demoPosSec = 0; updateDemoTime() }
        else player?.transportControls?.skipToPrevious()
    }
    private val playIco = Ico("pause", 46) {
        if (demoMusic) {
            demoPlaying = !demoPlaying
            it.kind = if (demoPlaying) "pause" else "play"
        } else {
            player?.let { p ->
                val wasPlaying = playing()
                it.kind = if (wasPlaying) "play" else "pause"
                if (wasPlaying) p.transportControls.pause() else p.transportControls.play()
            }
        }
    }
    private val nextIco = Ico("next", 40) {
        if (demoMusic) { demoPosSec = 0; updateDemoTime() }
        else player?.transportControls?.skipToNext()
    }
    private val repeatIco = Ico("repeat", 38) {
        repeatOn = !repeatOn
        it.alpha = if (repeatOn) 0.92f else 0.45f
        if (!demoMusic) custom("repeat")
    }.apply { alpha = 0.45f }

    private val musicSeek = MusicSeekBar()

    private inner class MusicSeekBar : View(ctx) {
        var progress = 0f // 0..1
        var scrubbing = false
            private set
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val glowMatrix = Matrix()
        private val glowShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(0xE6FFFFFF.toInt(), 0x55FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        private val fillMatrix = Matrix()
        private val darkFillShader = LinearGradient(0f, 0f, 1f, 0f, 0x80FFFFFF.toInt(), 0xF8FFFFFF.toInt(), Shader.TileMode.CLAMP)
        private val lightFillShader = LinearGradient(0f, 0f, 1f, 0f, 0x801A1038.toInt(), 0xF01A1038.toInt(), Shader.TileMode.CLAMP)
        private var cacheW = -1f
        private var cacheDark = true

        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), d(26))

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 4f) return
            val padX = df(6f)
            val usableW = (w - 2f * padX).coerceAtLeast(1f)
            val barH = df(4.4f)
            val top = (h - barH) * 0.5f
            val r = barH * 0.5f

            val darkMode = !pal.isSoftFluid || pal.isDark
            if (cacheW != usableW || cacheDark != darkMode) {
                cacheW = usableW; cacheDark = darkMode
                trackPaint.color = if (darkMode) 0x38FFFFFF else 0x261A1038
                tipPaint.color = if (darkMode) Color.WHITE else 0xFF1A1038.toInt()
            }

            // Unfilled slim rounded track
            rect.set(padX, top, padX + usableW, top + barH)
            c.drawRoundRect(rect, r, r, trackPaint)

            // Filled luminous progress bar (matching Image 2 glowing playhead, zero allocations!)
            val f = progress.coerceIn(0f, 1f)
            val fillEnd = padX + usableW * f
            if (f > 0.002f) {
                val span = max(barH, fillEnd - padX)
                val sh = if (darkMode) darkFillShader else lightFillShader
                fillMatrix.reset()
                fillMatrix.setScale(span, 1f)
                fillMatrix.postTranslate(padX, 0f)
                sh.setLocalMatrix(fillMatrix)
                fillPaint.shader = sh
                rect.set(padX, top, padX + span, top + barH)
                c.drawRoundRect(rect, r, r, fillPaint)
            }

            // Soft glowing playhead pill cap (zero BlurMaskFilter -> pure RadialGradient!)
            val headX = fillEnd.coerceIn(padX + df(4f), padX + usableW - df(4f))
            val cy = h * 0.5f
            if (darkMode) {
                glowMatrix.reset()
                glowMatrix.setScale(df(14f), df(9f))
                glowMatrix.postTranslate(headX, cy)
                glowShader.setLocalMatrix(glowMatrix)
                glowPaint.shader = glowShader
                c.drawOval(headX - df(14f), cy - df(9f), headX + df(14f), cy + df(9f), glowPaint)
            }
            val capW = df(if (scrubbing) 14f else 10f)
            val capH = df(if (scrubbing) 6.5f else 5.2f)
            rect.set(headX - capW * 0.5f, cy - capH * 0.5f, headX + capW * 0.5f, cy + capH * 0.5f)
            c.drawRoundRect(rect, capH * 0.5f, capH * 0.5f, tipPaint)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
            val padX = df(6f)
            val usableW = (width - 2f * padX).coerceAtLeast(1f)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    scrubbing = true
                    island.hold()
                    updateFrac(e.x, padX, usableW)
                }
                MotionEvent.ACTION_MOVE -> {
                    updateFrac(e.x, padX, usableW)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    scrubbing = false
                    updateFrac(e.x, padX, usableW)
                    if (demoMusic) {
                        demoPosSec = (progress * demoDurSec).roundToInt()
                        updateDemoTime()
                    } else {
                        val durMs = player?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                        if (durMs > 0L) player?.transportControls?.seekTo((progress * durMs).toLong())
                    }
                    invalidate()
                    island.release(7000)
                }
            }
            return true
        }

        private fun updateFrac(x: Float, padX: Float, usableW: Float) {
            progress = ((x - padX) / usableW).coerceIn(0f, 1f)
            val durSec = if (demoMusic) demoDurSec else ((player?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L) / 1000L).toInt()
            if (durSec > 0) time.text = fmtMMSS((progress * durSec).roundToInt())
            invalidate()
        }
    }

    private fun fmtMMSS(sec: Int): String {
        val s = sec.coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    private var tintFor: Any? = null
    private var tintA = 0xFF1F7A78.toInt()
    private var tintB = 0xFF7A2430.toInt()
    private fun tint(): Int {
        val d = thumb.drawable ?: return -1
        if (d !== tintFor) {
            tintFor = d
            val bm = android.graphics.Bitmap.createBitmap(2, 1, android.graphics.Bitmap.Config.ARGB_8888)
            val old = d.copyBounds(); d.setBounds(0, 0, 2, 1); d.draw(Canvas(bm)); d.bounds = old
            fun vivid(c: Int): Int {
                val hsv = FloatArray(3); android.graphics.Color.colorToHSV(c, hsv)
                if (hsv[1] > 0.08f) hsv[1] = max(hsv[1], 0.65f)
                hsv[2] = max(hsv[2], 0.55f); return android.graphics.Color.HSVToColor(hsv)
            }
            tintA = vivid(bm.getPixel(0, 0)); tintB = vivid(bm.getPixel(1, 0))
        }
        return androidx_blend(tintA)
    }
    private fun androidx_blend(c: Int): Int {
        fun m(v: Int) = v + (255 - v) / 2
        return android.graphics.Color.rgb(m(c shr 16 and 255), m(c shr 8 and 255), m(c and 255))
    }

    private fun progress(): Float {
        val st = player?.playbackState ?: return 0f
        val len = player?.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        if (len <= 0L) return 0f
        val moving = st.state == android.media.session.PlaybackState.STATE_PLAYING
        val extra = if (moving) ((android.os.SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong() else 0L
        return ((st.position + extra).toFloat() / len).coerceIn(0f, 1f)
    }

    /** Album-coloured glows drifting along the bottom of the full music card. */
    private inner class Glow : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) {
            tint()
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
            val t = android.os.SystemClock.uptimeMillis() / 1600.0
            val clip = Path().apply { val r = df(S.int("cr_card", 24).toFloat()); addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW) }
            c.save(); c.clipPath(clip)
            for ((i, col) in listOf(tintA, tintB).withIndex()) {
                val x = w * (0.25f + 0.5f * i + 0.18f * Math.sin(t + i * 3.14).toFloat())
                p.shader = android.graphics.RadialGradient(x, h * 1.05f, w * 0.55f, col and 0x00FFFFFF or (0xA0 shl 24), col and 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, h, p)
            }
            c.restore()
        }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Art corners follow the island / card corner radius. */
    private fun follow(v: View, radiusDp: () -> Int) {
        v.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, o: android.graphics.Outline) =
                o.setRoundRect(0, 0, view.width, view.height, df(radiusDp().toFloat()))
        }
        v.clipToOutline = true
    }

    private inner class Wave : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        override fun onDraw(c: Canvas) {
            val on = demoPlaying || player?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
            val t = android.os.SystemClock.uptimeMillis() / 1000.0
            p.color = tint(); p.strokeWidth = width / 14f
            for (i in 0..5) {
                val v = if (on) 0.5 + 0.3 * Math.sin(t * 7 + i * 1.3) + 0.2 * Math.sin(t * 11 + i * 2.1) else 0.08
                val half = (v * (height - p.strokeWidth) / 2).toFloat()
                val x = width * (i + 0.5f) / 6
                c.drawLine(x, height / 2f - half, x, height / 2f + half, p)
            }
            if (isShown) { postInvalidateDelayed(if (on) 16L else 250L); mini.invalidate() }
        }
    }

    private val mini: LinearLayout by lazy {
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(6), 0, d(12), 0)
            addView(miniThumb, LinearLayout.LayoutParams(d(24), d(24)))
            addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            addView(Wave(), LinearLayout.LayoutParams(d(24), d(18)))
            setOnClickListener { showMusic(true) }
        }
    }

    private fun custom(word: String) {
        val a = player?.playbackState?.customActions?.firstOrNull {
            it.action.contains(word, true) || it.name.toString().contains(word, true)
        }
        if (a != null) player?.transportControls?.sendCustomAction(a, null)
        else Toast.makeText(ctx, "This player has no $word control", Toast.LENGTH_SHORT).show()
    }

    private val musicCard by lazy {
        // Exact Image 2 Header: 52dp album art + white circular play badge bottom-right · bold title + muted artist · crisp borderless Cast icon
        val badge = Ico("play", 18) {}.apply {
            background = roundBg(Color.WHITE, df(9f))
            tint = 0xFF141418.toInt()
            isClickable = false
        }
        val coverWrap = FrameLayout(ctx).apply {
            addView(thumb, FrameLayout.LayoutParams(-1, -1))
            addView(badge, FrameLayout.LayoutParams(d(18), d(18), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, d(3), d(3))
            })
        }
        val names = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(12), 0, d(8), 0)
            addView(title, LinearLayout.LayoutParams(-1, -2))
            addView(artist, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(3) })
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(coverWrap, LinearLayout.LayoutParams(d(52), d(52)))
            addView(names, LinearLayout.LayoutParams(0, -2, 1f))
            addView(castIco, LinearLayout.LayoutParams(d(36), d(36)))
        }

        // Exact Image 2 Controls Row: NO circular backgrounds behind icons, crisp bold vectors evenly spaced!
        fun sp() = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }
        val keys = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(2), d(12), d(2), d(8))
            addView(shuffleIco, LinearLayout.LayoutParams(d(38), d(38)))
            addView(sp())
            addView(prevIco, LinearLayout.LayoutParams(d(40), d(40)))
            addView(sp())
            addView(playIco, LinearLayout.LayoutParams(d(46), d(46)))
            addView(sp())
            addView(nextIco, LinearLayout.LayoutParams(d(40), d(40)))
            addView(sp())
            addView(repeatIco, LinearLayout.LayoutParams(d(38), d(38)))
        }

        // Exact Image 2 Bottom Progress Row: 00:19 [glowing slim pill bar] 03:47
        val progRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(time, LinearLayout.LayoutParams(-2, -2))
            addView(musicSeek, LinearLayout.LayoutParams(0, d(26), 1f).apply { marginStart = d(8); marginEnd = d(8) })
            addView(total, LinearLayout.LayoutParams(-2, -2))
        }

        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(16), d(14), d(16), d(12))
            addView(head, LinearLayout.LayoutParams(-1, -2))
            addView(keys, LinearLayout.LayoutParams(-1, -2))
            addView(progRow, LinearLayout.LayoutParams(-1, -2))
        }

        head.setOnClickListener { showMusic(false) }
        FrameLayout(ctx).apply {
            addView(musicAuraView, FrameLayout.LayoutParams(-1, -1))
            addView(body, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private inner class Ico(k: String, private val sizeDp: Int = 40, private val onClick: (Ico) -> Unit) : View(ctx) {
        var kind = k
            set(v) { field = v; invalidate() }
        var tint = Color.WHITE
            set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tmpPath = Path()
        private val tmpRect = RectF()
        init {
            minimumWidth = d(sizeDp); minimumHeight = d(sizeDp)
            setOnClickListener {
                animate().cancel()
                scaleX = 0.84f; scaleY = 0.84f
                animate().scaleX(1f).scaleY(1f).setDuration(280).setInterpolator(android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)).start()
                onClick(this)
            }
        }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(d(sizeDp), d(sizeDp))
        override fun onDraw(c: Canvas) {
            val u = minOf(width, height) / 30f
            c.save()
            c.translate((width - 24 * u) / 2f, (height - 24 * u) / 2f); c.scale(u, u)
            p.color = tint; p.style = Paint.Style.FILL; p.strokeWidth = 2.1f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            fun tri(x: Float, y: Float, x2: Float, y2: Float) {
                tmpPath.reset(); tmpPath.moveTo(x, y); tmpPath.lineTo(x2, y2); tmpPath.lineTo(x, 2 * y2 - y); tmpPath.close()
                p.pathEffect = android.graphics.CornerPathEffect(2.6f); c.drawPath(tmpPath, p); p.pathEffect = null
            }
            fun line(vararg v: Float) {
                var i = 0
                while (i + 3 < v.size) { c.drawLine(v[i], v[i + 1], v[i + 2], v[i + 3], p); i += 2 }
            }
            when (kind) {
                "play" -> tri(7.5f, 4.5f, 20f, 12f)
                "pause" -> {
                    // Tall crisp rounded pause bars matching Image 2
                    tmpRect.set(6.2f, 2.5f, 9.6f, 21.5f); c.drawRoundRect(tmpRect, 1.7f, 1.7f, p)
                    tmpRect.set(14.4f, 2.5f, 17.8f, 21.5f); c.drawRoundRect(tmpRect, 1.7f, 1.7f, p)
                }
                "next" -> {
                    tri(4.5f, 4.5f, 16.5f, 12f)
                    tmpRect.set(17.2f, 4.5f, 20.0f, 19.5f); c.drawRoundRect(tmpRect, 1.4f, 1.4f, p)
                }
                "prev" -> {
                    tri(19.5f, 4.5f, 7.5f, 12f)
                    tmpRect.set(4.0f, 4.5f, 6.8f, 19.5f); c.drawRoundRect(tmpRect, 1.4f, 1.4f, p)
                }
                "shuffle" -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.0f
                    line(3f, 6.5f, 8.5f, 6.5f, 15.5f, 17.5f, 21f, 17.5f)
                    line(3f, 17.5f, 8.5f, 17.5f, 15.5f, 6.5f, 21f, 6.5f)
                    line(8.5f, 6.5f, 15.5f, 17.5f)
                    line(8.5f, 17.5f, 15.5f, 6.5f)
                    line(18f, 3.8f, 21f, 6.5f, 18f, 9.2f)
                    line(18f, 14.8f, 21f, 17.5f, 18f, 20.2f)
                }
                "repeat" -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.0f
                    line(4f, 11.5f, 4f, 7f, 20f, 7f)
                    line(17f, 4.2f, 20f, 7f, 17f, 9.8f)
                    line(20f, 12.5f, 20f, 17f, 4f, 17f)
                    line(7f, 14.2f, 4f, 17f, 7f, 19.8f)
                }
                "close" -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.1f
                    line(6.5f, 6.5f, 17.5f, 17.5f); line(17.5f, 6.5f, 6.5f, 17.5f)
                }
                else -> {
                    // Clean Cast screen outline + bottom-left wireless arcs (exact Image 2 top-right icon!)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 1.9f
                    tmpPath.reset()
                    tmpPath.moveTo(3f, 8.5f); tmpPath.lineTo(3f, 6.5f)
                    tmpPath.quadTo(3f, 4.5f, 5f, 4.5f)
                    tmpPath.lineTo(19f, 4.5f); tmpPath.quadTo(21f, 4.5f, 21f, 6.5f)
                    tmpPath.lineTo(21f, 17.5f); tmpPath.quadTo(21f, 19.5f, 19f, 19.5f)
                    tmpPath.lineTo(13.5f, 19.5f)
                    c.drawPath(tmpPath, p)
                    c.drawArc(0f, 16.5f, 6f, 22.5f, -90f, 90f, false, p)
                    c.drawArc(-3.5f, 13f, 9.5f, 26f, -90f, 90f, false, p)
                    p.style = Paint.Style.FILL
                    c.drawCircle(3.5f, 19.2f, 1.1f, p)
                }
            }
            c.restore()
        }
    }

    private fun playing() = demoPlaying || player?.playbackState?.state == PlaybackState.STATE_PLAYING

    private fun updateDemoTime() {
        time.text = fmtMMSS(demoPosSec)
        total.text = fmtMMSS(demoDurSec)
        if (!musicSeek.scrubbing) {
            musicSeek.progress = (demoPosSec.toFloat() / demoDurSec.coerceAtLeast(1)).coerceIn(0f, 1f)
            musicSeek.invalidate()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (island.shown !== musicCard) return
            if (demoMusic) {
                if (demoPlaying) demoPosSec = (demoPosSec + 1) % demoDurSec
                updateDemoTime()
                h.postDelayed(this, 1000)
                return
            }
            val st = player?.playbackState ?: return
            val now = st.position + if (playing()) ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong() else 0L
            val s = (now / 1000L).toInt().coerceAtLeast(0)
            val dur = ((player?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L) / 1000L).toInt().coerceAtLeast(1)
            time.text = fmtMMSS(s)
            total.text = fmtMMSS(dur)
            if (!musicSeek.scrubbing) {
                musicSeek.progress = (s.toFloat() / dur).coerceIn(0f, 1f)
                musicSeek.invalidate()
            }
            h.postDelayed(this, 1000)
        }
    }

    private fun extractAmbientTint(b: Bitmap?) {
        if (b == null || b.width < 2 || b.height < 2) {
            auraColorA = 0x26289098; auraColorB = 0x268C3058
            musicAuraView.invalidate()
            return
        }
        val tiny = runCatching { Bitmap.createScaledBitmap(b, 4, 4, true) }.getOrNull() ?: return
        val c1 = tiny.getPixel(0, 3)
        val c2 = tiny.getPixel(3, 1)
        auraColorA = Color.argb(42, Color.red(c1), Color.green(c1), Color.blue(c1))
        auraColorB = Color.argb(42, Color.red(c2), Color.green(c2), Color.blue(c2))
        if (tiny !== b) tiny.recycle()
        musicAuraView.invalidate()
    }

    fun media(c: MediaController?) {
        player = c
        if (c != null) demoMusic = false
        val isNowPlaying = c != null && c.playbackState?.state == PlaybackState.STATE_PLAYING
        if (c == null || !isNowPlaying) {
            if (playIco.kind != "play") playIco.kind = "play"
            if (c == null && !demoMusic && (island.shown === musicCard || island.shown === mini)) island.close()
            return
        }
        if (playIco.kind != "pause") playIco.kind = "pause"
        val m = c.metadata ?: return
        val tStr = m.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val aStr = m.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val durSec = (m.getLong(MediaMetadata.METADATA_KEY_DURATION) / 1000L).toInt().coerceAtLeast(1)
        val b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val mediaKey = "$tStr|$aStr|$durSec|${b?.generationId ?: 0}"
        if (mediaKey != lastMediaKey) {
            lastMediaKey = mediaKey
            if (tStr != dismissedTrack) dismissedTrack = ""
            title.text = tStr; miniTitle.text = tStr
            artist.text = aStr
            total.text = fmtMMSS(durSec)
            thumb.setImageBitmap(b); miniThumb.setImageBitmap(b)
            extractAmbientTint(b)
        }
        if (island.mode == Island.Mode.HIDDEN) restoreActive()
    }

    /** Preview the Image-2 Soft Fluid Music Card directly from Settings (tap again to close). */
    fun showDemoMusic() {
        if (demoMusic && (island.shown === musicCard || island.shown === mini)) {
            dismissShown()
            return
        }
        dismissedTrack = ""
        demoMusic = true
        demoPlaying = true
        demoPosSec = 19
        demoDurSec = 227
        title.text = "ဆောင်းလယ် ၃၀ - hate ko..."
        miniTitle.text = title.text
        artist.text = "zenithlovesdaisy"
        playIco.kind = "pause"
        val bmp = Samples.sunset()
        thumb.setImageBitmap(bmp); miniThumb.setImageBitmap(bmp)
        extractAmbientTint(bmp)
        updateDemoTime()
        showMusic(true)
    }

    private fun showMusic(expanded: Boolean) {
        big = expanded
        if (big) {
            island.card(musicCard, 166, 8000, if (pal.isSoftFluid) 0 else 0xE6141418.toInt(), 334)
        } else {
            island.card(mini, 34, null, if (pal.isSoftFluid) 0 else BLACK, S.cw)
        }
        follow(miniThumb) { min(12, max(3, S.cr - 5)) }
        follow(thumb) { max(4, S.int("cr_card", 24) - 12) }
        miniThumb.invalidateOutline(); thumb.invalidateOutline()
        if (big) { if (musicCard.foreground == null) musicCard.foreground = Glow().also { it.alpha = 255 }; animateGlow() }
        h.removeCallbacks(tick); h.post(tick)
    }

    private val glowRun = Runnable { animateGlow() }
    private fun animateGlow() {
        h.removeCallbacks(glowRun)
        if (island.shown === musicCard) { musicCard.invalidate(); h.postDelayed(glowRun, 33) }
        else if (island.shown === mini) { mini.invalidate(); h.postDelayed(glowRun, 500) }
    }

    // =====================================================================================
    // 5. BATTERY & CHARGING ISLAND (Compact % <-> ⚡ morph + Full "My Energy" Soft Fluid Card)
    // =====================================================================================
    private var batState = BatteryState()
    private var batDismissedCharge = false
    private var batDemoCycleRun: Runnable? = null
    private var batDemoStep = 0

    private var limitAlerted = false
    private val batMini by lazy {
        BatteryMiniView(ctx).apply {
            applyTheme(pal)
            onExpand = { showBatteryCard() }
        }
    }
    private val batCard by lazy {
        BatteryCardView(ctx).apply {
            applyTheme(pal)
            onClose = { collapseBatteryIfExpanded() }
            onToggleDemoTier = { cycleDemoBatteryTier() }
        }
    }

    private fun stopBatDemo() {
        batDemoCycleRun?.let { h.removeCallbacks(it) }
        batDemoCycleRun = null
    }

    private fun dismissBattery() {
        stopBatDemo()
        if (batState.charging && !batState.isDemo) batDismissedCharge = true
        island.close()
        restoreActive()
    }

    private fun showBatteryMini(playMorph: Boolean, persist: Boolean) {
        batMini.applyTheme(pal)
        batMini.update(batState, playChargeMorph = playMorph)
        val hideMs = if (persist) null else 5200L
        island.card(batMini, 34, hideMs, if (pal.isSoftFluid) 0 else BLACK, S.cw.coerceAtLeast(148))
    }

    private fun showBatteryCard(animateFrom: Float? = null, autoHideMs: Long? = 8500L) {
        batCard.applyTheme(pal)
        batCard.update(batState, animateFrom = animateFrom)
        island.card(batCard, 214, autoHideMs, if (pal.isSoftFluid) 0 else 0xF0121218.toInt(), 320)
    }

    /** Called by IslandService on real Android battery / power broadcasts. */
    fun onBatteryChanged(
        level: Int,
        charging: Boolean,
        plugType: String,
        tempC: Float,
        voltageV: Float,
        health: String,
        justPlugged: Boolean,
        justUnplugged: Boolean,
        lowAlert: Boolean
    ) {
        stopBatDemo()
        val prevLevel = batState.level
        batState = BatteryState(
            level = level.coerceIn(0, 100),
            charging = charging,
            plugType = plugType,
            tempC = tempC,
            voltageV = voltageV,
            health = health,
            isDemo = false
        )
        if (!charging) { batDismissedCharge = false; limitAlerted = false }
        val limit = S.int("chg_limit", 0)
        val hitLimit = charging && limit > 0 && level >= limit && !limitAlerted

        if (island.shown === batMini) batMini.update(batState, playChargeMorph = justPlugged)
        if (island.shown === batCard) batCard.update(batState)

        if (hitLimit && !replying) {
            limitAlerted = true
            runCatching {
                ctx.getSystemService(Vibrator::class.java)
                    .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1))
            }
            Toast.makeText(ctx, "Battery $level% — charge limit reached, unplug the charger", Toast.LENGTH_LONG).show()
            showBatteryCard(autoHideMs = 15000L)
            return
        }
        if (!S.bool("bat", true) || replying) return

        when {
            justPlugged -> {
                batDismissedCharge = false
                showBatteryMini(playMorph = true, persist = S.bool("bat_keep", true))
            }
            justUnplugged -> {
                if (island.shown === batMini || island.shown === batCard) {
                    batMini.update(batState, playChargeMorph = false)
                    island.card(batMini, 34, 2400L, if (pal.isSoftFluid) 0 else BLACK, S.cw.coerceAtLeast(148))
                }
            }
            lowAlert && !charging -> {
                showBatteryMini(playMorph = false, persist = false)
            }
            charging && !batDismissedCharge && S.bool("bat_keep", true) && island.mode == Island.Mode.HIDDEN && prevLevel != level -> {
                showBatteryMini(playMorph = false, persist = true)
            }
        }
    }

    /** Test button 1: Compact Island Charging Animation (% smoothly morphs into glowing ⚡). */
    fun showDemoCharging() {
        stopBatDemo()
        batState = BatteryState(level = 78, charging = true, plugType = "Fast", tempC = 35.4f, voltageV = 4.24f, health = "Good", isDemo = true)
        showBatteryMini(playMorph = true, persist = false)
    }

    /** Test button 2: Compact Low-Battery Island (18% Red Soft Fluid tint + particles). */
    fun showDemoLowBattery() {
        stopBatDemo()
        batState = BatteryState(level = 18, charging = false, plugType = "Battery", tempC = 32.8f, voltageV = 3.72f, health = "Good", isDemo = true)
        showBatteryMini(playMorph = false, persist = false)
    }

    private fun cycleDemoBatteryTier() {
        val presets = arrayOf(
            BatteryState(level = 60, charging = false, plugType = "Battery", tempC = 33.4f, voltageV = 3.94f, health = "Good", isDemo = true),
            BatteryState(level = 20, charging = false, plugType = "Battery", tempC = 32.1f, voltageV = 3.71f, health = "Good", isDemo = true),
            BatteryState(level = 80, charging = true, plugType = "Fast", tempC = 35.6f, voltageV = 4.26f, health = "Good", isDemo = true)
        )
        batDemoStep = (batDemoStep + 1) % presets.size
        batState = presets[batDemoStep]
        batCard.update(batState)
    }

    /** Test button 3: Full Battery Card demo cycling 60% Yellow -> 20% Red -> 80% Green (exact video showcase!). */
    fun showDemoBatteryCard() {
        stopBatDemo()
        batDemoStep = 0
        batState = BatteryState(level = 60, charging = false, plugType = "Battery", tempC = 33.4f, voltageV = 3.94f, health = "Good", isDemo = true)
        showBatteryCard(animateFrom = 38f, autoHideMs = 14000L)
        val runner = object : Runnable {
            override fun run() {
                if (island.shown !== batCard || !batState.isDemo) return
                cycleDemoBatteryTier()
                h.postDelayed(this, 2400L)
            }
        }
        batDemoCycleRun = runner
        h.postDelayed(runner, 2200L)
    }

    /** Restores active background islands (Download pill, Flashlight mini pill, Charging mini pill, or Music mini pill). */
    fun restoreActive(): Boolean {
        if (replying) return false
        if (dlKey.isNotEmpty()) { if (island.shown !== ring) showRing(); return true }
        if (torchOn) { if (island.shown !== torchMini) showTorchMini(); return true }
        if (playing() && dismissedTrack != title.text.toString()) {
            if (island.shown !== mini) showMusic(false)
            return true
        }
        if (batState.charging && !batState.isDemo && !batDismissedCharge && S.bool("bat", true) && S.bool("bat_keep", true)) {
            if (island.shown !== batMini) showBatteryMini(playMorph = false, persist = true)
            return true
        }
        return false
    }

    fun reopen(): Boolean { dismissedTrack = ""; batDismissedCharge = false; return restoreActive() }

    // Backwards-compatible alias
    fun restoreMusic(): Boolean = restoreActive()

    init {
        runCatching { cam?.registerTorchCallback(torchCb, h) }
    }

    fun release() {
        runCatching { cam?.unregisterTorchCallback(torchCb) }
        h.removeCallbacksAndMessages(null)
    }
}
