package com.apex.island

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * Zero-Lag Soft Fluid theme tokens ported from Mochi Chat (V48 Soft Fluid).
 *
 * Visual fidelity (Soft Fluid):
 * - Low-alpha obsidian / pearl-frost body when hardware blur is active so colorful wallpaper
 *   and icons underneath bloom vividly right through the translucent island.
 * - Crisp 1.2dp directional Top & Bottom white light rim.
 * - Tight ~4.2dp soft feathered Left & Right side light rim (NO hard side wire, NO dark side shadow).
 *
 * Zero-Lag Mobile Engineering:
 * - Zero MaskFilter.blur / BlurMaskFilter anywhere (side feather is a cached horizontal LinearGradient).
 * - Single-pass SurfaceFlinger hardware blur (Android 12+) with throttled IPC updates.
 * - Zero per-frame Paint/Shader allocations in onDraw/dispatchDraw.
 */
object GlassTheme {
    const val CLASSIC = 0
    const val SOFT_DARK = 1
    const val SOFT_LIGHT = 2
    const val SOFT_AUTO = 3

    data class Palette(
        val modeId: Int,
        val isSoftFluid: Boolean,
        val isDark: Boolean,
        val hasBlur: Boolean,
        // Pill surface gradients
        val pillTopColor: Int,
        val pillBottomColor: Int,
        val sheenTopAlpha: Float,
        val topRimAlpha: Float,
        val bottomRimAlpha: Float,
        val sideFeatherAlpha: Float,
        val shimmerAlpha: Float,
        // Content typography
        val fgPrimary: Int,
        val fgSecondary: Int,
        val fgMuted: Int,
        val textShadowColor: Int,
        // Inner controls (chips, buttons, cards)
        val chipBg: Int,
        val chipStroke: Int,
        val chipText: Int,
        val cardBg: Int,
        val cardStroke: Int,
        val cardSelectedStroke: Int,
        val dividerColor: Int,
        val badgeBorder: Int,
        val ghostBg: Int,
        // Volume / Flashlight / Music progress track
        val volTrackBg: Int,
        val volFillBg: Int,
        val volIconOnFill: Int,
        val volIconOnTrack: Int,
        // Extra cards (reply / download / music)
        val replyInputBg: Int,
        val replyHint: Int,
        val musicScrim: Int,
        val ringTrack: Int
    )

    fun isSystemDark(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun resolve(ctx: Context, blurAvailable: Boolean): Palette {
        val id = S.theme
        val activeBlur = blurAvailable && S.glassBlurDp > 0
        if (id == CLASSIC) return classicPalette(blurAvailable)
        val dark = when (id) {
            SOFT_DARK -> true
            SOFT_LIGHT -> false
            else -> isSystemDark(ctx)
        }
        return if (dark) softFluidDark(id, activeBlur) else softFluidLight(id, activeBlur)
    }

    private fun classicPalette(blurAvailable: Boolean) = Palette(
        modeId = CLASSIC,
        isSoftFluid = false,
        isDark = true,
        hasBlur = blurAvailable,
        pillTopColor = 0xFF000000.toInt(),
        pillBottomColor = 0xFF000000.toInt(),
        sheenTopAlpha = 0f,
        topRimAlpha = 0f,
        bottomRimAlpha = 0f,
        sideFeatherAlpha = 0f,
        shimmerAlpha = 0f,
        fgPrimary = Color.WHITE,
        fgSecondary = 0xFFD4D4D8.toInt(),
        fgMuted = 0xFF8E8E93.toInt(),
        textShadowColor = 0,
        chipBg = 0xFF1C1C1E.toInt(),
        chipStroke = 0,
        chipText = 0xFFD4D4D8.toInt(),
        cardBg = 0xFF151517.toInt(),
        cardStroke = 0xFF2A2A2C.toInt(),
        cardSelectedStroke = 0xFF60A5FA.toInt(),
        dividerColor = 0xFF232326.toInt(),
        badgeBorder = Color.BLACK,
        ghostBg = 0x99F4F8FF.toInt(),
        volTrackBg = 0xFF2C2C2C.toInt(),
        volFillBg = 0xFFF5F5F5.toInt(),
        volIconOnFill = 0xFF555555.toInt(),
        volIconOnTrack = 0xFFE4E4E7.toInt(),
        replyInputBg = 0x18000000,
        replyHint = 0xFF77777F.toInt(),
        musicScrim = 0x8C101418.toInt(),
        ringTrack = 0xFF2A2C30.toInt()
    )

    private fun softFluidDark(id: Int, hasBlur: Boolean) = Palette(
        modeId = id,
        isSoftFluid = true,
        isDark = true,
        hasBlur = hasBlur,
        // True Soft Fluid Dark translucency: ~47% obsidian crystal when hardware blur is active
        // so colorful icons/wallpaper underneath bloom warmly right through the glass!
        pillTopColor = if (hasBlur) 0x7A0E0A1E.toInt() else 0xDC100B22.toInt(),
        pillBottomColor = if (hasBlur) 0x6E0A0718.toInt() else 0xE60B081A.toInt(),
        sheenTopAlpha = 0.09f,
        topRimAlpha = 0.50f,
        bottomRimAlpha = 0.38f,
        sideFeatherAlpha = 0.26f,
        shimmerAlpha = 0.34f,
        fgPrimary = Color.WHITE,
        fgSecondary = 0xE8EFEAFF.toInt(),
        fgMuted = 0xB8CCC6E2.toInt(),
        textShadowColor = 0x78060312.toInt(),
        chipBg = 0x26FFFFFF,
        chipStroke = 0x3DFFFFFF,
        chipText = 0xF5F4F2FF.toInt(),
        cardBg = 0x20FFFFFF,
        cardStroke = 0x38FFFFFF,
        cardSelectedStroke = 0xFF7CB8FF.toInt(),
        dividerColor = 0x2AFFFFFF,
        badgeBorder = 0xFF140F26.toInt(),
        ghostBg = if (hasBlur) 0x600E0A1E.toInt() else 0xAD120D26.toInt(),
        volTrackBg = 0x2EFFFFFF,
        volFillBg = 0xF0FFFFFF.toInt(),
        volIconOnFill = 0xFF241A3E.toInt(),
        volIconOnTrack = 0xF5FFFFFF.toInt(),
        replyInputBg = 0x26FFFFFF,
        replyHint = 0xA8E2DCFA.toInt(),
        musicScrim = 0x280A0718,
        ringTrack = 0x38FFFFFF
    )

    private fun softFluidLight(id: Int, hasBlur: Boolean) = Palette(
        modeId = id,
        isSoftFluid = true,
        isDark = false,
        hasBlur = hasBlur,
        // True Soft Fluid Light translucency: luminous crystal frost
        pillTopColor = if (hasBlur) 0x8AFFFFFF.toInt() else 0xECFAF8FF.toInt(),
        pillBottomColor = if (hasBlur) 0x78F2EEFF.toInt() else 0xF2EFEAFF.toInt(),
        sheenTopAlpha = 0.26f,
        topRimAlpha = 0.78f,
        bottomRimAlpha = 0.58f,
        sideFeatherAlpha = 0.42f,
        shimmerAlpha = 0.46f,
        fgPrimary = 0xFF140D28.toInt(),
        fgSecondary = 0xD0342456.toInt(),
        fgMuted = 0xA8544478.toInt(),
        textShadowColor = 0,
        chipBg = 0x6EFFFFFF,
        chipStroke = 0xA8FFFFFF.toInt(),
        chipText = 0xFF221448.toInt(),
        cardBg = 0x78FFFFFF,
        cardStroke = 0xADFFFFFF.toInt(),
        cardSelectedStroke = 0xFF6D4CFF.toInt(),
        dividerColor = 0x24341C68,
        badgeBorder = 0xFFF4F1FF.toInt(),
        ghostBg = if (hasBlur) 0x6EF6F3FF.toInt() else 0xC4F4F0FF.toInt(),
        volTrackBg = 0x2426184C,
        volFillBg = 0xEB1C1238.toInt(),
        volIconOnFill = Color.WHITE,
        volIconOnTrack = 0xFF261848.toInt(),
        replyInputBg = 0x72FFFFFF,
        replyHint = 0x9E4B3874.toInt(),
        musicScrim = 0x18FFFFFF,
        ringTrack = 0x28281850
    )
}
