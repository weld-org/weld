/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import org.kde.kdeconnect_tp.R
import java.io.File
import java.util.concurrent.Executors

/**
 * Weld: the app's history - every message it showed (snackbars), and what happened meanwhile
 * (connections, pairing, clipboard shared), so a message missed or gone too soon can be read
 * again. Newest first; kept on disk, at most [MAX_ENTRIES], and as long as Settings say ([keepMinutes]).
 *
 * A clipboard event also keeps what was shared ([Entry.detail]: the text; [Entry.media]: a small
 * picture of an image), unless [isContentKept] is off or the copy was marked sensitive, so it can
 * be read (and copied) again from the history. Pictures live in [MEDIA_DIR], gone with their entry.
 */
object WeldMessageLog {
    enum class Kind { MESSAGE, EVENT }

    /** What an event is about, for its icon. Messages have [Topic.NONE]. */
    enum class Topic { NONE, CONNECTED, DISCONNECTED, PAIRING, PAIRED, UNPAIRED, CLIPBOARD_SENT, CLIPBOARD_RECEIVED }

    /** [detail]: the text that was shared, if kept; [media]: the name of its picture in [MEDIA_DIR]. */
    data class Entry(
        val time: Long,
        val kind: Kind,
        val topic: Topic,
        val text: String,
        val detail: String? = null,
        val media: String? = null,
        /** A copy marked sensitive (a password), kept because [isSensitiveKept] was on. */
        val sensitive: Boolean = false,
    )

    private const val FILE = "weld_message_log.json"
    private const val KEY_EMPTY_CLEANED = "weld_history_empty_received_cleaned"
    private const val MAX_ENTRIES = 1000
    private const val MINUTE_MS = 60L * 1000
    /** Before: 1, 7 or 30 (days); read once into [KEY_KEEP_MINUTES] for who had changed it. */
    private const val KEY_KEEP_DAYS = "weld_history_days"
    const val KEY_KEEP_MINUTES = "weld_history_keep_minutes"
    const val DEFAULT_KEEP_MINUTES = 7 * 24 * 60
    const val MAX_KEEP_MINUTES = 30 * 24 * 60

    /** How long entries are kept, in minutes (Settings: 5 minutes to a month; a week unless set). */
    fun keepMinutes(context: Context): Int {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        if (prefs.contains(KEY_KEEP_MINUTES)) return prefs.getInt(KEY_KEEP_MINUTES, DEFAULT_KEEP_MINUTES).coerceIn(1, MAX_KEEP_MINUTES)
        return prefs.getString(KEY_KEEP_DAYS, null)?.toIntOrNull()?.let { it * 24 * 60 }?.coerceIn(1, MAX_KEEP_MINUTES) ?: DEFAULT_KEEP_MINUTES
    }

    /** Keeps the history [minutes] from now on: what's older goes at once. */
    fun setKeepMinutes(context: Context, minutes: Int) {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(KEY_KEEP_MINUTES, minutes.coerceIn(1, MAX_KEEP_MINUTES)).remove(KEY_KEEP_DAYS).apply()
        prune(context)
    }

    private fun maxAgeMs(context: Context): Long = keepMinutes(context) * MINUTE_MS

    /** What the history takes on the phone, in bytes: its list, the pictures kept, the one
     * copied again from it. Reads the disk: not on the main thread for a large history. */
    fun sizeBytes(context: Context): Long {
        val app = context.applicationContext
        fun File.size(): Long = if (isDirectory) listFiles()?.sumOf { it.size() } ?: 0 else length()
        return File(app.filesDir, FILE).size() + File(app.filesDir, MEDIA_DIR).size() + copiedDir(app).size()
    }

    /** [bytes] as a size to read ("3.2 MB"). */
    fun sizeText(context: Context, bytes: Long): String = android.text.format.Formatter.formatShortFileSize(context, bytes)

    const val KEY_KEEP_SENSITIVE = "weld_history_keep_sensitive"

    /** Whether copies marked sensitive (passwords) keep what was shared too. Off unless chosen. */
    fun isSensitiveKept(context: Context): Boolean =
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_KEEP_SENSITIVE, false)
    private const val MEDIA_DIR = "weld_history_media"
    private const val MAX_DETAIL_CHARS = 20_000
    /** The small picture's longest side: what the list (and a pop-up, while opening) shows. */
    private const val MEDIA_MAX_PX = 256
    /** The whole picture's longest side at most - the image's own size, unless huge: opened or
     * zoomed into, its text must read as in the original. */
    private const val FULL_MAX_PX = 4096
    private const val FULL_SUFFIX = "-full.webp"
    const val KEY_KEEP_CONTENT = "weld_history_keep_content"

    /** Whether clipboard events keep what was shared (the text, a picture of an image). */
    fun isContentKept(context: Context): Boolean =
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_KEEP_CONTENT, true)

    /** The small picture of [entry]'s image, if it has one. */
    fun mediaFile(context: Context, entry: Entry): File? =
        entry.media?.let { File(File(context.applicationContext.filesDir, MEDIA_DIR), it) }

    /** The whole picture of [entry]'s image: kept next to the small one (older entries have none). */
    fun fullMediaFile(context: Context, entry: Entry): File? =
        mediaFile(context, entry)?.let { File(it.parentFile, fullName(it.name)) }?.takeIf { it.exists() }

    private fun fullName(media: String) = media.substringBeforeLast('.') + FULL_SUFFIX

    /** Clipboard events from one device closer together than this are one entry, its count
     * going up ("3 times") - a burst of copies isn't a page of identical lines. */
    private const val MERGE_WINDOW_MS = 60_000L

    /** How long a deleted entry's pictures stay, for Undo (offered for a few seconds). */
    private const val UNDO_GRACE_MS = 60_000L

    // Made on first use: the history is optional; nothing it does may stop what it records
    // (eg. pairing) from happening - nor where there's no main thread at all (unit tests).
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Runs [block], logging rather than passing on anything it throws (logging included: in
     * unit tests even [Log] may be missing). For the code that records into the history, so a
     * failure there never stops what it records from happening. */
    inline fun safely(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            try {
                Log.w("KdeClipBridge", "History: couldn't record $what", t)
            } catch (_: Throwable) {
            }
        }
    }
    private val io = Executors.newSingleThreadExecutor()

    /** Newest first. Read on the main thread (Compose); changed only there. */
    val entries = mutableStateListOf<Entry>()
    private var loaded = false

    /** Loads the history once (on the main thread). */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val file = File(context.applicationContext.filesDir, FILE)
        val read = try {
            if (!file.exists()) emptyList() else {
                val array = JSONArray(file.readText())
                (0 until array.length()).mapNotNull { i ->
                    val o = array.getJSONObject(i)
                    runCatching {
                        Entry(
                            o.getLong("t"), Kind.valueOf(o.getString("k")), Topic.valueOf(o.optString("p", "NONE")), o.getString("x"),
                            o.optString("d").ifEmpty { null }, o.optString("m").ifEmpty { null }, o.optBoolean("s", false),
                        )
                    }.getOrNull()
                }
            }
        } catch (e: Exception) {
            Log.w("KdeClipBridge", "Message history unreadable, starting afresh", e)
            emptyList()
        }
        val cutoff = System.currentTimeMillis() - maxAgeMs(context)
        entries.addAll(0, withoutEmptyReceived(context, read).filter { it.time >= cutoff }.take(MAX_ENTRIES))
        // Pictures whose entries are gone (aged out while the app wasn't running, or a crash
        // between the two) go too.
        val kept = entries.mapNotNull { it.media }.flatMap { listOf(it, fullName(it)) }.toSet()
        val dir = File(context.applicationContext.filesDir, MEDIA_DIR)
        io.execute { dir.listFiles()?.filter { it.name !in kept }?.forEach { it.delete() } }
    }

    /**
     * Once: out with the entries recorded for the empty text a PC sends when copying a picture
     * (no longer recorded) - received text with nothing kept, while content is kept (a PC's text
     * is never marked sensitive, so that's the only way one has none). The rest stay as they are.
     */
    private fun withoutEmptyReceived(context: Context, read: List<Entry>): List<Entry> {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        if (prefs.getBoolean(KEY_EMPTY_CLEANED, false)) return read
        prefs.edit().putBoolean(KEY_EMPTY_CLEANED, true).apply()
        if (!isContentKept(context)) return read
        val template = context.getString(R.string.weld_log_clipboard_received)
        val form = Regex(Regex.escape(template).replace("%s", "\\E.+\\Q").let { "^$it( \\(\\d+×\\))?$" })
        val empty = read.filter { it.topic == Topic.CLIPBOARD_RECEIVED && it.detail == null && it.media == null && form.matches(it.text) }
        if (empty.isEmpty()) return read
        Log.d("KdeClipBridge", "History: ${empty.size} empty received entries taken out")
        val kept = read - empty.toSet()
        // Written back as it now is.
        val app = context.applicationContext
        main.post { save(app) }
        return kept
    }

    fun message(context: Context, text: String) = safely("a message") { add(context, Kind.MESSAGE, Topic.NONE, text) }

    fun event(context: Context, topic: Topic, text: String) = safely("an event") { add(context, Kind.EVENT, topic, text) }

    /**
     * Clipboard shared with [device], [sent] or received: [file] the name of a file shared, or
     * [content] the text; [image] opens the file when it may be an image, for its picture. Text
     * shared again within a minute, the same, is one entry counting up rather than a new one.
     */
    fun clipboard(
        context: Context,
        device: Device,
        sent: Boolean,
        file: String? = null,
        content: String? = null,
        image: (() -> java.io.InputStream?)? = null,
        // Marked sensitive (a password): what it was is kept only if Settings say so.
        sensitive: Boolean = false,
    ) = safely("a clipboard event") {
        val app = context.applicationContext
        val topic = if (sent) Topic.CLIPBOARD_SENT else Topic.CLIPBOARD_RECEIVED
        val text = when {
            file != null && sent -> app.getString(R.string.weld_log_file_sent, file, device.name)
            file != null -> app.getString(R.string.weld_log_file_received, file, device.name)
            sent -> app.getString(R.string.weld_log_clipboard_sent, device.name)
            else -> app.getString(R.string.weld_log_clipboard_received, device.name)
        }
        val keep = isContentKept(app) && (!sensitive || isSensitiveKept(app))
        val image = image?.takeIf { !sensitive || keep }
        val detail = content?.takeIf { keep && it.isNotEmpty() }?.let {
            if (it.length > MAX_DETAIL_CHARS) it.take(MAX_DETAIL_CHARS) + "…" else it
        }
        if (file != null) {
            if (image == null) { event(app, topic, text); return@safely }
            io.execute {
                // An image is said to be one, by name only when it has a name of its own: the
                // desktop app names an image it copies after the moment (eg. 1797277735783.PNG).
                val media = picture(app, image, store = keep)
                val said = if (media != null && isMadeUpName(file)) {
                    app.getString(if (sent) R.string.weld_log_image_sent else R.string.weld_log_image_received, device.name)
                } else text
                main.post { insert(app, Entry(System.currentTimeMillis(), Kind.EVENT, topic, said, media = media?.takeIf { keep }, sensitive = sensitive && media != null && keep)) }
            }
            return@safely
        }
        main.post {
            ensureLoaded(app)
            val now = System.currentTimeMillis()
            val last = entries.firstOrNull()
            if (last != null && last.topic == topic && now - last.time < MERGE_WINDOW_MS && last.detail == detail &&
                (last.text == text || last.text.startsWith("$text ("))
            ) {
                val count = Regex("""\((\d+)×\)$""").find(last.text)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                entries[0] = last.copy(time = now, text = "$text (${count + 1}×)")
                save(app)
            } else {
                insert(app, Entry(now, Kind.EVENT, topic, text, detail, sensitive = sensitive && detail != null))
            }
        }
    }

    /** A file name made of the moment it was made, not a name of its own: the desktop app's
     * (1797277735783.PNG), and those given here instead (image-20261214-204855.png,
     * clipboard-1797277735783.png). */
    fun isMadeUpName(name: String) =
        Regex("""((clipboard-)?\d{10,}|image-\d{8}-\d{6})\.[A-Za-z0-9]+""").matches(name)

    /** A small picture of the image [open] reads, saved in [MEDIA_DIR]: its name, or null when
     * it isn't an image. Without [store], only whether it is one ("" when it is). Off the main thread. */
    /** The whole picture, as WebP (much smaller than PNG for screenshots, their text still
     * sharp), into [out]: at the image's own size, only huge ones read at a fraction of it. */
    private fun full(open: () -> java.io.InputStream?, bounds: android.graphics.BitmapFactory.Options, out: File) {
        runCatching {
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > FULL_MAX_PX) sample *= 2
            val bitmap = open()?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return
            @Suppress("DEPRECATION")
            val format = if (android.os.Build.VERSION.SDK_INT >= 30) android.graphics.Bitmap.CompressFormat.WEBP_LOSSY else android.graphics.Bitmap.CompressFormat.WEBP
            out.outputStream().use { bitmap.compress(format, 85, it) }
            bitmap.recycle()
        }.onFailure {
            out.delete()
            Log.w("KdeClipBridge", "History: couldn't keep the whole image", it)
        }
    }

    private fun picture(context: Context, open: () -> java.io.InputStream?, store: Boolean): String? = try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else if (!store) {
            ""
        } else {
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MEDIA_MAX_PX) sample *= 2
            val decoded = open()?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            }
            decoded?.let { bitmap ->
                val scale = minOf(1f, MEDIA_MAX_PX.toFloat() / maxOf(bitmap.width, bitmap.height))
                val small = if (scale < 1f) {
                    android.graphics.Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                } else bitmap
                // See-through images keep it (PNG); the rest are smaller as JPEG.
                val png = small.hasAlpha()
                val dir = File(context.filesDir, MEDIA_DIR).apply { mkdirs() }
                val out = File(dir, "${System.currentTimeMillis()}-${(0..9999).random()}.${if (png) "png" else "jpg"}")
                out.outputStream().use {
                    small.compress(if (png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG, 80, it)
                }
                if (small !== bitmap) small.recycle()
                bitmap.recycle()
                full(open, bounds, File(dir, fullName(out.name)))
                out.name
            }
        }
    } catch (t: Throwable) {
        Log.w("KdeClipBridge", "History: couldn't keep a picture of the image", t)
        null
    }

    /** [device] connected or disconnected. A connection after one already recorded, without a
     * disconnection between (the app was restarted, so its end went unrecorded), isn't repeated. */
    fun connection(context: Context, device: Device, connected: Boolean) = safely("a connection") {
        val app = context.applicationContext
        val on = app.getString(R.string.weld_log_connected, device.name)
        val off = app.getString(R.string.weld_log_disconnected, device.name)
        main.post {
            ensureLoaded(app)
            val last = entries.firstOrNull { it.text == on || it.text == off }
            if (connected && last?.text == on) return@post
            insert(app, Entry(System.currentTimeMillis(), Kind.EVENT, if (connected) Topic.CONNECTED else Topic.DISCONNECTED, if (connected) on else off))
        }
    }

    private fun add(context: Context, kind: Kind, topic: Topic, text: String) {
        val app = context.applicationContext
        val entry = Entry(System.currentTimeMillis(), kind, topic, text)
        if (Looper.myLooper() == Looper.getMainLooper()) insert(app, entry) else main.post { insert(app, entry) }
    }

    private fun insert(context: Context, entry: Entry) {
        ensureLoaded(context)
        entries.add(0, entry)
        val cutoff = entry.time - maxAgeMs(context)
        val gone = mutableListOf<Entry>()
        while (entries.size > MAX_ENTRIES || (entries.isNotEmpty() && entries.last().time < cutoff)) gone += entries.removeAt(entries.lastIndex)
        deleteMedia(context, gone)
        save(context)
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        deleteMedia(app, entries.toList())
        entries.clear()
        save(app)
        // And the pictures copied from it again.
        io.execute { copiedDir(app).deleteRecursively() }
    }

    /** Where a picture copied again from the history is put for the clipboard to hand out: one
     * at a time (see [copiedFile]), gone with the history. */
    private fun copiedDir(context: Context) = File(context.cacheDir, "clipboard/history")

    /** A place for [name], copied again: the one copied before it goes. */
    fun copiedFile(context: Context, name: String): File {
        val dir = copiedDir(context.applicationContext).apply { mkdirs() }
        dir.listFiles()?.forEach { if (it.name != name) it.delete() }
        return File(dir, name)
    }

    /** Takes out what's older than the history now keeps ([keepMinutes]). */
    fun prune(context: Context) {
        val app = context.applicationContext
        ensureLoaded(app)
        val cutoff = System.currentTimeMillis() - maxAgeMs(app)
        val gone = entries.filter { it.time < cutoff }
        if (gone.isEmpty()) return
        entries.removeAll(gone)
        deleteMedia(app, gone)
        save(app)
    }

    /** The entries [restore]d last: the history shows them coming back. */
    var restored: Set<Entry> = emptySet()
        private set

    /** Takes [gone] out at once (their pictures stay a little longer, for [restoreAll]). */
    fun removeAll(context: Context, gone: Collection<Entry>) {
        if (entries.removeAll(gone.toSet())) save(context.applicationContext)
        deleteLater(context.applicationContext, gone.toList())
    }

    /** Once Undo is no longer offered, the pictures of [gone] go - unless put back meanwhile. */
    private fun deleteLater(context: Context, gone: List<Entry>) {
        if (gone.none { it.media != null }) return
        main.postDelayed({ deleteMedia(context, gone.filter { it !in entries }) }, UNDO_GRACE_MS)
    }

    /** Puts [removeAll]ed entries back, each in its place by time. */
    fun restoreAll(context: Context, back: Collection<Entry>) {
        val app = context.applicationContext
        restored = back.toSet()
        back.filter { it !in entries }.forEach { entry ->
            val at = entries.indexOfFirst { it.time < entry.time }.let { if (it < 0) entries.size else it }
            entries.add(at, entry)
        }
        save(app)
    }

    /** Takes [entry] out (its picture stays a little longer, for [restore]). */
    fun remove(context: Context, entry: Entry) {
        val app = context.applicationContext
        if (entries.remove(entry)) save(app)
        deleteLater(app, listOf(entry))
    }

    /** Puts a [remove]d [entry] back, in its place by time. */
    fun restore(context: Context, entry: Entry) {
        val app = context.applicationContext
        if (entry in entries) return
        restored = setOf(entry)
        val at = entries.indexOfFirst { it.time < entry.time }.let { if (it < 0) entries.size else it }
        entries.add(at, entry)
        save(app)
    }

    /** Forgets what was shared (texts, pictures), keeping the events themselves. */
    fun forgetContent(context: Context) {
        val app = context.applicationContext
        ensureLoaded(app)
        deleteMedia(app, entries.toList())
        io.execute { copiedDir(app).deleteRecursively() }
        entries.indices.forEach { i -> entries[i].let { if (it.detail != null || it.media != null) entries[i] = it.copy(detail = null, media = null) } }
        save(app)
    }

    /** Forgets what sensitive copies (passwords) were, keeping that they were shared. */
    fun forgetSensitive(context: Context) {
        val app = context.applicationContext
        ensureLoaded(app)
        val gone = entries.filter { it.sensitive }
        if (gone.isEmpty()) return
        deleteMedia(app, gone)
        entries.indices.forEach { i -> entries[i].let { if (it.sensitive) entries[i] = it.copy(detail = null, media = null, sensitive = false) } }
        save(app)
    }

    private fun deleteMedia(context: Context, gone: List<Entry>) {
        val files = gone.mapNotNull { mediaFile(context, it) }.flatMap { listOf(it, File(it.parentFile, fullName(it.name))) }
        if (files.isNotEmpty()) io.execute { files.forEach { it.delete() } }
    }

    private fun save(context: Context) {
        val snapshot = entries.toList()
        io.execute {
            try {
                val array = JSONArray()
                snapshot.forEach {
                    val o = JSONObject().put("t", it.time).put("k", it.kind.name).put("p", it.topic.name).put("x", it.text)
                    it.detail?.let { d -> o.put("d", d) }
                    it.media?.let { m -> o.put("m", m) }
                    if (it.sensitive) o.put("s", true)
                    array.put(o)
                }
                val file = File(context.filesDir, FILE)
                val tmp = File(context.filesDir, "$FILE.tmp")
                tmp.writeText(array.toString())
                tmp.renameTo(file)
            } catch (e: Exception) {
                Log.w("KdeClipBridge", "Couldn't save the message history", e)
            }
        }
    }
}
