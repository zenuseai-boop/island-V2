package com.apex.island

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Settings + permissions + Soft Fluid theme + test buttons. */
class MainActivity : Activity() {
    private lateinit var col: LinearLayout
    private var sampleCounter = 0

    private fun px(v: Number) = dpi(v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        S.init(this); ClipStore.load(this)
        val need = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 31) need.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        need.removeAll { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(28), px(16), px(40)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFFF4F2EF.toInt()); addView(col) })
    }

    override fun onResume() { super.onResume(); build() }

    // ---------------------------------------------------------------- helpers
    private fun card(title: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(Color.WHITE, dpf(20))
            setPadding(px(16), px(14), px(16), px(14))
        }
        c.addView(TextView(this).apply {
            text = title.uppercase(); textSize = 11.5f; setTextColor(0xFF767676.toInt()); letterSpacing = 0.05f
            typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, px(8))
        })
        col.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(14) })
        return c
    }

    private fun group(parent: LinearLayout, t: String) = parent.addView(TextView(this).apply {
        text = t.uppercase(); textSize = 12f; setTextColor(0xFF767676.toInt()); typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.05f; setPadding(0, px(18), 0, px(2))
    })

    private fun hint(parent: LinearLayout, t: String) = parent.addView(TextView(this).apply {
        text = t; textSize = 12f; setTextColor(0xFF767676.toInt()); setPadding(0, px(8), 0, 0)
    })

    private fun pillBtn(text: String, bg: Int = 0xFF111111.toInt(), fg: Int = Color.WHITE, onClick: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 13f; setTextColor(fg); typeface = Typeface.DEFAULT_BOLD
        background = roundBg(bg, dpf(999)); stateListAnimator = null
        minHeight = 0; minimumHeight = 0; setPadding(px(14), px(9), px(14), px(9))
        setOnClickListener { onClick() }
    }

    private fun btnRow(parent: LinearLayout, vararg btns: View) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btns.forEachIndexed { i, v -> r.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = px(8) }) }
        parent.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
    }

    private fun permRow(parent: LinearLayout, label: String, granted: Boolean, note: String? = null, onClick: () -> Unit) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(5), 0, px(5)) }
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(TextView(this).apply { text = label; textSize = 14f; setTextColor(0xFF111111.toInt()) })
        if (note != null) t.addView(TextView(this).apply { text = note; textSize = 11.5f; setTextColor(0xFF767676.toInt()) })
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(pillBtn(if (granted) "Granted ✓" else "Grant", if (granted) 0xFFECEAE5.toInt() else 0xFF111111.toInt(),
            if (granted) 0xFF555555.toInt() else Color.WHITE, onClick))
        parent.addView(r)
    }

    private fun sw(parent: LinearLayout, t: String, k: String, d: Boolean = true, onChange: ((Boolean) -> Unit)? = null) {
        parent.addView(Switch(this).apply {
            text = t; textSize = 14f; isChecked = S.bool(k, d); setPadding(0, px(8), 0, px(8))
            setOnCheckedChangeListener { _, v -> S.put(k, v); onChange?.invoke(v) }
        })
    }

    private fun slider(parent: LinearLayout, label: String, key: String, min: Int, max: Int, step: Int, def: Int,
                       names: List<String>? = null, unit: String = "dp", onChanged: ((Int) -> Unit)? = null) {
        parent.addView(StepSlider(this, label, min, max, step, def, S.int(key, def).coerceIn(min, max), names, unit) { x ->
            S.put(key, x)
            if (onChanged != null) onChanged(x)
            else IslandService.inst?.island?.previewSetting(key, Samples.notifs()[0])
        })
    }

    private fun overlayOk() = Settings.canDrawOverlays(this)
    private fun listenerOk() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true
    private fun a11yOk() = PasteService.inst != null ||
        Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(ComponentName(this, PasteService::class.java).flattenToString()) == true

    // ---------------------------------------------------------------- screen
    private fun build() {
        col.removeAllViews()
        col.addView(TextView(this).apply { text = "AndroidIsland"; textSize = 28f; setTextColor(0xFF111111.toInt()); typeface = Typeface.DEFAULT_BOLD })
        col.addView(TextView(this).apply {
            text = "Dynamic-Island overlay with Zero-Lag Soft Fluid design, quick reply, sleek music player, flashlight slider & compact downloads."
            textSize = 13.5f; setTextColor(0xFF767676.toInt()); setPadding(0, px(4), 0, px(18))
        })

        val overlay = overlayOk()
        val perms = card("Permissions")
        permRow(perms, "Display over other apps", overlay, "Required to draw the island") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permRow(perms, "Notification access", listenerOk(), "Telegram, Viber, TikTok, Music & Downloads") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        if (Build.VERSION.SDK_INT >= 33) {
            val ok = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            permRow(perms, "Post notifications", ok, "For the \"Island is running\" notice") {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
        permRow(perms, "Accessibility (recommended)", a11yOk(), "Island draws above the status bar icons + Tap to Paste") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // ---- Theme & Zero-Lag Soft Fluid ----
        val themeCard = card("Theme · Zero-Lag Soft Fluid")
        val themeBtns = ArrayList<Button>()
        val themes = listOf(
            GlassTheme.CLASSIC to "Classic",
            GlassTheme.SOFT_DARK to "Soft Fluid Dark",
            GlassTheme.SOFT_LIGHT to "Soft Fluid Light",
            GlassTheme.SOFT_AUTO to "Soft Fluid Auto"
        )
        fun refreshThemeButtons() {
            val active = S.theme
            themeBtns.forEachIndexed { idx, btn ->
                val id = themes[idx].first
                val on = id == active
                val activeBg = if (id == GlassTheme.CLASSIC) 0xFF111111.toInt() else 0xFF6D4CFF.toInt()
                btn.background = roundBg(if (on) activeBg else 0xFFECEAE5.toInt(), dpf(999))
                btn.setTextColor(if (on) Color.WHITE else 0xFF222222.toInt())
            }
        }
        themes.forEach { (id, label) ->
            themeBtns.add(pillBtn(label) {
                S.put("theme", id)
                refreshThemeButtons()
                IslandService.inst?.island?.applyTheme(preview = true)
            })
        }
        refreshThemeButtons()
        btnRow(themeCard, themeBtns[0], themeBtns[1])
        btnRow(themeCard, themeBtns[2], themeBtns[3])

        slider(
            themeCard, "Soft Fluid blur", "glass_blur", 0, 3, 1, 2,
            listOf("Off (Fastest)", "Low", "Balanced", "Rich"), ""
        ) {
            IslandService.inst?.island?.applyTheme(preview = true)
        }
        sw(themeCard, "Touch rim shimmer (zero-blur edge light)", "touch_shimmer", true) {
            IslandService.inst?.island?.applyTheme(preview = false)
        }
        hint(
            themeCard,
            "Mochi Chat Soft Fluid optical glass: crisp top/bottom light rims + tight zero-blur feathered side rims + single-pass Android 12+ hardware blur for 120fps no-lag performance."
        )

        val isl = card("Island")
        isl.addView(Switch(this).apply {
            text = "Island on"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; isChecked = S.bool("enabled", false) && overlay
            setPadding(0, px(6), 0, px(10))
            setOnCheckedChangeListener { b, v ->
                if (v && !overlayOk()) {
                    Toast.makeText(this@MainActivity, "Allow \"Display over other apps\" first", Toast.LENGTH_SHORT).show()
                    b.isChecked = false; return@setOnCheckedChangeListener
                }
                S.put("enabled", v)
                if (v) IslandService.start(this@MainActivity) else IslandService.stop(this@MainActivity)
            }
        })
        group(isl, "Show island for")
        sw(isl, "Notifications", "notif")
        sw(isl, "Telegram", "tg"); sw(isl, "Viber", "vb"); sw(isl, "TikTok", "tt")
        sw(isl, "Other apps", "other", false)
        sw(isl, "Clipboard copies", "clip")
        sw(isl, "Volume changes", "vol")
        sw(isl, "Battery & charging", "bat", true)
        sw(isl, "Keep mini island while charging", "bat_keep", true)
        group(isl, "System notification")
        sw(isl, "Hide Android's own banner (keeps replyable chats active until replied)", "hidesys")
        slider(isl, "Landscape notifications", "land", 0, 2, 1, 1, listOf("Hidden", "Important only", "All"), "")
        slider(isl, "Landscape position, left / right", "lx", -300, 300, 2, 0)
        slider(isl, "Landscape position, from top", "ly", 0, 80, 1, 4)
        group(isl, "Clipboard drawer")
        sw(isl, "Auto-paste when Accessibility is on", "autopaste")

        val how = card("How to use")
        hint(how, "• Tap the punch-hole: show the latest notification.\n" +
            "• Hold the punch-hole: recent notifications as a stack + clipboard bubble.\n" +
            "• Swipe down on the punch-hole or tap Quick Settings tile \"Clipboard\": open clipboard.\n" +
            "• Tap \"↩ Reply\" on an expanded notification to reply inline without leaving your app.\n" +
            "• Turn on Flashlight: slide to adjust brightness (or slide left / tap ⏻ to turn off). Shrinks to a mini Flash pill while on.\n" +
            "• Compact Download pill: tap to expand, long-press to dismiss.")

        val phys = card("Island physics & geometry")
        phys.addView(android.widget.Button(this).apply {
            text = "Customize each island"
            setOnClickListener { startActivity(android.content.Intent(this@MainActivity, CustomizeActivity::class.java)) }
        })
        group(phys, "Position")
        slider(phys, "Horizontal", "x", -80, 80, 1, 0)
        slider(phys, "Top distance", "y", 0, 36, 1, 8)
        group(phys, "Shape")
        slider(phys, "Compact width", "cw", 100, 220, 2, 156)
        slider(phys, "Compact height", "ch", 24, 52, 1, 34)
        slider(phys, "Island corner radius", "cr", 4, 38, 1, 24)
        slider(phys, "Big card corner radius", "cr_card", 4, 60, 1, 24)
        slider(phys, "Notification width", "ew", 220, 340, 2, 298)
        slider(phys, "Clipboard width", "kw", 260, 340, 2, 300)
        group(phys, "Animation")
        slider(phys, "Speed", "speed", 0, 4, 1, 2, listOf("Calm", "Soft", "Normal", "Snappy", "Quick"))
        slider(phys, "Bounce", "bounce", 0, 4, 1, 2, listOf("None", "Low", "Medium", "High", "Max"))
        slider(phys, "Display time", "secs", 2, 8, 1, 4, unit = "s")
        hint(phys, "Turn \"Island on\" to preview changes live on your punch-hole.")

        val test = card("Test")
        val n = Samples.notifs()
        btnRow(
            test,
            pillBtn("Zayar Lin · Reply", 0xFF2563EB.toInt()) {
                val item = n[0].copy(
                    time = System.currentTimeMillis(),
                    onDemoReply = { txt -> Toast.makeText(this, "Replied to Zayar Lin: $txt", Toast.LENGTH_SHORT).show() }
                )
                withIsland { it.notify(item, expand = true) }
            },
            pillBtn("Aye Aye · Viber", 0xFF7360F2.toInt()) {
                val item = n[1].copy(
                    time = System.currentTimeMillis(),
                    onDemoReply = { txt -> Toast.makeText(this, "Replied to Aye Aye: $txt", Toast.LENGTH_SHORT).show() }
                )
                withIsland { it.notify(item, expand = true) }
            }
        )
        btnRow(
            test,
            pillBtn("Music Card", 0xFF181822.toInt()) { withIsland { it.cards.showDemoMusic() } },
            pillBtn("Flashlight", 0xFFD97706.toInt()) { withIsland { it.cards.toggleRealTorch() } }
        )
        btnRow(
            test,
            pillBtn("Charging Anim", 0xFF16A34A.toInt()) { withIsland { it.cards.showDemoCharging() } },
            pillBtn("Low Battery (18%)", 0xFFE11D48.toInt()) { withIsland { it.cards.showDemoLowBattery() } }
        )
        btnRow(
            test,
            pillBtn("Battery Card", 0xFFF59E0B.toInt()) { withIsland { it.cards.showDemoBatteryCard() } },
            pillBtn("Download", 0xFF0D9488.toInt()) { withIsland { it.cards.showDemoDownload() } }
        )
        btnRow(
            test,
            pillBtn("Open Clipboard", 0xFF111111.toInt()) { withIsland { it.openClipboard() } },
            pillBtn("Bluetooth", 0xFF3B82F6.toInt()) { withIsland { it.cards.bluetooth(1, 84) } }
        )
        btnRow(
            test,
            pillBtn("Vol −", 0xFFECEAE5.toInt(), 0xFF111111.toInt()) { IslandService.inst?.stepVolume(false) ?: needIsland() },
            pillBtn("Vol +", 0xFFECEAE5.toInt(), 0xFF111111.toInt()) { IslandService.inst?.stepVolume(true) ?: needIsland() }
        )
        btnRow(
            test,
            pillBtn("+ Add sample clip", 0xFFECEAE5.toInt(), 0xFF111111.toInt()) { addSampleClip() },
            pillBtn("Clear clips", 0xFFECEAE5.toInt(), 0xFF111111.toInt()) { ClipStore.clear(this); withIsland { it.openClipboard() } }
        )

        col.addView(TextView(this).apply {
            text = "AndroidIsland 2.4.0 · Soft Fluid Energy"; textSize = 11.5f; setTextColor(0xFF9A9A9A.toInt()); gravity = Gravity.CENTER
            setPadding(0, px(6), 0, 0)
        })

        if (S.bool("enabled", false) && IslandService.inst == null && overlay) IslandService.start(this)
    }

    private fun needIsland() { Toast.makeText(this, "Turn Island on first", Toast.LENGTH_SHORT).show() }
    private fun withIsland(f: (Island) -> Unit) { IslandService.inst?.island?.let(f) ?: needIsland() }

    private fun addSampleClip() {
        val i = sampleCounter++ % 3
        val clip = if (i == 2) ClipStore.addBitmap(this, Samples.sunset(), "Sunset_Valley.jpg") else ClipStore.addText(this, Samples.texts[i])
        if (clip != null) withIsland { it.onClipAdded(clip) }
    }
}
