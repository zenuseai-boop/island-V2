package com.apex.island

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Optional. Its overlay window type sits above the status bar (hides the signal / battery icons behind the island), and it lets "Tap to Paste" paste straight into the text field you are typing in.
 * It only ever performs ACTION_PASTE on the focused input; it does not read or store screen content.
 */
class PasteService : AccessibilityService() {
    override fun onServiceConnected() { inst = this; IslandService.inst?.rebuildIsland() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        val island = IslandService.inst?.island ?: return
        // The system volume panel is also a full-screen SystemUI window; don't hide the island for it.
        if (android.os.SystemClock.uptimeMillis() - island.volumeAt < 2500) return
        island.shade(pkg.contains("systemui") && e.isFullScreen)
    }
    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        val k = event.keyCode
        if (event.action == android.view.KeyEvent.ACTION_DOWN &&
            (k == android.view.KeyEvent.KEYCODE_VOLUME_UP || k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)
        ) IslandService.inst?.onVolumeKey()
        return false // never consume: the system still changes the volume
    }
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { if (inst === this) inst = null; IslandService.inst?.rebuildIsland(); return super.onUnbind(intent) }

    fun paste(): Boolean {
        val root = rootInActiveWindow ?: return false
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return f.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    companion object { @Volatile var inst: PasteService? = null }
}
