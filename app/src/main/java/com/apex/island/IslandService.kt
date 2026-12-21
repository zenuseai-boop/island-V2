package com.apex.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

class IslandService : Service() {

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        island?.onConfigChanged()
    }

    var island: Island? = null
    private var cm: ClipboardManager? = null
    private lateinit var am: AudioManager
    private var volStream = AudioManager.STREAM_MUSIC
    private var ignoreVolUntil = 0L
    private var receiverOn = false

    private val clipL = ClipboardManager.OnPrimaryClipChangedListener { onClipboardChanged() }

    private val volR = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!S.bool("vol") || i.action != VOLUME_ACTION) return
            val type = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
            // voice call, ring, music, alarm, notification
            if (type != 0 && type != 2 && type != 3 && type != 4 && type != 5) return
            volStream = type
            if (SystemClock.uptimeMillis() < ignoreVolUntil) return
            val max = am.getStreamMaxVolume(type).coerceAtLeast(1)
            island?.showVolume(am.getStreamVolume(type) * 100 / max)
        }
    }

    override fun onCreate() {
        super.onCreate()
        S.init(this); ClipStore.load(this); inst = this
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("island", "Island", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "island")
            .setSmallIcon(R.drawable.ic_island_small).setContentTitle("Island is running")
            .setContentIntent(open).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)

        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }

        am = getSystemService(AudioManager::class.java)
        rebuildIsland()
        cm = getSystemService(ClipboardManager::class.java).also { it.addPrimaryClipChangedListener(clipL) }
        ContextCompat.registerReceiver(this, volR, IntentFilter(VOLUME_ACTION), ContextCompat.RECEIVER_EXPORTED)
        receiverOn = true
        pending.toList().also { pending.clear() }.forEach { island?.notify(it) }
    }

    /** (Re)create the island. With the accessibility service on, its window type sits above the status bar. */
    fun rebuildIsland() {
        if (!Settings.canDrawOverlays(this)) return
        if (!::am.isInitialized) am = getSystemService(AudioManager::class.java)
        island?.detach()
        island = Island(this, PasteService.inst).also {
            it.attach()
            it.onVolumeScrub = { pct -> scrubVolume(pct) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onBind(i: Intent?): IBinder? = null

    override fun onDestroy() {
        cm?.removePrimaryClipChangedListener(clipL)
        if (receiverOn) runCatching { unregisterReceiver(volR) }
        island?.detach(); island = null
        if (inst === this) inst = null
        super.onDestroy()
    }

    private fun scrubVolume(pct: Int) {
        val max = am.getStreamMaxVolume(volStream)
        ignoreVolUntil = SystemClock.uptimeMillis() + 400
        runCatching { am.setStreamVolume(volStream, (pct / 100f * max).roundToInt(), 0) }
    }

    /** Test helper: nudge the real volume so the pill reacts exactly like a hardware key press. */
    fun stepVolume(up: Boolean) {
        runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) }
        if (!S.bool("vol")) {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            island?.showVolume(am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max)
        }
    }

    private fun onClipboardChanged() {
        if (!S.bool("clip") || SystemClock.uptimeMillis() < ignoreClipUntil) return
        val cd = runCatching { cm?.primaryClip }.getOrNull()
        if (cd == null || cd.itemCount == 0) {
            runCatching { startActivity(Intent(this, ClipActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else addFromClipData(cd)
    }

    fun addFromClipData(cd: ClipData) {
        val c = try { ClipStore.importClip(this, cd) } catch (_: Exception) { null } ?: return
        Handler(Looper.getMainLooper()).post { island?.onClipAdded(c) }
    }

    companion object {
        private const val VOLUME_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        @Volatile var inst: IslandService? = null
        @Volatile var ignoreClipUntil = 0L
        val pending = mutableListOf<Item>()

        fun post(c: Context, item: Item) {
            val s = inst
            if (s != null) Handler(Looper.getMainLooper()).post { s.island?.notify(item) }
            else { pending.add(item); runCatching { c.startForegroundService(Intent(c, IslandService::class.java)) } }
        }

        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, IslandService::class.java)) } }
        fun stop(c: Context) { c.stopService(Intent(c, IslandService::class.java)) }
    }
}
