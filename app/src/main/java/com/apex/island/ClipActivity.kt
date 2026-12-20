package com.apex.island

import android.app.Activity
import android.content.ClipboardManager
import android.os.Bundle

/** Transparent activity: gains focus so Android 10+ lets us read the clipboard, then closes. */
class ClipActivity : Activity() {
    private var done = false

    override fun onCreate(b: Bundle?) { super.onCreate(b); overridePendingTransition(0, 0) }

    override fun onWindowFocusChanged(f: Boolean) {
        super.onWindowFocusChanged(f)
        if (!f || done) return
        done = true
        S.init(this); ClipStore.load(this)
        val cd = runCatching { getSystemService(ClipboardManager::class.java).primaryClip }.getOrNull()
        if (cd != null && cd.itemCount > 0) IslandService.inst?.addFromClipData(cd)
        finish(); overridePendingTransition(0, 0)
    }
}
