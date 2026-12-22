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
    private var batInit = false
    private var lastBatCharging = false
    private var lastBatLevel = -1
    private var lastLowAlertLevel = 100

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
        ContextCompat.registerReceiver(this, btR, IntentFilter(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED), ContextCompat.RECEIVER_EXPORTED)
        cm = getSystemService(ClipboardManager::class.java).also { it.addPrimaryClipChangedListener(clipL) }
        ContextCompat.registerReceiver(this, volR, IntentFilter(VOLUME_ACTION), ContextCompat.RECEIVER_EXPORTED)
        for (s in streams) lastVol[s] = am.getStreamVolume(s)
        contentResolver.registerContentObserver(android.provider.Settings.System.CONTENT_URI, true, volObserver)
        val batFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, batR, batFilter, ContextCompat.RECEIVER_EXPORTED)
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

    private val btR = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            @Suppress("DEPRECATION")
            val dev = i.getParcelableExtra<android.bluetooth.BluetoothDevice>(android.bluetooth.BluetoothDevice.EXTRA_DEVICE) ?: return
            // battery is usually reported a moment after the link comes up
            android.os.Handler(mainLooper).postDelayed({
                val major = runCatching { dev.bluetoothClass?.deviceClass ?: 0 }.getOrDefault(0)
                val kind = when {
                    major == 0x0414 || major == 0x0420 -> 2
                    major and 0x1F00 == 0x0400 -> 1
                    major and 0x1F00 == 0x0700 -> 3
                    else -> 0
                }
                val level = runCatching { dev.javaClass.getMethod("getBatteryLevel").invoke(dev) as Int }.getOrDefault(-1)
                island?.cards?.bluetooth(kind, level)
            }, 1500)
        }
    }

    private val batR = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val act = i.action ?: return
            val src = if (act == Intent.ACTION_BATTERY_CHANGED) i
            else registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return

            val rawLevel = src.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val rawScale = src.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (rawLevel < 0) return
            val pct = (rawLevel * 100 / rawScale).coerceIn(0, 100)
            val status = src.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            val plugged = src.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)
            val charging = plugged != 0 ||
                status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                status == android.os.BatteryManager.BATTERY_STATUS_FULL
            val plugLabel = when (plugged) {
                android.os.BatteryManager.BATTERY_PLUGGED_AC -> "Fast"
                android.os.BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                else -> if (charging) "Charging" else "Battery"
            }
            val tempC = src.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 340) / 10f
            val voltV = src.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 4000) / 1000f
            val health = when (src.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, 2)) {
                android.os.BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                android.os.BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Warm"
                android.os.BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                else -> "Normal"
            }

            if (!batInit) {
                batInit = true
                lastBatCharging = charging
                lastBatLevel = pct
                lastLowAlertLevel = if (pct <= 20) pct else 100
                island?.cards?.onBatteryChanged(pct, charging, plugLabel, tempC, voltV, health, false, false, false)
                return
            }

            val justPlugged = (act == Intent.ACTION_POWER_CONNECTED) || (!lastBatCharging && charging)
            val justUnplugged = (act == Intent.ACTION_POWER_DISCONNECTED) || (lastBatCharging && !charging)
            if (charging || pct > 22) lastLowAlertLevel = 100

            val thresholds = intArrayOf(20, 15, 10, 5)
            var lowAlert = false
            if (!charging && pct != lastBatLevel) {
                for (th in thresholds) {
                    if (pct <= th && lastLowAlertLevel > th) {
                        lowAlert = true
                        lastLowAlertLevel = th
                        break
                    }
                }
            }

            if (!justPlugged && !justUnplugged && !lowAlert && pct == lastBatLevel && charging == lastBatCharging) return
            lastBatCharging = charging
            lastBatLevel = pct
            island?.cards?.onBatteryChanged(pct, charging, plugLabel, tempC, voltV, health, justPlugged, justUnplugged, lowAlert)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(btR) }
        if (receiverOn) runCatching { unregisterReceiver(batR) }
        cm?.removePrimaryClipChangedListener(clipL)
        if (receiverOn) runCatching { unregisterReceiver(volR) }
        runCatching { contentResolver.unregisterContentObserver(volObserver) }
        volHandler.removeCallbacksAndMessages(null)
        island?.detach(); island = null
        if (inst === this) inst = null
        super.onDestroy()
    }

    private val volHandler = Handler(Looper.getMainLooper())
    private val streams = intArrayOf(0, 2, 3, 4, 5)
    private val lastVol = HashMap<Int, Int>()

    private fun pushVolume(type: Int) {
        if (!S.bool("vol") || SystemClock.uptimeMillis() < ignoreVolUntil) return
        volStream = type
        val v = am.getStreamVolume(type)
        lastVol[type] = v
        island?.showVolume(v * 100 / am.getStreamMaxVolume(type).coerceAtLeast(1))
    }

    /** Fires as soon as the volume is written, usually ahead of the broadcast. */
    private val volObserver = object : android.database.ContentObserver(volHandler) {
        override fun onChange(selfChange: Boolean) {
            for (s in streams) {
                val v = am.getStreamVolume(s)
                val old = lastVol.put(s, v)
                if (old != null && old != v) pushVolume(s)
            }
        }
    }

    /** Hardware key seen by the accessibility service: read the new level right after the system applies it. */
    fun onVolumeKey() {
        val read = Runnable {
            val stream = if (am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_IN_CALL) 0 else 3
            pushVolume(stream)
        }
        volHandler.postDelayed(read, 16)
        volHandler.postDelayed(read, 90)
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
