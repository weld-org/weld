/*
 * SPDX-FileCopyrightText: 2026 Weld contributors
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.ClipData
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.preference.PreferenceManager
import org.kde.kdeconnect.NetworkPacket
import org.kde.kdeconnect_tp.BuildConfig
import org.kde.kdeconnect_tp.R
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors

/**
 * Weld, experimental: images and files on the clipboard, both ways, through the desktop's own
 * `kdeconnect.clipboard.file` packet (a payload plus a "filename"). The desktop sends copied
 * images as PNG and copied files as themselves (up to its 50 MB default), and puts what it
 * receives on its clipboard as a file. Files live in the cache dir, one at a time per direction.
 */
object WeldClipboardFiles {
    private const val TAG = "KdeClipBridge"

    /** The desktop's own default limit (maxClipboardFileSizeMB). */
    const val MAX_BYTES = 50L * 1024 * 1024
    /** Files from a PC kept (the newest), so a keyboard's paste suggestion still finds one it showed a moment ago. */
    private const val KEEP_RECEIVED = 3

    private val ownAuthority = BuildConfig.APPLICATION_ID + ".fileprovider"
    private val io = Executors.newSingleThreadExecutor()

    fun isEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.clipboard_preference_key_files), false)

    /** A file Weld itself put on the clipboard (received from a PC). */
    fun isOwn(uri: Uri): Boolean = uri.authority == ownAuthority

    /** The clip's content URI if it holds an image or other file rather than text. */
    fun fileUriOf(clip: ClipData): Uri? {
        if (clip.itemCount == 0) return null
        val uri = clip.getItemAt(0).uri ?: return null
        if (uri.scheme != "content") return null
        val description = clip.description
        val types = (0 until description.mimeTypeCount).map { description.getMimeType(it) }
        // Plain or styled text handed over by URI is still text: leave it to the text path.
        if (types.isNotEmpty() && types.all { it == "text/plain" || it == "text/html" }) return null
        return uri
    }

    sealed interface ReadResult {
        data class Ready(val file: File, val name: String) : ReadResult
        /** Weld has no grant to this URI (eg. the shell read the clip, not Weld). */
        data object NoAccess : ReadResult
        data object Failed : ReadResult
    }

    /** Copies the clip's file into the cache, off the main thread; [done] runs on [io]. */
    fun readAsync(context: Context, uri: Uri, done: (ReadResult) -> Unit) {
        io.execute { done(read(context, uri)) }
    }

    private fun read(context: Context, uri: Uri): ReadResult {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0 && !c.isNull(n)) name = c.getString(n)
                    if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                }
            }
        } catch (_: SecurityException) {
            return ReadResult.NoAccess
        } catch (t: Throwable) {
            Log.d(TAG, "Clipboard file: no name/size from the provider", t)
        }
        if (size > MAX_BYTES) {
            Log.i(TAG, "Clipboard file: over ${MAX_BYTES / 1024 / 1024} MB, not sent")
            return ReadResult.Failed
        }
        val fileName = safeName(name, resolver.getType(uri))
        val dir = freshDir(context, "out")
        val file = File(dir, fileName)
        return try {
            val input = resolver.openInputStream(uri) ?: return ReadResult.Failed
            input.use { if (!copyLimited(it, file)) return ReadResult.Failed }
            Log.d(TAG, "Clipboard file: read ${file.length()} bytes")
            ReadResult.Ready(file, fileName)
        } catch (_: SecurityException) {
            ReadResult.NoAccess
        } catch (t: Throwable) {
            Log.w(TAG, "Clipboard file: read failed", t)
            ReadResult.Failed
        }
    }

    /** Saves a file a PC sent, off the main thread, then calls [done] with its content URI. */
    fun receiveAsync(context: Context, np: NetworkPacket, done: (Uri, String, String) -> Unit) {
        val payload = np.payload ?: return
        io.execute {
            try {
                val input = payload.inputStream ?: return@execute
                if (np.payloadSize > MAX_BYTES) {
                    Log.i(TAG, "Clipboard file from a PC: over the size limit, skipped")
                    return@execute
                }
                val fileName = plainName(safeName(np.getStringOrNull("filename"), null))
                val file = File(freshDir(context, "in", keep = KEEP_RECEIVED), fileName)
                if (!copyLimited(input, file, np.payloadSize)) return@execute
                val uri = FileProvider.getUriForFile(context, ownAuthority, file)
                Log.d(TAG, "Clipboard file from a PC: received ${file.length()} bytes")
                grantToKeyboard(context, uri)
                done(uri, fileName, fingerprint(file))
            } catch (t: Throwable) {
                Log.w(TAG, "Clipboard file from a PC: receive failed", t)
            } finally {
                payload.close()
            }
        }
    }

    /** Copies at most [MAX_BYTES] (and exactly [expected] when known); false if it didn't fit. */
    private fun copyLimited(input: InputStream, file: File, expected: Long = -1): Boolean {
        var total = 0L
        file.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (expected < 0 || total < expected) {
                val want = if (expected < 0) buffer.size else minOf(buffer.size.toLong(), expected - total).toInt()
                val read = input.read(buffer, 0, want)
                if (read < 0) break
                total += read
                if (total > MAX_BYTES) {
                    Log.i(TAG, "Clipboard file: over the size limit, dropped")
                    out.close()
                    file.delete()
                    return false
                }
                out.write(buffer, 0, read)
            }
        }
        if (expected >= 0 && total < expected) {
            file.delete()
            return false
        }
        return true
    }

    /** The file's content as a SHA-256 hex string, to tell the same file sent again. */
    private fun fingerprint(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** cache/clipboard/[which], emptied but for its [keep] newest files. */
    private fun freshDir(context: Context, which: String, keep: Int = 0): File =
        File(File(context.cacheDir, "clipboard"), which).apply {
            listFiles()?.sortedByDescending { it.lastModified() }?.drop(keep)?.forEach { it.delete() }
            mkdirs()
        }

    /**
     * Lets the keyboard read a file Weld puts on the clipboard, for as long as Weld runs. Android
     * only lends it access while that clip is the current one; keyboards with a paste suggestion
     * (eg. FUTO's) keep showing it a moment longer, and tapping it then passes on a file they can
     * no longer read - FUTO crashes on that. A grant from Weld, the file's owner, doesn't end
     * with the clip, and the last few files are kept for it ([KEEP_RECEIVED]).
     */
    private fun grantToKeyboard(context: Context, uri: Uri) {
        try {
            val keyboard = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,
            )?.substringBefore('/') ?: return
            context.grantUriPermission(keyboard, uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't let the keyboard read the clipboard file", t)
        }
    }

    /** A file name with no path in it; made up from the MIME type when there's none. */
    /** A name made of the moment the desktop app copied an image (eg. 1797277735783.PNG) reads as
     * one: image-20261214-204855.png - what an app it's pasted into shows. Other names as they are. */
    private fun plainName(name: String): String {
        if (!Regex("""\d{10,}\.[A-Za-z0-9]+""").matches(name)) return name
        val millis = name.substringBefore('.').toLongOrNull()?.takeIf { it in 1_000_000_000_000..9_999_999_999_999 } ?: System.currentTimeMillis()
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(java.util.Date(millis))
        return "image-$stamp.${name.substringAfterLast('.').lowercase()}"
    }

    private fun safeName(name: String?, mime: String?): String {
        val clean = name?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.replace(Regex("[\\u0000-\\u001f]"), "")?.trim()
        if (!clean.isNullOrEmpty() && clean != "." && clean != "..") return clean.take(120)
        val ext = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "bin"
        return "clipboard-${System.currentTimeMillis()}.$ext"
    }
}
