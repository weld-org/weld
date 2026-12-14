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
 * again. Newest first; kept on disk, at most [MAX_ENTRIES] and [MAX_AGE_MS] old.
 *
 * Never what was copied: a clipboard event says that something was shared, with whom.
 */
object WeldMessageLog {
    enum class Kind { MESSAGE, EVENT }

    /** What an event is about, for its icon. Messages have [Topic.NONE]. */
    enum class Topic { NONE, CONNECTED, DISCONNECTED, PAIRING, PAIRED, UNPAIRED, CLIPBOARD_SENT, CLIPBOARD_RECEIVED }

    data class Entry(val time: Long, val kind: Kind, val topic: Topic, val text: String)

    private const val FILE = "weld_message_log.json"
    private const val MAX_ENTRIES = 300
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    /** Clipboard events from one device closer together than this are one entry, its count
     * going up ("3 times") - a burst of copies isn't a page of identical lines. */
    private const val MERGE_WINDOW_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())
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
                        Entry(o.getLong("t"), Kind.valueOf(o.getString("k")), Topic.valueOf(o.optString("p", "NONE")), o.getString("x"))
                    }.getOrNull()
                }
            }
        } catch (e: Exception) {
            Log.w("KdeClipBridge", "Message history unreadable, starting afresh", e)
            emptyList()
        }
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        entries.addAll(0, read.filter { it.time >= cutoff }.take(MAX_ENTRIES))
    }

    fun message(context: Context, text: String) = add(context, Kind.MESSAGE, Topic.NONE, text)

    fun event(context: Context, topic: Topic, text: String) = add(context, Kind.EVENT, topic, text)

    /** Clipboard shared with [device], [sent] or received; merged with the last one like it. */
    fun clipboard(context: Context, device: Device, sent: Boolean, file: String? = null) {
        val app = context.applicationContext
        val topic = if (sent) Topic.CLIPBOARD_SENT else Topic.CLIPBOARD_RECEIVED
        val text = when {
            file != null && sent -> app.getString(R.string.weld_log_file_sent, file, device.name)
            file != null -> app.getString(R.string.weld_log_file_received, file, device.name)
            sent -> app.getString(R.string.weld_log_clipboard_sent, device.name)
            else -> app.getString(R.string.weld_log_clipboard_received, device.name)
        }
        if (file != null) { event(app, topic, text); return }
        main.post {
            ensureLoaded(app)
            val now = System.currentTimeMillis()
            val last = entries.firstOrNull()
            if (last != null && last.topic == topic && now - last.time < MERGE_WINDOW_MS && (last.text == text || last.text.startsWith("$text ("))) {
                val count = Regex("""\((\d+)×\)$""").find(last.text)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                entries[0] = Entry(now, Kind.EVENT, topic, "$text (${count + 1}×)")
                save(app)
            } else {
                insert(app, Entry(now, Kind.EVENT, topic, text))
            }
        }
    }

    /** [device] connected or disconnected. A connection after one already recorded, without a
     * disconnection between (the app was restarted, so its end went unrecorded), isn't repeated. */
    fun connection(context: Context, device: Device, connected: Boolean) {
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
        val cutoff = entry.time - MAX_AGE_MS
        while (entries.size > MAX_ENTRIES || (entries.isNotEmpty() && entries.last().time < cutoff)) entries.removeAt(entries.lastIndex)
        save(context)
    }

    fun clear(context: Context) {
        entries.clear()
        save(context.applicationContext)
    }

    private fun save(context: Context) {
        val snapshot = entries.toList()
        io.execute {
            try {
                val array = JSONArray()
                snapshot.forEach {
                    array.put(JSONObject().put("t", it.time).put("k", it.kind.name).put("p", it.topic.name).put("x", it.text))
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
