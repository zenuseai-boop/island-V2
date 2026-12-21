package com.apex.island

import android.app.Notification
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifListener : NotificationListenerService() {
    /** key -> signature of the last message we already showed (apps re-post old chats when a new one arrives) */
    private val shown = HashMap<String, String>()

    private var player: android.media.session.MediaController? = null
    private val playerCb = object : android.media.session.MediaController.Callback() {
        override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) = push()
        override fun onMetadataChanged(metadata: android.media.MediaMetadata?) = push()
    }
    private fun push() { IslandService.inst?.island?.cards?.media(player) }
    private fun pick(list: List<android.media.session.MediaController>?) {
        player?.unregisterCallback(playerCb)
        player = list?.firstOrNull()
        player?.registerCallback(playerCb, android.os.Handler(mainLooper))
        push()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        android.os.Handler(mainLooper).post { IslandService.inst?.island?.cards?.downloadGone(sbn.key) }
    }

    override fun onListenerConnected() {
        inst = this
        runCatching {
            val m = getSystemService(android.media.session.MediaSessionManager::class.java)
            val me = android.content.ComponentName(this, NotifListener::class.java)
            m.addOnActiveSessionsChangedListener({ pick(it) }, me)
            pick(m.getActiveSessions(me))
        }
    }

    override fun onListenerDisconnected() {
        if (inst === this) inst = null
        super.onListenerDisconnected()
    }

    private fun findReplyAction(n: Notification): Notification.Action? {
        n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }?.let { return it }
        // Many chat apps (Telegram, WhatsApp, Viber) also attach RemoteInput actions via WearableExtender
        return runCatching {
            Notification.WearableExtender(n).actions
                .firstOrNull { !it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        S.init(this)
        if (!S.bool("enabled", false) || !S.bool("notif")) return
        val n = sbn.notification
        val x = n.extras
        if (x.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        val max = x.getInt(Notification.EXTRA_PROGRESS_MAX)
        if (max > 0 || x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)) {
            val pct = if (max > 0) (x.getInt(Notification.EXTRA_PROGRESS) * 100L / max).toInt() else -1
            android.os.Handler(mainLooper).post {
                IslandService.inst?.island?.cards?.download(
                    sbn.key,
                    x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    x.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(),
                    x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    pct,
                    runCatching { packageManager.getApplicationIcon(sbn.packageName) }.getOrNull(),
                    n.actions?.firstOrNull()?.actionIntent
                )
            }
            return
        }
        android.os.Handler(mainLooper).post { IslandService.inst?.island?.cards?.downloadGone(sbn.key) }
        if ((n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT)) != 0) return

        val brand = Brands.byPkg[sbn.packageName]
        if (brand != null) {
            if (!S.bool(brand.pref)) return
        } else if (!S.bool("other", false) || sbn.packageName == packageName) return

        val e = n.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()

        // Chat apps use MessagingStyle: newest message + the sender's own photo live in there.
        var avatar: Drawable? = null
        var stamp = n.`when`
        var sender = title
        runCatching {
            val arr = e.getParcelableArray(Notification.EXTRA_MESSAGES)
            val last = if (arr != null) Notification.MessagingStyle.Message.getMessagesFromBundleArray(arr).lastOrNull() else null
            if (last != null) {
                last.text?.toString()?.takeIf { it.isNotBlank() }?.let { text = it }
                stamp = last.timestamp
                val person = last.senderPerson
                avatar = person?.icon?.loadDrawable(this)
                val pn = person?.name?.toString()
                if (!pn.isNullOrBlank() && pn != title) text = "$pn: $text"
            }
        }
        if (title.isBlank() && text.isBlank()) return

        // Show each message only once, newest first (re-posts of older chats are ignored)
        val sig = "$stamp|$text"
        if (shown[sbn.key] == sig) return
        shown[sbn.key] = sig
        if (shown.size > 200) shown.clear()

        if (avatar == null) avatar = runCatching { n.getLargeIcon()?.loadDrawable(this) }.getOrNull()
        if (avatar == null) avatar = runCatching {
            when (val li = e.get(Notification.EXTRA_LARGE_ICON)) {
                is android.graphics.Bitmap -> android.graphics.drawable.BitmapDrawable(resources, li)
                is android.graphics.drawable.Icon -> li.loadDrawable(this)
                else -> null
            }
        }.getOrNull()

        val pm = packageManager
        val appName = brand?.key ?: runCatching { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString() }
            .getOrDefault(sbn.packageName)
        val badge = if (brand == null) runCatching { pm.getApplicationIcon(sbn.packageName) }.getOrNull() else null
        val replyAction = findReplyAction(n)

        val item = Item(
            app = appName,
            sender = sender,
            msg = text,
            avatar = avatar,
            brand = brand,
            badge = badge,
            time = if (stamp > 0) stamp else sbn.postTime,
            open = n.contentIntent,
            reply = replyAction,
            sbnKey = sbn.key,
            important = n.category in listOf(Notification.CATEGORY_CALL, Notification.CATEGORY_MESSAGE, Notification.CATEGORY_ALARM)
        )
        IslandService.post(this, item)

        // IMPORTANT: Do NOT cancel replyable notifications immediately — cancelling invalidates RemoteInput PendingIntents
        // on Telegram/Viber/WhatsApp/Messenger! Replyable ones are cancelled cleanly right after reply or swipe-dismiss.
        if (S.bool("hidesys", true) && IslandService.inst != null && replyAction == null) {
            runCatching { cancelNotification(sbn.key) }
        }
    }

    companion object {
        @Volatile var inst: NotifListener? = null
        fun cancelKey(key: String?) {
            if (key.isNullOrEmpty()) return
            runCatching { inst?.cancelNotification(key) }
        }
    }
}
