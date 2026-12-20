package com.apex.island

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast

/** "Share → Mochi Island" and the text-selection menu entry: works from every app, no drag & drop needed. */
class ShareActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        S.init(this); ClipStore.load(this)
        var clip: Clip? = null
        try {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                    clip = if (uri != null && intent.type?.startsWith("image/") == true) ClipStore.addImage(this, uri)
                    else if (!text.isNullOrBlank()) ClipStore.addText(this, text) else null
                }
                Intent.ACTION_PROCESS_TEXT ->
                    clip = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { ClipStore.addText(this, it) }
            }
        } catch (_: Exception) { }
        val isl = IslandService.inst?.island
        when {
            clip == null -> Toast.makeText(this, "Couldn't save that item", Toast.LENGTH_SHORT).show()
            isl != null -> isl.onClipAdded(clip, "Saved to Clipboard Island")
            else -> Toast.makeText(this, "Saved. Turn Island on to see the clipboard", Toast.LENGTH_SHORT).show()
        }
        finish(); overridePendingTransition(0, 0)
    }
}
