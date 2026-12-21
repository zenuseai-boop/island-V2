package com.apex.island

import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.LruCache
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Notification-style island content. */
data class Item(
    val app: String,
    val sender: String,
    val msg: String,
    val avatar: Drawable? = null,
    val brand: Brands.Brand? = null,
    val badge: Drawable? = null,          // app icon for apps without a brand glyph
    val time: Long = System.currentTimeMillis(),
    val open: PendingIntent? = null,
    val onTap: (() -> Unit)? = null,
    val reply: android.app.Notification.Action? = null,
    val sbnKey: String? = null,           // kept alive until replied / dismissed so RemoteInput stays valid
    val onDemoReply: ((String) -> Unit)? = null,
    val important: Boolean = false
) {
    val dot: Int get() = brand?.dot ?: 0xFF9CA3AF.toInt()
    val canReply: Boolean get() = reply != null || onDemoReply != null
}

/** One clipboard-drawer entry. type = "text" | "link" | "photo". Photos live in filesDir/clips/<id>.jpg */
data class Clip(val id: String, val type: String, val content: String, val label: String?, val time: Long)

object ClipStore {
    private const val MAX = 30
    private val list = ArrayList<Clip>()
    private var loaded = false
    private val thumbs = LruCache<String, Bitmap>(16)

    private fun dir(ctx: Context) = File(ctx.filesDir, "clips").apply { mkdirs() }
    fun file(ctx: Context, c: Clip) = File(dir(ctx), c.id + ".jpg")
    fun uri(ctx: Context, c: Clip): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".clips", file(ctx, c))

    @Synchronized fun all(): List<Clip> = list.toList()

    @Synchronized fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(ctx.filesDir, "clips.json")
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(Clip(o.getString("id"), o.getString("type"), o.getString("content"),
                    if (o.has("label")) o.getString("label") else null, o.optLong("time")))
            }
        } catch (_: Exception) { /* corrupt file: start empty */ }
    }

    private fun save(ctx: Context) {
        try {
            val arr = JSONArray()
            list.forEach {
                arr.put(JSONObject().put("id", it.id).put("type", it.type).put("content", it.content)
                    .put("time", it.time).apply { if (it.label != null) put("label", it.label) })
            }
            File(ctx.filesDir, "clips.json").writeText(arr.toString())
        } catch (_: Exception) { }
    }

    private fun insert(ctx: Context, c: Clip) {
        list.add(0, c)
        while (list.size > MAX) { val old = list.removeAt(list.size - 1); file(ctx, old).delete(); thumbs.remove(old.id) }
        save(ctx)
    }

    @Synchronized fun addText(ctx: Context, text: String): Clip? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val type = if (Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(t)) "link" else "text"
        list.firstOrNull { it.type == type && it.content == text }?.let { list.remove(it) }
        val c = Clip(UUID.randomUUID().toString(), type, text, null, System.currentTimeMillis())
        insert(ctx, c)
        return c
    }

    @Synchronized fun addBitmap(ctx: Context, bmp: Bitmap, name: String = "Photo"): Clip? {
        val c0 = Clip(UUID.randomUUID().toString(), "photo", name, null, System.currentTimeMillis())
        val f = file(ctx, c0)
        return try {
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val kb = f.length() / 1024.0
            val label = if (kb >= 1024) String.format(Locale.US, "Photo · %.1f MB", kb / 1024.0) else String.format(Locale.US, "Photo · %d KB", kb.toInt())
            val c = c0.copy(label = label)
            insert(ctx, c)
            c
        } catch (_: Exception) { f.delete(); null }
    }

    /** Decode an image from a content:// URI (downscaled to max 1600px). May throw SecurityException. */
    fun addImage(ctx: Context, uri: Uri): Clip? {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Photo"
        return addBitmap(ctx, bmp, name)
    }

    /** Import the first item of a ClipData (text, link or image). Returns the saved clip. */
    fun importClip(ctx: Context, cd: ClipData): Clip? {
        if (cd.itemCount == 0) return null
        val item = cd.getItemAt(0)
        val uri = item.uri
        val isImage = (0 until cd.description.mimeTypeCount).any { cd.description.getMimeType(it).startsWith("image/") } ||
            (uri != null && ctx.contentResolver.getType(uri)?.startsWith("image/") == true)
        if (uri != null && isImage) return addImage(ctx, uri)
        return addText(ctx, item.coerceToText(ctx)?.toString().orEmpty())
    }

    @Synchronized fun clear(ctx: Context) {
        list.forEach { file(ctx, it).delete() }
        list.clear(); thumbs.evictAll(); save(ctx)
    }

    fun thumb(ctx: Context, c: Clip): Bitmap? {
        thumbs.get(c.id)?.let { return it }
        val f = file(ctx, c)
        if (!f.exists()) return null
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, b)
        var s = 1
        while (maxOf(b.outWidth, b.outHeight) / s > 480) s *= 2
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        thumbs.put(c.id, bmp)
        return bmp
    }
}
