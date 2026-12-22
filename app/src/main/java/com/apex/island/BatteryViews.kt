package com.apex.island

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Live battery telemetry snapshot fed by IslandService (real broadcasts or Settings demo). */
data class BatteryState(
    val level: Int = 80,
    val charging: Boolean = false,
    val plugType: String = "Fast",
    val tempC: Float = 34.2f,
    val voltageV: Float = 4.18f,
    val health: String = "Good",
    val isDemo: Boolean = false
)

/**
 * Exact color palettes matching the reference "My Energy" video:
 * - Red (<= 20%): vivid coral-rose glow & Soft Fluid tint
 * - Yellow / Amber (21%..60%): warm golden amber glow & Soft Fluid tint
 * - Green (61%..100%): vibrant emerald green glow & Soft Fluid tint
 */
object BatteryPalette {
    data class Tier(
        val accent: Int,
        val fillStart: Int,
        val fillEnd: Int,
        val glow: Int,
        val tintTopDark: Int,
        val tintMidDark: Int,
        val tintTopLight: Int,
        val tintMidLight: Int,
        val textOnEmptyLight: Int
    )

    val RED = Tier(
        accent = 0xFFF43F5E.toInt(),
        fillStart = 0xFFFF7A90.toInt(),
        fillEnd = 0xFFF23556.toInt(),
        glow = 0xFFFF526E.toInt(),
        tintTopDark = 0xA3F43F5E.toInt(),
        tintMidDark = 0x3DFF5C78,
        tintTopLight = 0xE0F43F5E.toInt(),
        tintMidLight = 0x78FF99AC,
        textOnEmptyLight = 0xFFE83350.toInt()
    )

    val AMBER = Tier(
        accent = 0xFFF5A623.toInt(),
        fillStart = 0xFFFFD86B.toInt(),
        fillEnd = 0xFFF49D16.toInt(),
        glow = 0xFFFFBE3D.toInt(),
        tintTopDark = 0xA3F5A623.toInt(),
        tintMidDark = 0x3DFBBF24,
        tintTopLight = 0xE0F5A623.toInt(),
        tintMidLight = 0x78FDE28A,
        textOnEmptyLight = 0xFFD9860A.toInt()
    )

    val GREEN = Tier(
        accent = 0xFF1EC968.toInt(),
        fillStart = 0xFF5EEB9C.toInt(),
        fillEnd = 0xFF18BD60.toInt(),
        glow = 0xFF34E584.toInt(),
        tintTopDark = 0xA318CC68.toInt(),
        tintMidDark = 0x3D20C96A,
        tintTopLight = 0xE01CC966.toInt(),
        tintMidLight = 0x766BF0A4,
        textOnEmptyLight = 0xFF15A856.toInt()
    )

    fun forLevel(level: Int): Tier = when {
        level <= 20 -> RED
        level <= 60 -> AMBER
        else -> GREEN
    }

    fun lerpColor(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val aa = Color.alpha(a); val ra = Color.red(a); val ga = Color.green(a); val ba = Color.blue(a)
        val ab = Color.alpha(b); val rb = Color.red(b); val gb = Color.green(b); val bb = Color.blue(b)
        return Color.argb(
            (aa + (ab - aa) * f).roundToInt(),
            (ra + (rb - ra) * f).roundToInt(),
            (ga + (gb - ga) * f).roundToInt(),
            (ba + (bb - ba) * f).roundToInt()
        )
    }

    fun lerpTier(a: Tier, b: Tier, t: Float): Tier {
        if (t <= 0.001f) return a
        if (t >= 0.999f) return b
        return Tier(
            accent = lerpColor(a.accent, b.accent, t),
            fillStart = lerpColor(a.fillStart, b.fillStart, t),
            fillEnd = lerpColor(a.fillEnd, b.fillEnd, t),
            glow = lerpColor(a.glow, b.glow, t),
            tintTopDark = lerpColor(a.tintTopDark, b.tintTopDark, t),
            tintMidDark = lerpColor(a.tintMidDark, b.tintMidDark, t),
            tintTopLight = lerpColor(a.tintTopLight, b.tintTopLight, t),
            tintMidLight = lerpColor(a.tintMidLight, b.tintMidLight, t),
            textOnEmptyLight = lerpColor(a.textOnEmptyLight, b.textOnEmptyLight, t)
        )
    }
}

/**
 * Lightweight, zero-allocation floating luminous particle field (ZERO BlurMaskFilter).
 * Draws crisp glowing white/tinted micro-dots drifting gently across the colored Soft Fluid zone.
 */
private class EnergyParticles(private val count: Int, private val maxYFrac: Float) {
    private val x = FloatArray(count)
    private val y = FloatArray(count)
    private val vx = FloatArray(count)
    private val vy = FloatArray(count)
    private val radDp = FloatArray(count)
    private val phase = FloatArray(count)
    private val baseAlpha = FloatArray(count)

    init {
        for (i in 0 until count) {
            val s1 = ((i * 0.6180339f) % 1f)
            val s2 = (((i * 0.3819660f) + 0.17f) % 1f)
            val s3 = (((i * 0.7548776f) + 0.31f) % 1f)
            x[i] = s1
            y[i] = s2 * maxYFrac
            vx[i] = (s3 - 0.5f) * 0.036f
            vy[i] = -(0.026f + s3 * 0.044f)
            radDp[i] = 0.45f + (i % 4) * 0.15f
            phase[i] = i * 1.37f
            baseAlpha[i] = 0.48f + (i % 5) * 0.11f
        }
    }

    fun stepAndDraw(
        c: Canvas, w: Float, h: Float, dt: Float, timeSec: Float,
        density: Float, charging: Boolean, tintColor: Int, p: Paint
    ) {
        if (w <= 2f || h <= 2f) return
        val speedMul = if (charging) 1.55f else 1.0f
        p.style = Paint.Style.FILL
        val tr = Color.red(tintColor); val tg = Color.green(tintColor); val tb = Color.blue(tintColor)

        for (i in 0 until count) {
            var nx = x[i] + vx[i] * dt * speedMul
            var ny = y[i] + vy[i] * dt * speedMul
            if (charging) nx += (0.5f - nx) * dt * 0.14f
            if (ny < 0.02f) { ny = maxYFrac; nx = (nx + 0.29f) % 1f }
            if (nx < 0.02f) nx += 0.96f
            if (nx > 0.98f) nx -= 0.96f
            x[i] = nx; y[i] = ny

            val px = nx * w
            val py = ny * h
            val vFade = (1f - (ny / maxYFrac).coerceIn(0f, 1f) * 0.58f).coerceIn(0.18f, 1f)
            val twinkle = 0.42f + 0.58f * (0.5f + 0.5f * sin((timeSec * (1.8f + (i % 3) * 0.6f) + phase[i]).toDouble()).toFloat())
            val a = (baseAlpha[i] * vFade * twinkle).coerceIn(0f, 1f)
            val r = radDp[i] * density

            // Soft outer halo (pure circle, zero BlurMaskFilter!)
            p.color = Color.argb((255 * a * 0.30f).toInt(), (tr + 255) / 2, (tg + 255) / 2, (tb + 255) / 2)
            c.drawCircle(px, py, r * 1.7f, p)

            // Crisp bright white core sparkle
            p.color = Color.argb((255 * a * 0.95f).toInt(), 255, 255, 255)
            c.drawCircle(px, py, r, p)
        }
    }
}

/** Thin progress arc with the number in the middle. */
internal fun drawPercentRing(c: Canvas, cx: Float, cy: Float, r: Float, pct: Float, label: String, color: Int, textColor: Int, p: Paint) {
    val sw = r * 0.19f
    p.shader = null
    p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.strokeCap = Paint.Cap.ROUND
    p.color = (color and 0x00FFFFFF) or 0x38000000
    c.drawCircle(cx, cy, r - sw / 2f, p)
    p.color = color
    c.drawArc(cx - r + sw / 2f, cy - r + sw / 2f, cx + r - sw / 2f, cy + r - sw / 2f, -90f, pct.coerceIn(0f, 100f) * 3.6f, false, p)
    p.style = Paint.Style.FILL; p.color = textColor; p.textAlign = Paint.Align.CENTER
    p.textSize = r * 0.82f; p.isFakeBoldText = true
    c.drawText(label, cx, cy - (p.ascent() + p.descent()) / 2f, p)
    p.isFakeBoldText = false
}

/** Shared vector lightning bolt helper (pre-allocated Path, zero GC). */
private fun drawBolt(c: Canvas, path: Path, cx: Float, cy: Float, h: Float, color: Int, p: Paint) {
    val w = h * 0.62f
    path.reset()
    path.moveTo(cx + w * 0.12f, cy - h * 0.50f)
    path.lineTo(cx - w * 0.48f, cy + h * 0.06f)
    path.lineTo(cx - w * 0.04f, cy + h * 0.06f)
    path.lineTo(cx - w * 0.16f, cy + h * 0.50f)
    path.lineTo(cx + w * 0.48f, cy - h * 0.08f)
    path.lineTo(cx + w * 0.05f, cy - h * 0.08f)
    path.close()
    p.style = Paint.Style.FILL
    p.color = color
    c.drawPath(path, p)
}

/**
 * COMPACT BATTERY & CHARGING ISLAND (`bat_mini`, default 156×34dp):
 * - Left: 3D frosted horizontal battery with animated colored liquid fill (green / amber / red)
 * - Right: bold percentage (unplugged / low battery) that smoothly morphs into a glowing ⚡ lightning bolt when charging!
 * - Background: Soft Fluid color tint wash + drifting luminous particles.
 */
class BatteryMiniView(private val ctx: Context) : View(ctx) {
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var onExpand: (() -> Unit)? = null

    private var pal = GlassTheme.resolve(ctx, false)
    private var state = BatteryState()

    private var animLevel = 80f
    private var targetLevel = 80f
    private var boltMorph = 0f       // 0f = percentage text, 1f = glowing lightning icon
    private var targetBolt = 0f
    private var boltDelayUntil = 0L

    private var fromTier = BatteryPalette.GREEN
    private var toTier = BatteryPalette.GREEN
    private var tierProgress = 1f

    private var lastFrameNs = 0L
    private var elapsedSec = 0f
    private var animRunning = false

    private val particles = EnergyParticles(10, 0.96f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val innerRect = RectF()
    private val nubRect = RectF()
    private val clipPath = Path()
    private val boltPath = Path()

    private val glowMatrix = Matrix()
    private val shimmerMatrix = Matrix()
    private val unitGlow = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xFFFFFFFF.toInt(), 0x55FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    private val unitShimmer = LinearGradient(
        -1f, 0f, 1f, 0f,
        intArrayOf(0x00FFFFFF, 0x88FFFFFF.toInt(), 0x00FFFFFF),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    private var cachedWashShader: LinearGradient? = null
    private var cachedFillShader: LinearGradient? = null
    private var cachedGlowFilter: PorterDuffColorFilter? = null
    private var cacheKey = 0
    private var cacheW = -1
    private var cacheH = -1

    init {
        isClickable = true
        setOnClickListener { onExpand?.invoke() }
    }

    fun applyTheme(palette: GlassTheme.Palette) {
        pal = palette
        cacheKey = 0
        invalidate()
    }

    fun update(next: BatteryState, playChargeMorph: Boolean = false) {
        val nextTier = BatteryPalette.forLevel(next.level)
        if (nextTier !== toTier) {
            fromTier = currentTier()
            toTier = nextTier
            tierProgress = 0f
        }
        state = next
        targetLevel = next.level.coerceIn(0, 100).toFloat()
        if (playChargeMorph && next.charging) {
            boltMorph = 0f
            targetBolt = 1f
            boltDelayUntil = SystemClock.uptimeMillis() + 380L
            animLevel = max(8f, targetLevel - 16f)
        } else {
            boltDelayUntil = 0L
            targetBolt = if (next.charging) 1f else 0f
            if (!animRunning) animLevel = targetLevel
        }
        ensureAnim()
    }

    private fun currentTier(): BatteryPalette.Tier = BatteryPalette.lerpTier(fromTier, toTier, tierProgress)

    private fun ensureShaders(w: Int, h: Int, tier: BatteryPalette.Tier, darkMode: Boolean) {
        val key = tier.accent * 31 + tier.fillStart * 17 + (if (darkMode) 1 else 2)
        if (w == cacheW && h == cacheH && key == cacheKey && cachedWashShader != null) return
        cacheW = w; cacheH = h; cacheKey = key
        val wf = w.toFloat().coerceAtLeast(1f)
        val washLeft = if (darkMode) tier.tintTopDark else tier.tintTopLight
        val washMid = if (darkMode) tier.tintMidDark else tier.tintMidLight
        cachedWashShader = LinearGradient(
            0f, 0f, wf, 0f,
            intArrayOf(
                Color.argb((Color.alpha(washLeft) * 0.65f).toInt(), Color.red(washLeft), Color.green(washLeft), Color.blue(washLeft)),
                Color.argb((Color.alpha(washMid) * 0.75f).toInt(), Color.red(washMid), Color.green(washMid), Color.blue(washMid)),
                Color.argb((Color.alpha(washLeft) * 0.45f).toInt(), Color.red(washLeft), Color.green(washLeft), Color.blue(washLeft))
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        cachedFillShader = LinearGradient(dp(12f), 0f, dp(40f), h.toFloat(), tier.fillStart, tier.fillEnd, Shader.TileMode.CLAMP)
        cachedGlowFilter = PorterDuffColorFilter(tier.glow, PorterDuff.Mode.SRC_IN)
    }

    private fun ensureAnim() {
        if (!animRunning && isAttachedToWindow && visibility == VISIBLE) {
            animRunning = true
            lastFrameNs = SystemClock.elapsedRealtimeNanos()
            postInvalidateOnAnimation()
        } else {
            invalidate()
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) ensureAnim() else animRunning = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) ensureAnim()
    }

    override fun onDetachedFromWindow() {
        animRunning = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 4f || h <= 4f) return

        val nowNs = SystemClock.elapsedRealtimeNanos()
        val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.04f)
        lastFrameNs = nowNs
        elapsedSec += dt

        animLevel += (targetLevel - animLevel) * min(1f, dt * 8.5f)
        if (abs(targetLevel - animLevel) < 0.08f) animLevel = targetLevel
        if (tierProgress < 1f) tierProgress = min(1f, tierProgress + dt * 2.4f)

        val nowMs = SystemClock.uptimeMillis()
        if (nowMs >= boltDelayUntil) {
            boltMorph += (targetBolt - boltMorph) * min(1f, dt * 7.8f)
            if (abs(targetBolt - boltMorph) < 0.004f) boltMorph = targetBolt
        }

        val tier = currentTier()
        val darkMode = !pal.isSoftFluid || pal.isDark
        ensureShaders(width, height, tier, darkMode)

        // 1. Soft Fluid colored tint wash
        p.style = Paint.Style.FILL
        p.shader = cachedWashShader
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null

        // 2. Drifting luminous energy micro-particles
        particles.stepAndDraw(c, w, h, dt, elapsedSec, density, state.charging, tier.accent, p)

        // 3. Left: 3D frosted mini battery icon
        val batW = dp(28f)
        val batH = dp(14.5f)
        val batL = dp(11f)
        val batT = (h - batH) * 0.5f
        val batR = dp(4.5f)
        val fillFrac = (animLevel / 100f).coerceIn(0.06f, 1f)

        glowMatrix.reset()
        glowMatrix.setScale(dp(18f), dp(12f))
        glowMatrix.postTranslate(batL + batW * fillFrac * 0.55f, h * 0.5f)
        unitGlow.setLocalMatrix(glowMatrix)
        p.shader = unitGlow
        p.colorFilter = cachedGlowFilter
        p.alpha = if (darkMode) 115 else 85
        c.drawOval(batL - dp(4f), batT - dp(5f), batL + batW + dp(6f), batT + batH + dp(5f), p)
        p.shader = null; p.colorFilter = null; p.alpha = 255

        rect.set(batL, batT, batL + batW, batT + batH)
        p.style = Paint.Style.FILL
        p.color = if (darkMode) 0x38FFFFFF else 0x85FFFFFF.toInt()
        c.drawRoundRect(rect, batR, batR, p)

        val pad = dp(1.5f)
        innerRect.set(batL + pad, batT + pad, batL + batW - pad, batT + batH - pad)
        val innerR = max(dp(2f), batR - pad)
        c.save()
        clipPath.reset(); clipPath.addRoundRect(innerRect, innerR, innerR, Path.Direction.CW); c.clipPath(clipPath)
        val fillW = max(dp(3.5f), innerRect.width() * fillFrac)
        p.shader = cachedFillShader
        c.drawRoundRect(innerRect.left, innerRect.top, innerRect.left + fillW, innerRect.bottom, innerR, innerR, p)
        if (state.charging) {
            val waveX = innerRect.left + ((elapsedSec * 1.15f) % 1.4f - 0.2f) * fillW
            shimmerMatrix.reset()
            shimmerMatrix.setScale(dp(8f), 1f)
            shimmerMatrix.postTranslate(waveX, 0f)
            unitShimmer.setLocalMatrix(shimmerMatrix)
            p.shader = unitShimmer
            c.drawRect(innerRect.left, innerRect.top, innerRect.left + fillW, innerRect.bottom, p)
        }
        p.shader = null
        c.restore()

        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.05f)
        p.color = if (darkMode) 0x8CFFFFFF.toInt() else 0xCCFFFFFF.toInt()
        c.drawRoundRect(rect, batR, batR, p)

        val nubW = dp(2.4f); val nubH = dp(6.2f)
        nubRect.set(batL + batW + dp(1.1f), (h - nubH) * 0.5f, batL + batW + dp(1.1f) + nubW, (h + nubH) * 0.5f)
        p.style = Paint.Style.FILL
        p.color = if (animLevel >= 98f) tier.accent else (if (darkMode) 0x99FFFFFF.toInt() else 0xB8FFFFFF.toInt())
        c.drawRoundRect(nubRect, dp(1.2f), dp(1.2f), p)

        // 4. Right: percent arc; a small bolt sits on the battery while charging
        val rr = (h * 0.5f - dp(4f)).coerceAtLeast(dp(8f))
        val textCol = if (darkMode) Color.WHITE else tier.textOnEmptyLight
        drawPercentRing(c, w - rr - dp(6f), h * 0.5f, rr, animLevel, "${animLevel.roundToInt()}", tier.fillStart, textCol, p)
        if (boltMorph > 0.02f) drawBolt(c, boltPath, batL + batW * 0.5f, h * 0.5f, dp(12f) * boltMorph, Color.WHITE, p)

        if (animRunning && isAttachedToWindow && visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }
}

/**
 * FULL BATTERY CARD (`bat_card`, default 320×214dp) — Exact match to the reference video:
 * - Soft Fluid translucent glass + top-down Green / Yellow / Red optical tint wash
 * - Drifting glowing white/tinted micro-particles across the background
 * - Top-left status title + top-right circular frosted close/collapse button
 * - Center 3D frosted glass horizontal battery with glowing animated fill, specular sheen,
 *   right rounded terminal nub, and dual-clip high-contrast bold percentage (`80%` / `60%` / `20%`)
 * - Bottom info row (`⚡ Charging · Fast` · `20% used`) + 2-pill glass segmented switcher (`Energy` | `Details`)
 */
class BatteryCardView(private val ctx: Context) : View(ctx) {
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    var onClose: (() -> Unit)? = null
    var onToggleDemoTier: (() -> Unit)? = null

    private var pal = GlassTheme.resolve(ctx, false)
    private var state = BatteryState()

    private var animLevel = 80f
    private var targetLevel = 80f
    private var fromTier = BatteryPalette.GREEN
    private var toTier = BatteryPalette.GREEN
    private var tierProgress = 1f

    private var lastFrameNs = 0L
    private var elapsedSec = 0f
    private var animRunning = false

    private val particles = EnergyParticles(24, 0.72f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val pctP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val infoP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val tabP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val batRect = RectF()
    private val innerBatRect = RectF()
    private val nubRect = RectF()
    private val closeRect = RectF()
    private val tabBarRect = RectF()
    private val tabPillRect = RectF()
    private val clipPath = Path()
    private val boltPath = Path()

    private val glowMatrix = Matrix()
    private val shimmerMatrix = Matrix()
    private val unitGlow = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xFFFFFFFF.toInt(), 0x55FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.52f, 1f),
        Shader.TileMode.CLAMP
    )
    private val unitShimmer = LinearGradient(
        -1f, 0f, 1f, 0f,
        intArrayOf(0x00FFFFFF, 0x72FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP
    )
    private var cachedTopTintShader: LinearGradient? = null
    private var cachedBatBgShader: LinearGradient? = null
    private var cachedBatRimShader: LinearGradient? = null
    private var cachedFillShader: LinearGradient? = null
    private var cachedFillSpecShader: LinearGradient? = null
    private var cachedCornerFilter: PorterDuffColorFilter? = null
    private var cachedGlowFilter: PorterDuffColorFilter? = null
    private var cacheKey = 0
    private var cacheW = -1
    private var cacheH = -1

    fun applyTheme(palette: GlassTheme.Palette) {
        pal = palette
        cacheKey = 0
        invalidate()
    }

    fun update(next: BatteryState, animateFrom: Float? = null) {
        val nextTier = BatteryPalette.forLevel(next.level)
        if (nextTier !== toTier) {
            fromTier = currentTier()
            toTier = nextTier
            tierProgress = 0f
        }
        state = next
        targetLevel = next.level.coerceIn(0, 100).toFloat()
        if (animateFrom != null) animLevel = animateFrom.coerceIn(0f, 100f)
        else if (!animRunning) animLevel = targetLevel
        ensureAnim()
    }

    private fun currentTier(): BatteryPalette.Tier = BatteryPalette.lerpTier(fromTier, toTier, tierProgress)

    private fun ensureShaders(w: Int, h: Int, tier: BatteryPalette.Tier, darkMode: Boolean) {
        val key = tier.accent * 31 + tier.fillStart * 17 + (if (darkMode) 1 else 2)
        if (w == cacheW && h == cacheH && key == cacheKey && cachedTopTintShader != null) return
        cacheW = w; cacheH = h; cacheKey = key

        val wf = w.toFloat().coerceAtLeast(1f)
        val hf = h.toFloat().coerceAtLeast(1f)
        val topTint = if (darkMode) tier.tintTopDark else tier.tintTopLight
        val midTint = if (darkMode) tier.tintMidDark else tier.tintMidLight

        cachedTopTintShader = LinearGradient(
            0f, 0f, 0f, hf * 0.84f,
            intArrayOf(topTint, midTint, 0x00000000),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )

        val batW = min(wf * 0.54f, dp(170f))
        val batH = min(hf * 0.37f, dp(76f))
        val totalGroupW = batW + dp(12f)
        val batL = (wf - totalGroupW) * 0.5f
        val batT = dp(40f)
        val batB = batT + batH
        val inset = dp(4.5f)

        cachedBatBgShader = LinearGradient(
            0f, batT, 0f, batB,
            if (darkMode) 0x36FFFFFF else 0xB8FFFFFF.toInt(),
            if (darkMode) 0x1AFFFFFF else 0x92FFFFFF.toInt(),
            Shader.TileMode.CLAMP
        )
        cachedBatRimShader = LinearGradient(
            0f, batT, 0f, batB,
            if (darkMode) 0x99FFFFFF.toInt() else 0xEBFFFFFF.toInt(),
            if (darkMode) 0x33FFFFFF else 0x80FFFFFF.toInt(),
            Shader.TileMode.CLAMP
        )
        cachedFillShader = LinearGradient(
            batL + inset, batT + inset, batL + batW - inset, batB - inset,
            intArrayOf(tier.fillStart, tier.accent, tier.fillEnd),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        cachedFillSpecShader = LinearGradient(
            0f, batT + inset, 0f, batT + inset + (batH - inset * 2f) * 0.42f,
            0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
        )
        cachedCornerFilter = PorterDuffColorFilter(tier.fillStart, PorterDuff.Mode.SRC_IN)
        cachedGlowFilter = PorterDuffColorFilter(tier.glow, PorterDuff.Mode.SRC_IN)
    }

    private fun ensureAnim() {
        if (!animRunning && isAttachedToWindow && visibility == VISIBLE) {
            animRunning = true
            lastFrameNs = SystemClock.elapsedRealtimeNanos()
            postInvalidateOnAnimation()
        } else {
            invalidate()
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) ensureAnim() else animRunning = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) ensureAnim()
    }

    override fun onDetachedFromWindow() {
        animRunning = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 8f || h <= 8f) return

        val nowNs = SystemClock.elapsedRealtimeNanos()
        val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.04f)
        lastFrameNs = nowNs
        elapsedSec += dt

        animLevel += (targetLevel - animLevel) * min(1f, dt * 7.2f)
        if (abs(targetLevel - animLevel) < 0.08f) animLevel = targetLevel
        if (tierProgress < 1f) tierProgress = min(1f, tierProgress + dt * 2.1f)

        val tier = currentTier()
        val darkMode = !pal.isSoftFluid || pal.isDark
        ensureShaders(width, height, tier, darkMode)

        // 1. Soft Fluid Top-Down Colored Tint Wash
        p.style = Paint.Style.FILL
        val rgb = tier.accent and 0x00FFFFFF
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.86f,
            intArrayOf(rgb or (0xF0 shl 24), rgb or (0x80 shl 24), rgb), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)

        // Top-right soft luminous corner bloom
        glowMatrix.reset()
        glowMatrix.setScale(w * 0.45f, h * 0.40f)
        glowMatrix.postTranslate(w * 0.88f, h * 0.08f)
        unitGlow.setLocalMatrix(glowMatrix)
        p.shader = unitGlow
        p.colorFilter = cachedCornerFilter
        p.alpha = if (darkMode) 82 else 115
        c.drawRect(0f, 0f, w, h * 0.65f, p)
        p.shader = null; p.colorFilter = null; p.alpha = 255

        // 2. Drifting Luminous Background Particles
        particles.stepAndDraw(c, w, h, dt, elapsedSec, density, state.charging, tier.accent, p)

        // 3. Top Header Row
        val headerTitle = when {
            state.charging && state.level >= 100 -> "Fully Charged"
            state.charging -> "Charging"
            state.level <= 20 -> "Low Battery"
            else -> "My Energy"
        }
        titleP.textSize = dp(14.5f)
        titleP.color = Color.WHITE
        titleP.setShadowLayer(dp(4f), 0f, dp(1f), 0x4D000000)
        c.drawText(headerTitle, dp(16f), dp(26f), titleP)
        titleP.clearShadowLayer()

        val cSize = dp(26f)
        closeRect.set(w - dp(14f) - cSize, dp(11f), w - dp(14f), dp(11f) + cSize)
        p.style = Paint.Style.FILL; p.color = 0x38FFFFFF
        c.drawOval(closeRect, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = 0x55FFFFFF
        c.drawOval(closeRect, p)
        val xHalf = dp(4.2f)
        p.strokeWidth = dp(1.75f); p.strokeCap = Paint.Cap.ROUND; p.color = Color.WHITE
        c.drawLine(closeRect.centerX() - xHalf, closeRect.centerY() - xHalf, closeRect.centerX() + xHalf, closeRect.centerY() + xHalf, p)
        c.drawLine(closeRect.centerX() + xHalf, closeRect.centerY() - xHalf, closeRect.centerX() - xHalf, closeRect.centerY() + xHalf, p)

        // 4. Center Hero: 3D Frosted Glass Horizontal Battery Capsule
        val batW = min(w * 0.54f, dp(170f))
        val batH = min(h * 0.37f, dp(76f))
        val nubW = dp(9f); val nubGap = dp(3f)
        val batL = (w - (batW + nubGap + nubW)) * 0.5f
        val batT = dp(40f); val batR = dp(19f)
        batRect.set(batL, batT, batL + batW, batT + batH)

        // 4a. Soft halo around the capsule
        val fillFrac = (animLevel / 100f).coerceIn(0.05f, 1f)
        glowMatrix.reset()
        glowMatrix.setScale(batW * 0.78f, batH * 1.05f)
        glowMatrix.postTranslate(batRect.centerX(), batRect.centerY())
        unitGlow.setLocalMatrix(glowMatrix)
        p.style = Paint.Style.FILL; p.shader = unitGlow; p.alpha = 90
        c.drawOval(batL - dp(26f), batT - dp(22f), batRect.right + dp(26f), batRect.bottom + dp(22f), p)
        p.shader = null; p.alpha = 255

        // 4b. Thick frosted shell
        p.color = if (darkMode) 0x40FFFFFF else 0x99FFFFFF.toInt()
        c.drawRoundRect(batRect, batR, batR, p)

        // 4c. Fill: one rounded shape, highlights clipped to it so no square edge can show
        val inset = dp(7f)
        innerBatRect.set(batRect.left + inset, batRect.top + inset, batRect.right - inset, batRect.bottom - inset)
        val innerR = max(dp(8f), batR - inset)
        val fillRight = innerBatRect.left + max(innerR * 2f, innerBatRect.width() * fillFrac)
        clipPath.reset()
        clipPath.addRoundRect(innerBatRect.left, innerBatRect.top, fillRight, innerBatRect.bottom, innerR, innerR, Path.Direction.CW)
        c.save(); c.clipPath(clipPath)
        p.color = tier.fillStart
        c.drawRect(innerBatRect.left, innerBatRect.top, fillRight, innerBatRect.bottom, p)
        p.shader = cachedFillSpecShader
        c.drawRect(innerBatRect.left, innerBatRect.top, fillRight, innerBatRect.centerY(), p)
        if (state.charging) {
            val wx = innerBatRect.left + (((elapsedSec * 0.85f) % 1.45f) - 0.22f) * (fillRight - innerBatRect.left)
            shimmerMatrix.reset(); shimmerMatrix.setScale(dp(34f), 1f); shimmerMatrix.postTranslate(wx, 0f)
            unitShimmer.setLocalMatrix(shimmerMatrix)
            p.shader = unitShimmer
            c.drawRect(innerBatRect.left, innerBatRect.top, fillRight, innerBatRect.bottom, p)
        }
        p.shader = null
        c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.6f); p.color = 0x66FFFFFF
        c.drawPath(clipPath, p)
        p.color = if (darkMode) 0x80FFFFFF.toInt() else 0xE6FFFFFF.toInt()
        c.drawRoundRect(batRect, batR, batR, p)

        // 4e. Right rounded battery terminal nub
        val nubH = batH * 0.40f
        nubRect.set(batRect.right + nubGap, batRect.centerY() - nubH * 0.5f, batRect.right + nubGap + nubW, batRect.centerY() + nubH * 0.5f)
        p.style = Paint.Style.FILL
        p.color = if (animLevel >= 98f) tier.accent else (if (darkMode) 0x42FFFFFF else 0xADFFFFFF.toInt())
        c.drawRoundRect(nubRect, dp(4.5f), dp(4.5f), p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.1f)
        p.color = if (darkMode) 0x70FFFFFF else 0xD0FFFFFF.toInt()
        c.drawRoundRect(nubRect, dp(4.5f), dp(4.5f), p)

        // 4f. Dual-clip bold percentage centered inside battery
        val pctStr = "${animLevel.roundToInt()}%"
        pctP.textSize = dp(24.5f)
        val pctY = batRect.centerY() - (pctP.ascent() + pctP.descent()) * 0.5f
        val pctCx = batRect.centerX() - if (state.charging) dp(6f) else 0f

        c.save()
        c.clipRect(fillRight, batRect.top, batRect.right, batRect.bottom)
        pctP.color = if (darkMode) Color.WHITE else tier.textOnEmptyLight
        c.drawText(pctStr, pctCx, pctY, pctP)
        c.restore()

        c.save()
        c.clipRect(batRect.left, batRect.top, fillRight, batRect.bottom)
        pctP.color = Color.WHITE
        pctP.setShadowLayer(dp(4f), 0f, dp(1f), 0x38000000)
        c.drawText(pctStr, pctCx, pctY, pctP)
        pctP.clearShadowLayer()
        c.restore()

        if (state.charging) {
            val txtW = pctP.measureText(pctStr)
            val bx = pctCx + txtW * 0.5f + dp(9f)
            val by = batRect.centerY()
            val pulse = 1f + 0.08f * sin((elapsedSec * 4.2f).toDouble()).toFloat()
            val boltCol = if (bx <= fillRight || darkMode) Color.WHITE else tier.accent
            c.save()
            c.translate(bx, by)
            c.scale(pulse, pulse)
            drawBolt(c, boltPath, 0f, 0f, dp(16f), boltCol, p)
            c.restore()
        }

        // 5. Status Info Row
        val infoY = batRect.bottom + dp(24f)
        drawBolt(c, boltPath, dp(20f), infoY - dp(3.5f), dp(12.5f), tier.accent, p)

        infoP.textSize = dp(11.8f)
        infoP.textAlign = Paint.Align.LEFT
        val leftText = when {
                state.charging -> "Charging · ${state.plugType}"
                state.level <= 20 -> "Low battery · Plug in"
                else -> "${animLevel.roundToInt()} / 100 left"
        }
        infoP.color = pal.fgSecondary
        c.drawText(leftText, dp(28f), infoY, infoP)

        val rightText = "${(100 - animLevel.roundToInt()).coerceIn(0, 100)}% used"
        infoP.textAlign = Paint.Align.RIGHT
        infoP.color = pal.fgMuted
        c.drawText(rightText, w - dp(16f), infoY, infoP)

        // 6. Two action pills: Battery Saver and Charge Limit
        val barH = dp(36f)
        val barT = h - dp(12f) - barH
        tabBarRect.set(dp(14f), barT, w - dp(14f), barT + barH)
        val saver = saverOn()
        val limit = S.int("chg_limit", 0)
        val half = (tabBarRect.width() - dp(8f)) / 2f
        tabP.textSize = dp(12f)
        for (i in 0..1) {
            val l = tabBarRect.left + i * (half + dp(8f))
            tabPillRect.set(l, barT, l + half, barT + barH)
            val on = if (i == 0) saver else limit > 0
            p.style = Paint.Style.FILL
            p.color = if (on) tier.accent else if (darkMode) 0x2EFFFFFF else 0xCCFFFFFF.toInt()
            c.drawRoundRect(tabPillRect, dp(14f), dp(14f), p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = 0x55FFFFFF
            c.drawRoundRect(tabPillRect, dp(14f), dp(14f), p)
            tabP.color = if (on) Color.WHITE else pal.fgPrimary
            val label = if (i == 0) (if (saver) "Saver · On" else "Battery Saver")
                else (if (limit > 0) "Limit · $limit%" else "Charge Limit")
            c.drawText(label, tabPillRect.centerX(), tabPillRect.centerY() - (tabP.ascent() + tabP.descent()) * 0.5f, tabP)
        }

        if (animRunning && isAttachedToWindow && visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }

    private fun saverOn() = ctx.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode

    /** Direct switch needs the adb-granted WRITE_SECURE_SETTINGS; otherwise open the system page. */
    private fun toggleSaver() {
        val done = runCatching {
            android.provider.Settings.Global.putInt(ctx.contentResolver, "low_power", if (saverOn()) 0 else 1)
        }.getOrDefault(false)
        if (done) postDelayed({ invalidate() }, 300)
        else {
            runCatching {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            onClose?.invoke()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val x = e.x; val y = e.y
            if (x >= closeRect.left - dp(10f) && x <= closeRect.right + dp(10f) &&
                y >= closeRect.top - dp(10f) && y <= closeRect.bottom + dp(10f)
            ) {
                onClose?.invoke()
                return true
            }
            if (y >= tabBarRect.top - dp(6f) && y <= tabBarRect.bottom + dp(6f) &&
                x >= tabBarRect.left && x <= tabBarRect.right
            ) {
                if (x >= tabBarRect.centerX()) {
                    val next = when (S.int("chg_limit", 0)) { 0 -> 80; 80 -> 85; 85 -> 90; 90 -> 100; else -> 0 }
                    S.put("chg_limit", next)
                } else toggleSaver()
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                invalidate()
                return true
            }
            if (state.isDemo && batRect.contains(x, y)) {
                onToggleDemoTier?.invoke()
                return true
            }
        }
        return true
    }
}
