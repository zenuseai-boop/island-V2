package com.apex.island

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The island surface container.
 *
 * Supports both Classic solid mode and Zero-Lag Soft Fluid mode (ported from Mochi Chat V48 Soft Fluid):
 * - Body: single-pass cached vertical obsidian/pearl crystal gradient + subtle top lens sheen.
 * - Left & Right edges: sleek ~4.2dp soft feathered side light rim using a pure horizontal LinearGradient
 *   (ZERO BlurMaskFilter / MaskFilter.blur -> eliminates mobile frame drops!).
 * - Top & Bottom edges: exact crisp 1.2dp directional Liquid Glass light rim.
 * - Optional Touch Rim Shimmer: two pre-allocated RadialGradients moved via Matrix (zero GC, zero rebuild).
 */
class Pill(ctx: Context) : FrameLayout(ctx) {
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private var radius = 0f
    private var solidBgColor = Color.BLACK
    private var softFluid = false
    private var palette: GlassTheme.Palette = GlassTheme.resolve(ctx, false)
    private var customTintColor = 0
    private var isGhost = false

    // Pre-allocated paints & rects (ZERO allocations in onDraw / dispatchDraw)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sideFeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tbRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
    }
    private val shimmerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
    }
    private val shimmerSidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tbMatrix = Matrix()
    private val sideMatrix = Matrix()
    private val tbRadial = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xFFFFFFFF.toInt(), 0x4DFFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    private val sideRadial = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xFFFFFFFF.toInt(), 0x4DFFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )

    private val rect = RectF()
    private val strokeRect = RectF()
    private val sideRect = RectF()

    // Shader cache keys (rebuilt only when dimensions/theme actually change)
    private var cacheW = -1
    private var cacheH = -1
    private var cacheR = -1f
    private var cacheKey = 0

    // Touch reactive rim shimmer state
    private var touchActive = false
    private var touchX = 0f
    private var touchY = 0f
    private var lastInvalidatedX = -999f
    private var lastInvalidatedY = -999f

    var touchCb: ((MotionEvent) -> Unit)? = null

    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.TRANSPARENT)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                val r = radius.coerceIn(0f, min(v.width, v.height) / 2f)
                o.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
    }

    fun setSolidColor(color: Int) {
        if (softFluid || solidBgColor != color) {
            softFluid = false
            solidBgColor = color
            bodyPaint.shader = null
            bodyPaint.color = color
            invalidate()
        }
    }

    fun setSoftFluid(p: GlassTheme.Palette, tintOverride: Int = 0, ghost: Boolean = false) {
        palette = p
        softFluid = p.isSoftFluid
        customTintColor = tintOverride
        isGhost = ghost
        if (!softFluid) {
            solidBgColor = if (tintOverride != 0) tintOverride else p.pillTopColor
            bodyPaint.shader = null
            bodyPaint.color = solidBgColor
        } else {
            cacheKey = 0
        }
        invalidate()
    }

    fun setRadiusPx(r: Float) {
        if (abs(r - radius) >= 0.35f) {
            radius = r
            invalidateOutline()
            if (softFluid) invalidate()
        }
    }

    private fun styleKey(): Int {
        var k = if (palette.isDark) 1 else 2
        k = k * 31 + if (palette.hasBlur) 1 else 0
        k = k * 31 + customTintColor
        k = k * 31 + if (isGhost) 1 else 0
        return k
    }

    private fun ensureShaders(w: Int, h: Int) {
        val r = radius.coerceIn(0f, min(w, h) / 2f)
        val sk = styleKey()
        if (abs(w - cacheW) < 2 && abs(h - cacheH) < 2 && abs(r - cacheR) < 1.5f && sk == cacheKey) return
        cacheW = w; cacheH = h; cacheR = r; cacheKey = sk

        val wf = w.toFloat().coerceAtLeast(1f)
        val hf = h.toFloat().coerceAtLeast(1f)

        // 1. Body translucent Soft Fluid fill gradient
        val topC = when {
            isGhost -> palette.ghostBg
            customTintColor != 0 -> customTintColor
            else -> palette.pillTopColor
        }
        val botC = when {
            isGhost -> palette.ghostBg
            customTintColor != 0 -> customTintColor
            else -> palette.pillBottomColor
        }
        bodyPaint.shader = LinearGradient(0f, 0f, 0f, hf, topC, botC, Shader.TileMode.CLAMP)

        // 2. Subtle top optical lens sheen (zero blur, pure gradient)
        val sheenH = min(dp(16f), hf * 0.34f).coerceAtLeast(1f)
        val sheenA = (255 * palette.sheenTopAlpha * if (isGhost) 0.5f else 1f).toInt().coerceIn(0, 255)
        sheenPaint.shader = LinearGradient(
            0f, 0f, 0f, sheenH,
            Color.argb(sheenA, 255, 255, 255),
            0x00FFFFFF,
            Shader.TileMode.CLAMP
        )

        // 3. Left & Right ONLY: Tight ~4.2dp soft feathered side light rim (ZERO BlurMaskFilter!)
        val edgeFrac = (dp(4.2f) / wf).coerceIn(0.014f, 0.15f)
        val sideA = (255 * palette.sideFeatherAlpha * if (isGhost) 0.65f else 1f).toInt().coerceIn(0, 255)
        val sideMidA = (sideA * 0.34f).toInt()
        sideFeatherPaint.shader = LinearGradient(
            0f, 0f, wf, 0f,
            intArrayOf(
                Color.argb(sideA, 255, 255, 255),
                Color.argb(sideMidA, 255, 255, 255),
                0x00FFFFFF,
                0x00FFFFFF,
                Color.argb(sideMidA, 255, 255, 255),
                Color.argb(sideA, 255, 255, 255)
            ),
            floatArrayOf(0f, edgeFrac * 0.42f, edgeFrac, 1f - edgeFrac, 1f - edgeFrac * 0.42f, 1f),
            Shader.TileMode.CLAMP
        )

        // 4. Top & Bottom ONLY: Exact crisp 1.2dp Liquid Glass directional light rim
        val vFade = ((r * 0.72f) / hf).coerceIn(0.14f, 0.38f)
        val topA = (255 * palette.topRimAlpha * if (isGhost) 0.7f else 1f).toInt().coerceIn(0, 255)
        val botA = (255 * palette.bottomRimAlpha * if (isGhost) 0.6f else 1f).toInt().coerceIn(0, 255)
        tbRimPaint.shader = LinearGradient(
            0f, 0f, 0f, hf,
            intArrayOf(
                Color.argb(topA, 255, 255, 255),
                0x00FFFFFF,
                0x00FFFFFF,
                Color.argb(botA, 255, 255, 255)
            ),
            floatArrayOf(0f, vFade, 1f - vFade, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val r = radius.coerceIn(0f, min(w, h) / 2f)
        rect.set(0f, 0f, w.toFloat(), h.toFloat())

        if (!softFluid) {
            bodyPaint.shader = null
            bodyPaint.color = solidBgColor
            canvas.drawRoundRect(rect, r, r, bodyPaint)
            return
        }

        ensureShaders(w, h)
        canvas.drawRoundRect(rect, r, r, bodyPaint)
        canvas.drawRoundRect(rect, r, r, sheenPaint)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!softFluid) return
        val w = width
        val h = height
        if (w <= 2 || h <= 2) return
        ensureShaders(w, h)

        val wf = w.toFloat()
        val hf = h.toFloat()
        val r = radius.coerceIn(0f, min(wf, hf) / 2f)

        // Foreground Layer 1: Zero-blur soft feathered Left & Right side light rim
        rect.set(0f, 0f, wf, hf)
        canvas.drawRoundRect(rect, r, r, sideFeatherPaint)

        // Foreground Layer 2: Crisp 1.2dp Top & Bottom Liquid Glass directional light rim
        val inset = dp(0.6f)
        strokeRect.set(inset, inset, wf - inset, hf - inset)
        val sr = max(0f, r - inset)
        canvas.drawRoundRect(strokeRect, sr, sr, tbRimPaint)

        // Foreground Layer 3: Lightweight zero-alloc reactive touch rim light (only while touching)
        if (touchActive && !isGhost && S.touchShimmer) {
            drawTouchShimmer(canvas, wf, hf, sr)
        }
    }

    private fun drawTouchShimmer(canvas: Canvas, wf: Float, hf: Float, sr: Float) {
        val px = touchX.coerceIn(0f, wf)
        val py = touchY.coerceIn(0f, hf)

        val dTop = py
        val dBot = hf - py
        val tbReach = min(dp(84f), max(dp(40f), hf * 0.70f))
        val tbG = (1f - min(dTop, dBot) / tbReach).coerceIn(0f, 1f)
        if (tbG > 0.04f) {
            val edgeY = if (dTop <= dBot) 0f else hf
            val glowR = max(dp(48f), min(dp(116f), wf * 0.42f))
            tbMatrix.reset()
            tbMatrix.setScale(glowR, glowR)
            tbMatrix.postTranslate(px, edgeY)
            tbRadial.setLocalMatrix(tbMatrix)
            shimmerRimPaint.shader = tbRadial
            shimmerRimPaint.alpha = (255 * 0.70f * tbG * tbG).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(strokeRect, sr, sr, shimmerRimPaint)
        }

        val sideReach = min(dp(80f), max(dp(40f), wf * 0.40f))
        val leftG = (1f - px / sideReach).coerceIn(0f, 1f)
        val rightG = (1f - (wf - px) / sideReach).coerceIn(0f, 1f)
        if (leftG > 0.04f || rightG > 0.04f) {
            val isLeft = leftG >= rightG
            val g = if (isLeft) leftG else rightG
            val rx = dp(13f)
            val ry = max(dp(24f), hf * 0.42f)
            val cx = if (isLeft) 0f else wf
            sideMatrix.reset()
            sideMatrix.setScale(rx, ry)
            sideMatrix.postTranslate(cx, py)
            sideRadial.setLocalMatrix(sideMatrix)
            shimmerSidePaint.shader = sideRadial
            shimmerSidePaint.alpha = (255 * palette.shimmerAlpha * g * g).toInt().coerceIn(0, 255)
            sideRect.set(cx - rx, py - ry, cx + rx, py + ry)
            canvas.drawOval(sideRect, shimmerSidePaint)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        touchCb?.invoke(ev)
        if (softFluid && !isGhost && S.touchShimmer) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchActive = true
                    touchX = ev.x; touchY = ev.y
                    lastInvalidatedX = ev.x; lastInvalidatedY = ev.y
                    postInvalidateOnAnimation()
                }
                MotionEvent.ACTION_MOVE -> {
                    touchX = ev.x; touchY = ev.y
                    if (abs(touchX - lastInvalidatedX) >= 4f || abs(touchY - lastInvalidatedY) >= 4f) {
                        lastInvalidatedX = touchX; lastInvalidatedY = touchY
                        postInvalidateOnAnimation()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (touchActive) {
                        touchActive = false
                        postInvalidateOnAnimation()
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}
