package com.apex.island

import android.app.*
import android.content.*
import android.graphics.*
import android.hardware.camera2.*
import android.media.MediaMetadata
import android.media.session.*
import android.media.session.MediaController
import android.os.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** Download, flashlight, reply and music contents of the island. */
class Cards(private val ctx: Context, private val island: Island) {
    var replying = false
    private val h = Handler(Looper.getMainLooper())
    private fun d(v: Int) = ctx.dpi(v)

    private fun text(s: String, sp: Float = 13f) = TextView(ctx).apply {
        text = s; textSize = sp; setTextColor(Color.WHITE); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private fun button(s: String, f: () -> Unit) = text(s, 18f).apply {
        gravity = Gravity.CENTER; minWidth = d(40); minHeight = d(40); setOnClickListener { f() }
    }
    private fun row(vararg v: View) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        v.forEach { addView(it, if (it is SeekBar || it is ProgressBar || it is EditText || it.tag == "w") LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(-2, -2)) }
    }
    private fun column(vararg v: View) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(d(14), d(6), d(14), d(6)); v.forEach { addView(it, LinearLayout.LayoutParams(-1, -2)) }
    }
    private fun seek(onUser: (Int) -> Unit, onDone: (Int) -> Unit = {}) = SeekBar(ctx).apply {
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) onUser(p) }
            override fun onStartTrackingTouch(s: SeekBar) { island.hold() }
            override fun onStopTrackingTouch(s: SeekBar) { onDone(s.progress); island.release(5000) }
        })
    }

    // ---- download ----
    private var dlKey = ""
    private val dlIcon = ImageView(ctx)
    private val dlName = text("", 14f)
    private val dlSite = text("", 12f).apply { alpha = 0.65f }
    private val dlPct = text("", 12f).apply { gravity = Gravity.END }
    private val dlInfo = text("", 12f).apply { alpha = 0.75f }
    private val dlBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        val fill = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF2F6FE0.toInt(), 0xFF3CC9A0.toInt(), 0xFF2F6FE0.toInt())).apply { cornerRadius = d(3).toFloat() }
        progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(roundBg(0x66FFFFFF, d(3).toFloat()),
            android.graphics.drawable.ClipDrawable(fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL))).apply {
            setId(0, android.R.id.background); setId(1, android.R.id.progress)
        }
        minimumHeight = d(5); max = 1000
    }
    private var dlAction: PendingIntent? = null
    private val dlCard by lazy {
        val names = column(dlName, dlSite).apply { tag = "w"; setPadding(d(12), 0, 0, 0) }
        val top = row(dlIcon, names).apply { getChildAt(0).layoutParams = LinearLayout.LayoutParams(d(46), d(46)) }
        val left = column(top, dlPct, dlBar, dlInfo).apply { tag = "w"; setPadding(0, 0, d(10), 0); dlBar.layoutParams.height = d(5) }
        val pause = round("❚❚", 0x33FFFFFF, Color.WHITE) { runCatching { dlAction?.send() } }
        column(row(left, pause))
    }

    fun download(key: String, name: String, site: String, info: String, pct: Int, icon: android.graphics.drawable.Drawable?, action: PendingIntent?) {
        dlName.text = name; dlSite.text = site; dlInfo.text = info; dlPct.text = if (pct < 0) "" else "$pct%"
        dlIcon.setImageDrawable(icon); dlAction = action
        dlBar.isIndeterminate = pct < 0
        if (pct >= 0) android.animation.ObjectAnimator.ofInt(dlBar, "progress", pct * 10).setDuration(450).start()
        if (key != dlKey && !replying) { dlKey = key; island.card(dlCard, 132, 6000, 0xE61E1830.toInt(), 344) }
    }

    // ---- flashlight ----
    private val cam = ctx.getSystemService(CameraManager::class.java)
    private var torchId = ""
    private val torchBar = Slider()
    private val torchCard by lazy {
        torchBar.tag = "w"
        val off = round("⏻", Color.WHITE, Color.BLACK) { runCatching { cam.setTorchMode(torchId, false) }; island.close() }
        off.textSize = 24f
        column(row(torchBar, View(ctx).apply { minimumWidth = d(12) }, off).apply { getChildAt(0).layoutParams = LinearLayout.LayoutParams(0, d(52), 1f) })
            .apply { setPadding(d(14), d(6), d(10), d(6)) }
    }
    private inner class Slider : View(ctx) {
        var max = 1
        var level = 1
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = h / 2
            p.color = 0x40FFFFFF; c.drawRoundRect(0f, 0f, w, h, r, r, p)
            p.color = Color.WHITE; c.drawRoundRect(0f, 0f, h + (w - h) * level / max, h, r, r, p)
            p.color = Color.BLACK; p.textSize = h * 0.42f; c.drawText("🔦", h * 0.35f, h * 0.65f, p)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            parent.requestDisallowInterceptTouchEvent(true)
            island.hold()
            val n = Math.round((e.x / width).coerceIn(0f, 1f) * max).coerceAtLeast(1)
            if (n != level && max > 1 && Build.VERSION.SDK_INT >= 33) {
                level = n; invalidate(); runCatching { cam.turnOnTorchWithStrengthLevel(torchId, n) }
            }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) island.release(5000)
            return true
        }
    }
    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, on: Boolean) {
            if (on) {
                torchId = id
                torchBar.max = if (Build.VERSION.SDK_INT >= 33) cam.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1 else 1
                torchBar.level = if (Build.VERSION.SDK_INT >= 33 && torchBar.max > 1) cam.getTorchStrengthLevel(id) else torchBar.max
                torchBar.invalidate()
                if (!replying) island.card(torchCard, 68, 5000, 0xCC4A4458.toInt(), 344)
            } else if (id == torchId && island.shown === torchCard) island.close()
        }
    }

    // ---- reply ----
    fun reply(item: Item) {
        val action = item.reply ?: return
        val input = EditText(ctx).apply { hint = "Reply…"; textSize = 14f; setTextColor(Color.BLACK); setHintTextColor(0xFF77777F.toInt()); isSingleLine = true; background = roundBg(0x18000000, d(20).toFloat()); setPadding(d(14), d(9), d(14), d(9)) }
        val send = button("➤") {
            val s = input.text.toString()
            if (s.isNotBlank()) {
                val i = Intent()
                val extras = Bundle()
                action.remoteInputs?.forEach { extras.putCharSequence(it.resultKey, s) }
                RemoteInput.addResultsToIntent(action.remoteInputs, i, extras)
                val ok = runCatching { action.actionIntent.send(ctx, 0, i) }.isSuccess
                if (ok) done() else Toast.makeText(ctx, "Reply failed", Toast.LENGTH_SHORT).show()
            }
        }
        send.setTextColor(0xFF6B4EFF.toInt())
        replying = true
        island.card(column(row(text(item.sender).apply { tag = "w"; setTextColor(Color.BLACK) }, button("✕") { done() }.apply { setTextColor(Color.BLACK) }), row(input, send)), 108, null, 0xEEF4F8FF.toInt(), 340)
        island.focus(true)
        h.postDelayed({ input.requestFocus(); ctx.getSystemService(InputMethodManager::class.java).showSoftInput(input, 0) }, 250)
    }
    private fun done() { replying = false; island.focus(false); island.close() }

    // ---- music ----
    private var player: MediaController? = null
    private var dismissed = ""
    private var big = false
    private val art = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private fun cover(r: Int) = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = roundBg(0xFF444448.toInt(), d(r).toFloat())
    }
    private val thumb = cover(12)
    private val miniThumb = cover(14)
    private val title = text("", 14f)
    private val miniTitle = text("", 12f)
    private val artist = text("", 12f).apply { alpha = 0.65f }
    private val time = text("", 11f)
    private val total = text("", 11f)
    private val pos = seek({}, { player?.transportControls?.seekTo(it * 1000L) })
    private val play = button("⏸") { player?.let { if (playing()) it.transportControls.pause() else it.transportControls.play() } }
    private val drift = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 7000; repeatCount = -1; repeatMode = 2
        addUpdateListener { val f = it.animatedValue as Float; art.scaleX = 1.4f + 0.5f * f; art.scaleY = art.scaleX; art.translationX = d(50) * (f - 0.5f) }
    }
    private val mini by lazy {
        row(miniThumb, View(ctx).apply { tag = "w" }, miniTitle).apply {
            setPadding(d(4), 0, d(12), 0)
            getChildAt(0).layoutParams = LinearLayout.LayoutParams(d(66), d(28))
            getChildAt(2).layoutParams = LinearLayout.LayoutParams(d(72), -2)
            setOnClickListener { showMusic(true) }
        }
    }
    private val musicCard by lazy {
        val names = column(title, artist).apply { tag = "w"; setPadding(d(12), 0, 0, 0) }
        val head = row(thumb, names, button("✕") { dismissed = title.text.toString(); island.close() })
        head.getChildAt(0).layoutParams = LinearLayout.LayoutParams(d(48), d(48))
        val gap = { View(ctx).apply { tag = "w" } }
        val keys = row(gap(), button("⏮") { player?.transportControls?.skipToPrevious() }, gap(), play, gap(), button("⏭") { player?.transportControls?.skipToNext() }, gap())
        FrameLayout(ctx).apply {
            addView(art, FrameLayout.LayoutParams(-1, -1))
            addView(View(ctx).apply { setBackgroundColor(0x77000000) }, FrameLayout.LayoutParams(-1, -1))
            addView(column(head, keys, row(time, pos, total)))
            setOnClickListener { showMusic(false) }
        }
    }
    private fun playing() = player?.playbackState?.state == PlaybackState.STATE_PLAYING

    private val tick = object : Runnable {
        override fun run() {
            val st = player?.playbackState ?: return
            if (island.shown !== musicCard) { drift.pause(); return }
            val now = st.position + if (playing()) ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong() else 0L
            val s = (now / 1000).toInt()
            if (!pos.isPressed) pos.progress = s
            time.text = "%d:%02d".format(s / 60, s % 60); total.text = "%d:%02d".format(pos.max / 60, pos.max % 60)
            h.postDelayed(this, 1000)
        }
    }

    fun media(c: MediaController?) {
        player = c
        if (c == null || !playing()) { play.text = "▶"; if (c == null && (island.shown === musicCard || island.shown === mini)) island.close(); return }
        play.text = "⏸"
        val m = c.metadata ?: return
        title.text = m.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(); miniTitle.text = title.text
        artist.text = m.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        pos.max = (m.getLong(MediaMetadata.METADATA_KEY_DURATION) / 1000).toInt()
        val b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
        // tiny bitmap scaled back up = soft blur on every Android version
        thumb.setImageBitmap(b); miniThumb.setImageBitmap(b)
        art.setImageBitmap(b?.let { Bitmap.createScaledBitmap(it, 24, 24, true) })
        if (island.mode == Island.Mode.HIDDEN) restoreMusic()
    }

    private fun showMusic(expanded: Boolean) {
        big = expanded
        if (big) {
            island.card(musicCard, 168, 8000, 0xFF222226.toInt(), 344)
            if (drift.isStarted) drift.resume() else drift.start()
        } else { drift.pause(); island.card(mini, 36, null, 0xFF000000.toInt(), 214) }
        h.removeCallbacks(tick); h.post(tick)
    }

    fun restoreMusic(): Boolean {
        if (replying || !playing() || dismissed == title.text.toString()) return false
        if (island.shown !== mini) showMusic(false)
        return true
    }

    private fun round(s: String, bg: Int, fg: Int, f: () -> Unit) = button(s, f).apply {
        setTextColor(fg); background = roundBg(bg, d(30).toFloat()); minWidth = d(52); minHeight = d(52)
    }

    init { cam.registerTorchCallback(torchCb, h) }
    fun release() { drift.cancel(); cam.unregisterTorchCallback(torchCb); h.removeCallbacksAndMessages(null) }
}
