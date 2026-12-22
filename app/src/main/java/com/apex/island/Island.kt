package com.apex.island

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.DragEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The overlay island. One spring-driven pill morphing smoothly across all island designs:
 * notification (compact / expanded), volume, clipboard drawer, compact download, flashlight slider,
 * quick-reply, and Image-2 Soft Fluid music player.
 */
class Island(private val ctx: Context, private val host: Context? = null) {
    enum class Mode { HIDDEN, COMPACT, EXPANDED, VOLUME, CLIPBOARD, CARD }

    /** [host] = the accessibility service when enabled: its TYPE_ACCESSIBILITY_OVERLAY windows sit above the status bar. */
    private val wm = (host ?: ctx).getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val wtype = if (host != null) LP.TYPE_ACCESSIBILITY_OVERLAY else LP.TYPE_APPLICATION_OVERLAY
    private val h = Handler(Looper.getMainLooper())
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Number) = v.toFloat() * density
    private val screenW get() = ctx.resources.displayMetrics.widthPixels
    private val screenDp get() = screenW / density
    private val winW get() = min(screenW, dp(440).toInt())

    // ---- views ----
    private val pill = Pill(ctx)
    private val content = FrameLayout(ctx).apply { clipChildren = false }
    private val vCompact = NotifCompactView(ctx)
    private val vExp = NotifExpandedView(ctx)
    private val vVol = VolumeBar(ctx)
    private val vClip = ClipPanel(ctx)
    private val root = FrameLayout(ctx).apply { clipChildren = false }
    private val trigger = View(ctx)
    private val ghosts = Array(4) { Pill(ctx) }
    private val bubble = Pill(ctx)
    private var stackAmt = 0f
    private var bubbleAmt = 0f
    private var auxAnim: ValueAnimator? = null
    private lateinit var rp: LP
    private lateinit var tp: LP
    private var attached = false

    // ---- state ----
    var mode = Mode.HIDDEN
        private set
    private val hist = ArrayList<Item>()
    private var idx = 0
    private var curItem: Item? = null
    private var dragging = false
    private var dropKind = "Text"
    private var lastOrientation = ctx.resources.configuration.orientation
    private var pal = GlassTheme.resolve(ctx, false)

    /** Called while the user scrubs the volume pill (percent 0..100). */
    var onVolumeScrub: ((Int) -> Unit)? = null

    private val vCard = FrameLayout(ctx)
    private var cardH = 56
    private val land get() = ctx.resources.configuration.orientation == 2
    private val px get() = if (land) S.int("lx", 0) else S.x
    private val py get() = if (land) S.int("ly", 4) else S.y

    fun onConfigChanged() {
        if (!attached) return
        val o = ctx.resources.configuration.orientation
        if (o != lastOrientation) {
            lastOrientation = o
            go(Mode.HIDDEN, null)
            cards.restoreActive()
        }
        applyTheme(preview = false)
    }

    // landscape: 0 = hide all, 1 = important only, 2 = show all
    private fun allowed(m: Mode): Boolean {
        if (!land || m == Mode.HIDDEN || m == Mode.CLIPBOARD || cards.replying) return true
        val level = S.int("land", 1)
        return level == 2 || (level == 1 && (m == Mode.COMPACT || m == Mode.EXPANDED) && curItem?.important == true)
    }
    private var blur: Blur? = null
    private var cardBg = 0
    private var cardW = 320
    val cards by lazy { Cards(ctx, this) }
    val shown: View? get() = if (mode == Mode.CARD) vCard.getChildAt(0) else null
    fun card(v: View, hDp: Int, hideMs: Long?, bg: Int, wDp: Int = 320) {
        val fresh = shown !== v
        if (fresh) { vCard.removeAllViews(); vCard.addView(v, FrameLayout.LayoutParams(-1, -1)) }
        cardH = hDp; cardBg = bg; cardW = wDp
        go(Mode.CARD, hideMs)
        if (fresh) Fx.seq(v, 40, 420, 8f, 0.94f, 4f)
    }
    fun refresh() = paint()
    fun hold() = h.removeCallbacks(hideRun)
    fun release(ms: Long) = scheduleHide(ms)
    fun close() { go(Mode.HIDDEN, null) }

    /** Enables/disables IME focus for Quick Reply overlay + outside-tap dismissal. */
    fun focus(on: Boolean) {
        if (on) {
            rp.flags = (rp.flags and LP.FLAG_NOT_FOCUSABLE.inv() and LP.FLAG_NOT_TOUCHABLE.inv()) or LP.FLAG_WATCH_OUTSIDE_TOUCH
            rp.softInputMode = LP.SOFT_INPUT_STATE_ALWAYS_VISIBLE or LP.SOFT_INPUT_ADJUST_PAN
        } else {
            rp.flags = (rp.flags or LP.FLAG_NOT_FOCUSABLE) and LP.FLAG_WATCH_OUTSIDE_TOUCH.inv()
            rp.softInputMode = LP.SOFT_INPUT_STATE_UNCHANGED
        }
        runCatching { wm.updateViewLayout(root, rp) }
    }

    // ---- spring state (dp units): w h r a ----
    private val cur = floatArrayOf(24f, 24f, 12f, 0f)
    private val vel = FloatArray(4)
    private val tgt = floatArrayOf(24f, 24f, 12f, 0f)
    private var looping = false
    private var lastNs = 0L
    private val frame = Choreographer.FrameCallback { now -> stepFrame(now) }

    private val hideRun = Runnable { if (!cards.restoreActive()) go(Mode.HIDDEN, null) }
    private val secsMs get() = S.secs * 1000L
    private val clipMs get() = (S.secs + 4) * 1000L

    // =====================================================================================
    // window setup
    // =====================================================================================
    private fun overlay(w: Int, hgt: Int, touchable: Boolean): LP {
        var f = LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCH_MODAL or LP.FLAG_LAYOUT_IN_SCREEN or
            LP.FLAG_LAYOUT_NO_LIMITS or LP.FLAG_HARDWARE_ACCELERATED
        if (!touchable) f = f or LP.FLAG_NOT_TOUCHABLE
        return LP(w, hgt, wtype, f, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** WindowManager slides a window when its size changes, so the island seemed to jump in from the side. */
    private fun noMoveAnim(lp: LP) {
        lp.windowAnimations = 0
        if (Build.VERSION.SDK_INT >= 34) lp.setCanPlayMoveAnimation(false)
        else runCatching {
            val f = LP::class.java.getField("privateFlags")
            f.setInt(lp, f.getInt(lp) or 0x40) // PRIVATE_FLAG_NO_MOVE_ANIMATION
        }
    }

    fun shade(open: Boolean) {
        val v = if (open) View.GONE else View.VISIBLE
        root.visibility = v; trigger.visibility = v
    }

    fun attach() {
        rp = overlay(winW, dp(40).toInt(), false)
        tp = overlay(dp(78).toInt(), dp(48).toInt(), true)
        noMoveAnim(rp)

        listOf<View>(vCompact, vExp, vVol, vClip, vCard).forEach {
            it.visibility = View.GONE
            content.addView(it, FrameLayout.LayoutParams(-1, -1))
        }
        pill.addView(content, FrameLayout.LayoutParams(-1, -1))
        pill.visibility = View.INVISIBLE
        ghosts.forEachIndexed { i, g ->
            g.visibility = View.GONE
            if (Build.VERSION.SDK_INT >= 31) g.setRenderEffect(RenderEffect.createBlurEffect(dp(1.5f * (i + 1)), dp(1.5f * (i + 1)), Shader.TileMode.CLAMP))
            root.addView(g, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        root.addView(pill, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        root.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                when {
                    cards.replying -> { cards.closeReply(); true }
                    mode == Mode.CARD && cards.isMusicExpanded -> { cards.collapseMusicIfExpanded(); true }
                    mode == Mode.CARD && cards.isBatteryExpanded -> { cards.collapseBatteryIfExpanded(); true }
                    else -> false
                }
            } else false
        }
        bubble.setRadiusPx(dp(20))
        bubble.visibility = View.GONE; bubble.contentDescription = "Open clipboard"
        bubble.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_clipboard) }, FrameLayout.LayoutParams(ctx.dpi(20), ctx.dpi(20), Gravity.CENTER))
        bubble.setOnClickListener { openClipboard() }
        root.addView(bubble, FrameLayout.LayoutParams(ctx.dpi(40), ctx.dpi(40), Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        pill.touchCb = { ev ->
            if (mode == Mode.CLIPBOARD && !dragging) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { cx0 = ev.rawX; cy0 = ev.rawY; h.removeCallbacks(hideRun) }
                    MotionEvent.ACTION_UP -> {
                        val dx = ev.rawX - cx0; val dy = ev.rawY - cy0
                        if (dy < -dp(44) && abs(dx) < abs(dy)) go(Mode.HIDDEN, null)
                        else scheduleHide(clipMs)
                    }
                    MotionEvent.ACTION_CANCEL -> scheduleHide(clipMs)
                }
            } else if (mode == Mode.CARD && !cards.replying && !cards.isScrubbing) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { cx0 = ev.rawX; cy0 = ev.rawY }
                    MotionEvent.ACTION_UP -> {
                        val dx = ev.rawX - cx0; val dy = ev.rawY - cy0
                        if (dy < -dp(34) && abs(dy) > abs(dx) * 1.2f) {
                            cards.dismissShown()
                        }
                    }
                }
            }
        }
        pill.isClickable = true
        pill.setOnTouchListener { _, ev -> onPillTouch(ev) }

        vVol.onScrub = { pct, fin ->
            h.removeCallbacks(hideRun)
            onVolumeScrub?.invoke(pct)
            if (fin) scheduleHide(2200)
        }
        vClip.listener = object : ClipPanel.Listener {
            override fun onPaste(c: Clip) = pasteClip(c)
            override fun onClear() { ClipStore.clear(ctx); vClip.render() }
            override fun onSettings() {
                ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                go(Mode.HIDDEN, null)
            }
            override fun onDragOut(card: View, c: Clip) = startDragOut(card, c)
            override fun onActivity() { if (mode == Mode.CLIPBOARD) scheduleHide(clipMs) }
        }

        trigger.isClickable = true
        trigger.contentDescription = "Island"
        trigger.setOnClickListener { onTriggerTap() }
        trigger.setOnLongClickListener { onTriggerLong(); true }
        trigger.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { tsx = ev.rawX; tsy = ev.rawY; false }
                MotionEvent.ACTION_UP ->
                    if (ev.rawY - tsy > dp(26) && abs(ev.rawX - tsx) < dp(40)) {
                        v.cancelLongPress(); v.isPressed = false; openClipboard(); true
                    } else false
                else -> false
            }
        }
        trigger.setOnDragListener { _, e -> onTriggerDrag(e) }

        vExp.onReply = { cards.reply(it) }
        blur = Blur(host ?: ctx, wtype)
        wm.addView(root, rp)
        wm.addView(trigger, tp)
        attached = true
        applyTheme(preview = false)
        layout()
        paint(exactBlur = true)
        cards.restoreActive()
    }

    fun detach() {
        if (attached) cards.release()
        blur?.release(); blur = null
        h.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frame)
        looping = false
        if (attached) { runCatching { wm.removeView(root) }; runCatching { wm.removeView(trigger) } }
        attached = false
    }

    /** Apply Classic or Zero-Lag Soft Fluid theme to every island surface & child view. */
    fun applyTheme(preview: Boolean = false) {
        if (!attached) return
        pal = GlassTheme.resolve(ctx, blur?.available == true)
        vCompact.applyTheme(pal)
        vExp.applyTheme(pal)
        vVol.applyTheme(pal)
        vClip.applyTheme(pal)
        cards.applyTheme(pal)

        if (pal.isSoftFluid) {
            bubble.setSoftFluid(pal)
            ghosts.forEach { it.setSoftFluid(pal, ghost = true) }
        } else {
            bubble.setSolidColor(0xFF000000.toInt())
            ghosts.forEach { it.setSolidColor(0x99F4F8FF.toInt()) }
        }
        showView(mode)
        paint(exactBlur = true)

        if (preview) {
            if (mode == Mode.HIDDEN) {
                bindNotif(hist.getOrNull(idx) ?: Samples.notifs()[0])
                go(Mode.EXPANDED, secsMs, replay = true)
            } else if (mode != Mode.CLIPBOARD) {
                scheduleHide(secsMs)
            }
        }
    }

    /** Re-apply position / shape settings (sliders). */
    fun layout() {
        if (!attached) return
        rp.x = dp(px).toInt(); tp.x = rp.x
        rp.width = winW
        val pillLp = pill.layoutParams as FrameLayout.LayoutParams
        val topM = dp(py).toInt()
        if (pillLp.topMargin != topM) { pillLp.topMargin = topM; pill.layoutParams = pillLp }
        tp.y = max(0, (dp(py) - dp(8)).toInt())
        val t = target(mode)
        for (i in 0..3) tgt[i] = t[i]
        val w = min(S.kw.toFloat(), screenDp - 16f)
        val cardR = (S.cr - 10).coerceIn(5, 18).toFloat()
        vClip.configure(dp(w).toInt(), dp(cardR))
        vVol.trackRadiusPx = dp(max(2f, min(S.cr.toFloat(), 18f) - 4f))
        resizeWindow()
        runCatching { wm.updateViewLayout(trigger, tp) }
        startLoop()
    }

    // =====================================================================================
    // spring engine
    // =====================================================================================
    private fun key(m: Mode) = when (m) {
        Mode.COMPACT -> "compact"; Mode.EXPANDED -> "expanded"; Mode.VOLUME -> "volume"
        Mode.CLIPBOARD -> "clipboard"; Mode.CARD -> cards.shownKey; else -> ""
    }
    private fun own(n: String, d: Int): Int { val k = key(mode); return if (k.isEmpty()) d else S.int("c_${k}_$n", d) }

    private fun target(m: Mode): FloatArray {
        val avail = screenDp - 16f
        var w = 24f; var hh = 24f; var a = 0f
        when (m) {
            Mode.COMPACT -> { w = min(S.cw.toFloat(), avail); hh = S.ch.toFloat(); a = 1f }
            Mode.EXPANDED -> {
                w = min(S.ew.toFloat(), avail)
                hh = if (curItem?.canReply == true) 88f else 78f
                a = 1f
            }
            Mode.VOLUME -> { w = min(186f, avail); hh = 36f; a = 1f }
            Mode.CLIPBOARD -> { w = min(S.kw.toFloat(), avail); hh = 196f; a = 1f }
            Mode.CARD -> { w = min(cardW.toFloat(), avail); hh = cardH.toFloat(); a = 1f }
            Mode.HIDDEN -> {}
        }
        var base = if (m == Mode.CARD && cardH > 60) S.int("cr_card", 24) else S.cr
        val k = key(m)
        if (k.isNotEmpty()) {
            w = min(S.int("c_${k}_w", w.toInt()).toFloat(), avail)
            hh = S.int("c_${k}_h", hh.toInt()).toFloat()
            base = S.int("c_${k}_r", base)
        }
        val r = if (m == Mode.HIDDEN) 12f else min(base.toFloat(), hh / 2f)
        return floatArrayOf(w, hh, r, a)
    }

    private fun startLoop() {
        if (looping || !attached) return
        looping = true; lastNs = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun stepFrame(now: Long) {
        var dt = if (lastNs == 0L) 0.016f else (now - lastNs) / 1e9f
        lastNs = now
        dt = dt.coerceIn(0.001f, 0.032f)
        val k = S.stiffness
        val c = 2f * max(S.damping * 0.9f, 0.8f) * sqrt(k)
        val sub = max(1, ceil(dt / 0.004f).toInt())
        val hh = dt / sub
        var active = false
        for (i in 0..3) {
            val alpha = i == 3
            val kk = if (alpha) max(k, 420f) else k
            val cc = if (alpha) 2f * 0.95f * sqrt(kk) else c
            var x = cur[i]; var v = vel[i]; val g = tgt[i]
            repeat(sub) { v += (-kk * (x - g) - cc * v) * hh; x += v * hh }
            cur[i] = x; vel[i] = v
            val tol = if (alpha) 0.003f else 0.08f
            val vTol = if (alpha) 0.01f else 0.2f
            if (abs(x - g) > tol || abs(v) > vTol) active = true else { cur[i] = g; vel[i] = 0f }
        }
        val far = if (active && mode == Mode.CARD) ((kotlin.math.abs(cur[0] - tgt[0]) + kotlin.math.abs(cur[1] - tgt[1])) / 160f).coerceIn(0f, 1f) else 0f
        vCard.alpha = 1f - far * 0.85f
        setBlur(vCard, far * 14f * density)
        paint(exactBlur = !active)
        if (active) Choreographer.getInstance().postFrameCallback(frame) else { looping = false; onSettled() }
    }

    private fun needsHardwareBlur(): Boolean {
        if (mode == Mode.HIDDEN) return false
        if (pal.isSoftFluid) return S.glassBlurDp > 0
        return mode == Mode.EXPANDED || (mode == Mode.CARD && ((cardBg ushr 24) in 1..254))
    }

    private val pctText by lazy {
        android.widget.TextView(ctx).apply { gravity = Gravity.CENTER; textSize = 11f; setTextColor(-1) }
    }
    private val pctDot by lazy {
        Pill(ctx).apply {
            setRadiusPx(dp(18))
            addView(pctText, FrameLayout.LayoutParams(-1, -1))
            root.addView(this, FrameLayout.LayoutParams(ctx.dpi(36), ctx.dpi(36), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
    }

    private fun paint(exactBlur: Boolean = false) {
        val lp = pill.layoutParams as FrameLayout.LayoutParams
        val w = max(1, (cur[0] * density).toInt())
        val hgt = max(1, (cur[1] * density).toInt())
        val radPx = max(0f, min(cur[2], cur[1] / 2f)) * density
        if (lp.width != w || lp.height != hgt) { lp.width = w; lp.height = hgt; pill.layoutParams = lp }
        pill.setRadiusPx(radPx)
        val ox = dp(own("x", 0)); val oy = dp(own("y", 0))
        pill.translationX = ox; pill.translationY = oy
        pill.alpha = cur[3].coerceIn(0f, 1f)
        pill.visibility = if (cur[3] > 0.002f) View.VISIBLE else View.INVISIBLE
        val side = ((300f - cur[0]) / 70f).coerceIn(0f, 1f)
        val nx = (dp(px.toFloat().toInt()) * side).toInt()
        if (nx != rp.x && attached) { rp.x = nx; runCatching { wm.updateViewLayout(root, rp) } }
        paintAux(w, hgt, radPx)
        val showPct = mode == Mode.CARD && cards.ringShown
        pctDot.visibility = if (showPct) View.VISIBLE else View.GONE
        if (showPct) {
            pctText.text = cards.percent
            pctText.setTextColor(if (pal.isSoftFluid) pal.fgPrimary else -1)
            if (pal.isSoftFluid) pctDot.setSoftFluid(pal) else pctDot.setSolidColor(0xFF000000.toInt())
            pctDot.translationX = w / 2f + dp(24) + ox
            pctDot.translationY = lp.topMargin + oy + (hgt - dp(36)) / 2f
        }
        val top = (pill.layoutParams as FrameLayout.LayoutParams).topMargin
        val blurDp = if (needsHardwareBlur()) (if (pal.isSoftFluid) S.glassBlurDp else 20) else 0
        blur?.update(rp.x + ox.toInt(), top + oy.toInt(), w, hgt, radPx, blurDp, mode != Mode.HIDDEN && cur[3] > 0.45f, exact = exactBlur)
    }

    private fun ghostAlpha(x: Float): Float {
        val pts = floatArrayOf(1f, 0.62f, 0.36f, 0.18f, 0f)
        val c = x.coerceIn(0f, 4f)
        val i = c.toInt().coerceAtMost(3)
        return pts[i] + (pts[i + 1] - pts[i]) * (c - i)
    }

    private fun paintAux(wPx: Int, hPx: Int, rad: Float) {
        val n = if (mode == Mode.EXPANDED) min(2, hist.size - 1) else 0
        val y = dp(py)
        val pillLp = pill.layoutParams as FrameLayout.LayoutParams
        val wantTop = (y + n * dp(7) * stackAmt).toInt()
        if (pillLp.topMargin != wantTop) {
            pillLp.topMargin = wantTop
            pill.layoutParams = pillLp
        }
        for (k in 1..4) {
            val g = ghosts[k - 1]
            val pos = k - shift
            if (stackAmt > 0.01f && k <= n && pos > 0.02f) {
                val lp = g.layoutParams as FrameLayout.LayoutParams
                val gw = max(1, wPx - (pos * dp(18)).toInt())
                val tm = (y + (n - pos) * dp(7) * stackAmt).toInt()
                if (lp.width != gw || lp.height != hPx || lp.topMargin != tm) {
                    lp.width = gw; lp.height = hPx; lp.topMargin = tm; g.layoutParams = lp
                }
                g.setRadiusPx(rad)
                g.alpha = (ghostAlpha(pos) * stackAmt * cur[3]).coerceIn(0f, 1f)
                g.visibility = View.VISIBLE
            } else g.visibility = View.GONE
        }
        if (bubbleAmt > 0.01f) {
            bubble.visibility = View.VISIBLE
            bubble.alpha = (bubbleAmt * cur[3]).coerceIn(0f, 1f)
            bubble.scaleX = 0.6f + 0.4f * bubbleAmt; bubble.scaleY = bubble.scaleX
            bubble.translationX = wPx / 2f + dp(8) + dp(20)
            bubble.translationY = (hPx - dp(40)) / 2f
            val bLp = bubble.layoutParams as FrameLayout.LayoutParams
            val bTop = dp(py).toInt()
            if (bLp.topMargin != bTop) { bLp.topMargin = bTop; bubble.layoutParams = bLp }
        } else bubble.visibility = View.GONE
    }

    private fun setAux(stack: Boolean, bubbleOn: Boolean) {
        val s1 = if (stack) 1f else 0f; val b1 = if (bubbleOn) 1f else 0f
        if (s1 == stackAmt && b1 == bubbleAmt) return
        val s0 = stackAmt; val b0 = bubbleAmt
        auxAnim?.cancel()
        if (stack || bubbleOn) resizeWindow(extra = true)
        auxAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (stack || bubbleOn) 440 else 280
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                val p = it.animatedValue as Float
                stackAmt = s0 + (s1 - s0) * p; bubbleAmt = b0 + (b1 - b0) * p
                paint()
            }
            start()
        }
    }

    private fun onSettled() {
        if (mode == Mode.HIDDEN) showView(Mode.HIDDEN)
        if (stackAmt == 0f && bubbleAmt == 0f) resizeWindow() else resizeWindow(extra = true)
        paint(exactBlur = true)
    }

    private fun resizeWindow(extra: Boolean = false) {
        if (!attached) return
        val hidden = mode == Mode.HIDDEN && !looping
        val needDp = if (hidden) 0f else max(cur[1], tgt[1]) + (if (looping) 28f else 12f) + (if (extra || stackAmt > 0f || stackTarget()) 34f else 0f)
        val newH = if (hidden) dp(40).toInt() else (dp(py) + dp(needDp + own("y", 0))).toInt()
        val touch = mode != Mode.HIDDEN
        val fitW = if (extra || stackAmt > 0f || bubbleAmt > 0f || stackTarget()) winW else min(winW, dp(max(cur[0], tgt[0]) + 100f + 2f * kotlin.math.abs(own("x", 0))).toInt())
        val isTouchable = (rp.flags and LP.FLAG_NOT_TOUCHABLE) == 0
        if (rp.height != newH || isTouchable != touch || rp.width != fitW) {
            rp.height = newH; rp.width = fitW
            rp.flags = if (touch) (rp.flags and LP.FLAG_NOT_TOUCHABLE.inv()) or LP.FLAG_WATCH_OUTSIDE_TOUCH
            else (rp.flags or LP.FLAG_NOT_TOUCHABLE) and LP.FLAG_WATCH_OUTSIDE_TOUCH.inv()
            runCatching { wm.updateViewLayout(root, rp) }
        }
    }

    private fun stackTarget() = auxAnim?.isRunning == true

    private fun showView(m: Mode) {
        vCompact.visibility = if (m == Mode.COMPACT) View.VISIBLE else View.GONE
        vExp.visibility = if (m == Mode.EXPANDED) View.VISIBLE else View.GONE
        vVol.visibility = if (m == Mode.VOLUME) View.VISIBLE else View.GONE
        vCard.visibility = if (m == Mode.CARD) View.VISIBLE else View.GONE
        vClip.visibility = if (m == Mode.CLIPBOARD) View.VISIBLE else View.GONE

        if (pal.isSoftFluid) {
            pill.setSoftFluid(pal, tintOverride = 0)
        } else {
            val solid = blur?.available != true
            pill.setSolidColor(
                when (m) {
                    Mode.EXPANDED -> if (solid) 0xF5F4F8FF.toInt() else 0xCCF4F8FF.toInt()
                    Mode.CARD -> if (cardBg != 0) cardBg else 0xFF000000.toInt()
                    else -> 0xFF000000.toInt()
                }
            )
        }
    }

    private fun scheduleHide(ms: Long) {
        h.removeCallbacks(hideRun)
        if (mode != Mode.HIDDEN) h.postDelayed(hideRun, ms)
    }

    private fun go(next: Mode, hideAfterMs: Long?, replay: Boolean = false, pulse: Boolean = false) {
        if (!allowed(next)) { if (mode != Mode.HIDDEN) go(Mode.HIDDEN, null); return }
        h.removeCallbacks(hideRun)
        val prev = mode
        mode = next
        if (next != Mode.EXPANDED) setAux(false, false)
        if (next == Mode.HIDDEN) idx = 0
        cycling = false
        content.animate().cancel(); content.translationX = 0f; content.translationY = 0f; content.rotation = 0f
        content.scaleX = 1f; content.scaleY = 1f; content.alpha = 1f; setBlur(content, 0f)
        if (next != Mode.HIDDEN) showView(next)
        if (prev != next && next != Mode.HIDDEN && next != Mode.CARD) {
            content.alpha = 0f
            content.animate().alpha(1f).setDuration(260).setInterpolator(EASE).setUpdateListener(null).withEndAction(null).start()
        }
        val t = target(next)
        for (i in 0..3) tgt[i] = t[i]
        if (pulse && prev == next && (next == Mode.COMPACT || next == Mode.EXPANDED)) {
            cur[0] = max(24f, cur[0] - 14f); cur[1] = max(24f, cur[1] - 6f)
        }
        if (next == Mode.CLIPBOARD && prev != Mode.CLIPBOARD) vClip.playIn()
        if (next == Mode.EXPANDED && (prev != Mode.EXPANDED || replay)) vExp.playSequence()
        else if (next == Mode.COMPACT && (prev != Mode.COMPACT || replay)) vCompact.playSequence()
        resizeWindow()
        startLoop()
        if (next != Mode.HIDDEN && hideAfterMs != null) h.postDelayed(hideRun, hideAfterMs)
    }

    // =====================================================================================
    // notifications
    // =====================================================================================
    private fun bindNotif(item: Item) {
        curItem = item
        val counter = if (hist.size > 1 && hist.getOrNull(idx) === item) "${idx + 1}/${hist.size}" else ""
        vCompact.bind(item)
        vExp.bind(item, counter)
    }

    fun notify(item: Item, expand: Boolean? = null, record: Boolean = true) {
        if (record) {
            hist.add(0, item)
            while (hist.size > 8) hist.removeAt(hist.size - 1)
            idx = 0
        }
        bindNotif(item)
        if (cards.replying) return
        go(if (expand ?: !record) Mode.EXPANDED else Mode.COMPACT, secsMs, replay = true, pulse = true)
        setAux(hist.size > 1, false)
    }

    private var cycling = false
    private var shift = 0f
    private var shiftAnim: ValueAnimator? = null
    private var lastContentBlur = -1f
    private val EASE = android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private fun setBlur(v: View, px: Float) {
        if (Build.VERSION.SDK_INT >= 31) {
            val step = dp(1.5f)
            val quantized = if (px <= 0.75f) 0f else (px / step).toInt() * step
            if (abs(quantized - lastContentBlur) >= 0.5f || (quantized == 0f && lastContentBlur != 0f)) {
                lastContentBlur = quantized
                v.setRenderEffect(if (quantized > 0f) RenderEffect.createBlurEffect(quantized, quantized, Shader.TileMode.CLAMP) else null)
            }
        }
    }

    private fun resetContent() {
        content.animate().cancel()
        setBlur(content, 0f)
        content.animate().translationX(0f).translationY(0f).rotation(0f).alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(420).setInterpolator(EASE).start()
    }

    private fun followFinger(dx: Float) {
        val canCycle = hist.size > 1
        val k = if (canCycle) 0.9f else 0.25f
        content.translationX = dx * k
        content.rotation = (dx / dp(140)).coerceIn(-1f, 1f) * 4f
        content.alpha = 1f - min(1f, abs(dx) / dp(240)) * 0.5f
        setBlur(content, min(1f, abs(dx) / dp(200)) * dp(4))
    }

    private fun cycle(dir: Int) {
        scheduleHide(secsMs + 2000)
        if (hist.size < 2) { resetContent(); return }
        cycling = true
        setAux(true, bubbleAmt > 0.5f)
        shiftAnim?.cancel()
        shiftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420; interpolator = EASE
            addUpdateListener { shift = it.animatedValue as Float; paint() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { shift = 0f; paint() }
            })
            start()
        }
        content.animate().cancel()
        content.animate().translationX(-dir * dp(170)).rotation(-dir * 7f).alpha(0f).setDuration(180)
            .setInterpolator(android.view.animation.AccelerateInterpolator(1.3f))
            .setUpdateListener { setBlur(content, it.animatedFraction * dp(6)) }
            .withEndAction {
                if (!cycling) return@withEndAction
                idx = (idx + dir + hist.size) % hist.size
                bindNotif(hist[idx])
                val t = target(Mode.EXPANDED)
                for (i in 0..3) tgt[i] = t[i]
                startLoop()
                content.rotation = 0f; content.translationX = 0f; content.translationY = dp(8)
                content.scaleX = 0.93f; content.scaleY = 0.93f; content.alpha = 0f
                setBlur(content, dp(5))
                vExp.playSequence()
                content.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).setInterpolator(EASE)
                    .setUpdateListener { setBlur(content, dp(5) * (1f - it.animatedFraction)) }
                    .withEndAction { cycling = false; setBlur(content, 0f); content.setLayerType(View.LAYER_TYPE_NONE, null) }
                    .start()
            }.start()
    }

    private var sx = 0f
    private var sy = 0f
    private var cx0 = 0f
    private var cy0 = 0f
    private var tsx = 0f
    private var tsy = 0f
    private var swiping = false
    private fun onPillTouch(ev: MotionEvent): Boolean {
        if (mode != Mode.COMPACT && mode != Mode.EXPANDED) return false
        if (cycling) return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { sx = ev.rawX; sy = ev.rawY; swiping = false; h.removeCallbacks(hideRun); content.animate().cancel() }
            MotionEvent.ACTION_MOVE -> if (mode == Mode.EXPANDED) {
                val dx = ev.rawX - sx; val dy = ev.rawY - sy
                if (!swiping && abs(dx) > dp(8) && abs(dx) > abs(dy)) swiping = true
                if (swiping) followFinger(dx)
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.rawX - sx; val dy = ev.rawY - sy
                when {
                    mode == Mode.EXPANDED && swiping && abs(dx) > dp(48) && abs(dx) > abs(dy) -> cycle(if (dx < 0) 1 else -1)
                    dy < -dp(28) && abs(dy) > abs(dx) -> {
                        resetContent()
                        if (S.bool("hidesys", true)) NotifListener.cancelKey(curItem?.sbnKey)
                        go(Mode.HIDDEN, null)
                        cards.restoreActive()
                    }
                    abs(dx) < dp(10) && abs(dy) < dp(10) -> {
                        resetContent()
                        if (mode == Mode.COMPACT) { setAux(false, false); go(Mode.EXPANDED, secsMs, replay = true) }
                        else { activateCurrent(); go(Mode.HIDDEN, null) }
                    }
                    else -> { resetContent(); scheduleHide(secsMs + (if (stackAmt > 0f) 2000 else 0)) }
                }
                swiping = false
            }
            MotionEvent.ACTION_CANCEL -> { resetContent(); swiping = false; scheduleHide(secsMs) }
        }
        return true
    }

    private fun activateCurrent() {
        val it = curItem ?: return
        if (it.onTap != null) it.onTap.invoke() else runCatching { it.open?.send() }
    }

    // =====================================================================================
    // punch-hole trigger
    // =====================================================================================
    private fun onTriggerTap() {
        when {
            mode == Mode.CARD -> cards.dismissShown()
            mode == Mode.CLIPBOARD || mode == Mode.VOLUME -> go(Mode.HIDDEN, null)
            cards.reopen() -> {}
            hist.isEmpty() -> openClipboard()
        }
    }

    private fun onTriggerLong() {
        trigger.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        if (mode == Mode.CLIPBOARD) { go(Mode.HIDDEN, null); return }
        if (hist.isEmpty()) { openClipboard(); return }
        idx = 0
        bindNotif(hist[0])
        go(Mode.EXPANDED, secsMs + 3000, replay = true)
        setAux(hist.size > 1, true)
    }

    // =====================================================================================
    // volume
    // =====================================================================================
    var volumeAt = 0L
        private set
    fun showVolume(pct: Int) {
        if (vVol.isScrubbing || cards.replying) return
        volumeAt = SystemClock.uptimeMillis()
        shade(false)
        vVol.setLevel(pct)
        if (mode != Mode.VOLUME) go(Mode.VOLUME, 2400) else scheduleHide(2400)
    }

    // =====================================================================================
    // clipboard
    // =====================================================================================
    fun openClipboard() {
        vClip.render()
        go(Mode.CLIPBOARD, clipMs)
    }

    fun onClipAdded(c: Clip, message: String? = null) {
        val fresh = mode != Mode.CLIPBOARD
        val d = if (fresh) 340L else 0L
        vClip.render(newClipId = c.id, select = c.id, delayMs = d)
        vClip.showSaved(message ?: "Saved to Clipboard", d)
        if (fresh) go(Mode.CLIPBOARD, clipMs)
        else {
            cur[0] = max(24f, cur[0] - 12f); cur[1] = max(24f, cur[1] - 8f)
            startLoop(); scheduleHide(clipMs)
        }
    }

    private fun toast(msg: String) { h.post { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() } }

    private fun setPrimary(c: Clip) {
        val cm = ctx.getSystemService(ClipboardManager::class.java)
        IslandService.ignoreClipUntil = SystemClock.uptimeMillis() + 1500
        val cd = if (c.type == "photo") ClipData.newUri(ctx.contentResolver, "photo", ClipStore.uri(ctx, c))
        else ClipData.newPlainText("clip", c.content)
        cm.setPrimaryClip(cd)
    }

    fun pasteClip(c: Clip) {
        runCatching { setPrimary(c) }.onFailure { toast("Couldn't access the clipboard"); return }
        scheduleHide(clipMs)
        val svc = PasteService.inst
        if (svc != null && S.bool("autopaste", true)) {
            h.postDelayed({
                if (svc.paste()) toast("Pasted")
                else if (c.type == "photo") offerShare(c) else toast("Copied — no text field in focus")
            }, 150)
        } else if (c.type == "photo") offerShare(c)
        else toast("Copied — paste it where you want")
    }

    private fun shareClip(c: Clip) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, ClipStore.uri(ctx, c))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Send photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun offerShare(c: Clip) {
        val item = Item("Island", "Drop not supported", "Tap to share the photo with another app", onTap = { shareClip(c) })
        notify(item, expand = true, record = false)
    }

    private fun offerPaste(c: Clip) {
        val item = Item("Island", "Drop not supported", "Tap to paste into the focused field", onTap = { pasteClip(c) })
        notify(item, expand = true, record = false)
    }

    private fun startDragOut(card: View, c: Clip) {
        val cd = if (c.type == "photo") ClipData.newUri(ctx.contentResolver, "photo", ClipStore.uri(ctx, c))
        else ClipData.newPlainText("clip", c.content)
        var flags = View.DRAG_FLAG_GLOBAL
        if (c.type == "photo") flags = flags or View.DRAG_FLAG_GLOBAL_URI_READ
        card.setOnDragListener { _, e ->
            if (e.action == DragEvent.ACTION_DRAG_ENDED) onDragOutEnded(c, e.result)
            true
        }
        h.removeCallbacks(hideRun)
        dragging = true
        card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        if (!card.startDragAndDrop(cd, View.DragShadowBuilder(card), c, flags)) { dragging = false; scheduleHide(clipMs) }
    }

    private fun onDragOutEnded(c: Clip, accepted: Boolean) {
        dragging = false
        if (accepted) { scheduleHide(clipMs); return }
        if (c.type == "photo") offerShare(c) else offerPaste(c)
    }

    private fun restoreTrigger() {
        tp.width = dp(78).toInt(); tp.height = dp(48).toInt(); tp.y = max(0, (dp(py) - dp(8)).toInt())
        runCatching { wm.updateViewLayout(trigger, tp) }
    }

    private fun onTriggerDrag(e: DragEvent): Boolean {
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                if (e.localState != null) return false
                val d = e.clipDescription
                dropKind = if (d?.hasMimeType("image/*") == true) "Photo" else "Text"
                tp.width = winW; tp.height = dp(py + 212).toInt(); tp.y = 0
                runCatching { wm.updateViewLayout(trigger, tp) }
                vClip.render()
                go(Mode.CLIPBOARD, null)
                vClip.showDrop(true, "Drop here to save $dropKind to Clipboard")
                return true
            }
            DragEvent.ACTION_DROP -> { vClip.showDrop(false); return handleDrop(e) }
            DragEvent.ACTION_DRAG_ENDED -> {
                restoreTrigger(); vClip.showDrop(false)
                if (mode == Mode.CLIPBOARD && !dragging) scheduleHide(clipMs)
            }
        }
        return true
    }

    private fun handleDrop(e: DragEvent): Boolean {
        val cd = e.clipData ?: return false
        runCatching {
            val cls = Class.forName("android.view.DragAndDropPermissions")
            val p = cls.getMethod("obtain", DragEvent::class.java).invoke(null, e)
            cls.getMethod("takeTransient").invoke(p)
        }
        val saved = try { ClipStore.importClip(ctx, cd) } catch (_: Exception) { null }
        if (saved == null) {
            notify(Item("Island", "Couldn't save item", "That app didn't share the file. Try copying it instead."), record = false)
            return true
        }
        val kind = when (saved.type) { "photo" -> "Photo"; "link" -> "Link"; else -> "Text" }
        onClipAdded(saved, "Saved $kind to Clipboard Island")
        return true
    }

    fun previewSetting(key: String, sample: Item) {
        layout()
        if (key == "secs") return
        if (key == "kw") { openClipboard(); return }
        val shape = key == "cw" || key == "ch"
        if (mode == Mode.HIDDEN || (shape && mode != Mode.COMPACT) || (key == "ew" && mode != Mode.EXPANDED)) {
            bindNotif(hist.getOrNull(idx) ?: sample)
            go(if (shape) Mode.COMPACT else Mode.EXPANDED, secsMs)
        } else if (mode != Mode.CLIPBOARD) scheduleHide(secsMs)
    }
}
