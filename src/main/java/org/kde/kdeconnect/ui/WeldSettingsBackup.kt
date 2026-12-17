/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import org.kde.kdeconnect_tp.BuildConfig
import org.kde.kdeconnect_tp.R
import java.io.File

/**
 * Settings > Backup: every setting into one file, and back from it - on this phone after a
 * reinstall, or on another one.
 *
 * In the file: the app's settings (upstream's and Weld's, nicknames and devices added by IP
 * included), each paired device's features (which are on) and the features' own settings.
 * Not in it: what makes this phone itself to the others (its keys, certificate and id - copied,
 * two phones would pass for one), the pairings, the history, and what the app only remembers
 * for itself (caches, the built-in watcher's secret).
 *
 * Importing puts the settings back exactly as they were exported - one not in the file goes back
 * to its default - then restarts the app, so everything reads them afresh.
 */
object WeldSettingsBackup {
    private const val FORMAT = "weld-settings"
    private const val VERSION = 1
    private const val TAG = "KdeClipBridge"

    /** What the app keeps with its settings that isn't one: the phone's identity (its keys, id,
     * and the name the others know it by - it stays with the phone), and one-off marks. */
    private val NOT_SETTINGS = setOf(
        "privateKey", "publicKey", "certificate", "keyAlgorithm",
        "device_id_preference", "device_name_preference",
        "device_name_downloaded_preference",
        "weld_history_empty_received_cleaned",
        KEY_IMPORTED_MADE, KEY_IMPORTED_PHONE, KEY_IMPORTED_AT,
    )

    /** The backup the settings came from, kept after importing it (not settings themselves, so
     * neither exported nor replaced by the next import): when it was made, on which phone, and
     * when it was imported. */
    private const val KEY_IMPORTED_MADE = "weld_backup_imported_made"
    private const val KEY_IMPORTED_PHONE = "weld_backup_imported_phone"
    private const val KEY_IMPORTED_AT = "weld_backup_imported_at"

    /** Dates on the Backup page as ISO 8601 reads them: year, month, day, then the time. */
    private fun isoTime(time: Long): String =
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(java.util.Date(time))

    /** Notes the backup [backup] just applied came from, for the Backup page to say. */
    private fun rememberImported(context: Context, backup: Backup) {
        PreferenceManager.getDefaultSharedPreferences(context).edit(commit = true) {
            putLong(KEY_IMPORTED_MADE, backup.exported)
            backup.phone?.let { putString(KEY_IMPORTED_PHONE, it) } ?: remove(KEY_IMPORTED_PHONE)
            putLong(KEY_IMPORTED_AT, System.currentTimeMillis())
        }
    }

    /** The card saying which backup the settings were imported from, or null if none was. */
    private fun importedRow(context: Context): Preference? {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val at = prefs.getLong(KEY_IMPORTED_AT, 0L).takeIf { it > 0 } ?: return null
        val made = prefs.getLong(KEY_IMPORTED_MADE, 0L).takeIf { it > 0 }
        val phone = prefs.getString(KEY_IMPORTED_PHONE, null)
        return InUsePreference(context, listOfNotNull(
            phone?.let { context.getString(R.string.weld_backup_in_use_from) to it },
            made?.let { context.getString(R.string.weld_backup_in_use_made) to isoTime(it) },
            context.getString(R.string.weld_backup_in_use_imported) to isoTime(at),
        )).apply {
            key = "weld_settings_imported"
            isPersistent = false
            isSelectable = false
            setTitle(R.string.weld_backup_in_use_title)
        }
    }

    /** The backup in use as a small card of its own: a badge, the title, and [details] as rows
     * of label and value meeting at the middle (weld_preference_backup_in_use). */
    private class InUsePreference(context: Context, private val details: List<Pair<String, String>>) : Preference(context) {
        init {
            layoutResource = R.layout.weld_preference_backup_in_use
        }

        override fun onBindViewHolder(holder: androidx.preference.PreferenceViewHolder) {
            super.onBindViewHolder(holder)
            val table = holder.findViewById(R.id.weld_backup_details) as android.widget.LinearLayout
            table.removeAllViews()
            val gap = (8 * context.resources.displayMetrics.density).toInt()
            val label = com.google.android.material.color.MaterialColors.getColor(table, com.google.android.material.R.attr.colorOnSurfaceVariant)
            val value = com.google.android.material.color.MaterialColors.getColor(table, com.google.android.material.R.attr.colorOnSurface)
            details.forEach { (name, text) ->
                val row = android.widget.LinearLayout(context).apply { setPadding(0, gap / 2, 0, gap / 2) }
                fun cell(content: String, color: Int, end: Boolean) = android.widget.TextView(context).apply {
                    this.text = content
                    setTextColor(color)
                    androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                    setTextColor(color)
                    // Digits of even width, so the dates line up.
                    fontFeatureSettings = "tnum"
                    gravity = if (end) android.view.Gravity.END else android.view.Gravity.START
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (end) marginEnd = gap else marginStart = gap
                    }
                }
                row.addView(cell(name, label, end = true))
                row.addView(cell(text, value, end = false))
                table.addView(row)
            }
        }
    }

    /** In a device's own file, what describes the device rather than what's set for it. */
    private val DEVICE_FACTS = setOf("certificate", "deviceName", "deviceType", "protocolVersion")

    private fun prefsDir(context: Context) = File(context.applicationInfo.dataDir, "shared_prefs")
    private fun defaultName(context: Context) = context.packageName + "_preferences"

    /** The settings files of the features (a device's, or all devices' ones): "<...>_preferences". */
    private fun featureFiles(context: Context): List<String> {
        val default = defaultName(context)
        return prefsDir(context).listFiles().orEmpty().map { it.name.removeSuffix(".xml") }
            .filter { it.endsWith("_preferences") && it != default }
    }

    /** The paired devices, by id: a device's own settings file is named after its id. */
    private fun deviceIds(context: Context): List<String> =
        context.getSharedPreferences("trusted_devices", Context.MODE_PRIVATE).all.keys.toList()

    // --- Writing and reading the file ---

    private fun valuesToJson(values: Map<String, *>, skip: Set<String> = emptySet()): JSONObject {
        val o = JSONObject()
        values.forEach { (key, value) ->
            if (key in skip) return@forEach
            val (type, v) = when (value) {
                is Boolean -> "boolean" to value
                is Int -> "int" to value
                is Long -> "long" to value
                is Float -> "float" to value.toDouble()
                is String -> "string" to value
                is Set<*> -> "set" to JSONArray(value.map { it.toString() })
                else -> return@forEach
            }
            o.put(key, JSONObject().put("type", type).put("value", v))
        }
        return o
    }

    private fun SharedPreferences.Editor.putJson(key: String, entry: JSONObject) {
        when (entry.getString("type")) {
            "boolean" -> putBoolean(key, entry.getBoolean("value"))
            "int" -> putInt(key, entry.getInt("value"))
            "long" -> putLong(key, entry.getLong("value"))
            "float" -> putFloat(key, entry.getDouble("value").toFloat())
            "string" -> putString(key, entry.getString("value"))
            "set" -> entry.getJSONArray("value").let { a -> putStringSet(key, (0 until a.length()).map(a::getString).toSet()) }
        }
    }

    /** All of it, as the file's text. */
    fun export(context: Context): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("app", "Weld ${BuildConfig.VERSION_NAME}")
            .put("exported", System.currentTimeMillis())
            .put("phone", org.kde.kdeconnect.helpers.DeviceHelper.getDeviceName(context))
            .put("settings", valuesToJson(PreferenceManager.getDefaultSharedPreferences(context).all, NOT_SETTINGS))
        val features = JSONObject()
        featureFiles(context).forEach { name ->
            features.put(name, valuesToJson(context.getSharedPreferences(name, Context.MODE_PRIVATE).all))
        }
        root.put("features", features)
        val devices = JSONObject()
        deviceIds(context).forEach { id ->
            val prefs = context.getSharedPreferences(id, Context.MODE_PRIVATE)
            devices.put(id, JSONObject()
                // To recognise it by in the file; not read back.
                .put("name", prefs.getString("deviceName", null) ?: id)
                .put("settings", valuesToJson(prefs.all, DEVICE_FACTS)))
        }
        root.put("devices", devices)
        return root.toString(2)
    }

    /** A file read and checked: where it's from, and what applying it does. */
    class Backup(val root: JSONObject) {
        val phone: String? get() = root.optString("phone").ifEmpty { null }
        val exported: Long get() = root.optLong("exported")
    }

    fun read(text: String): Backup? = runCatching {
        JSONObject(text).takeIf { it.optString("format") == FORMAT && it.optInt("version") in 1..VERSION }?.let(::Backup)
    }.getOrNull()

    /** Puts the settings back as in [backup]: exactly (what it doesn't have goes back to default). */
    fun apply(context: Context, backup: Backup) {
        val root = backup.root
        val settings = root.getJSONObject("settings")
        PreferenceManager.getDefaultSharedPreferences(context).let { prefs ->
            prefs.edit(commit = true) {
                prefs.all.keys.filter { it !in NOT_SETTINGS && !settings.has(it) }.forEach(::remove)
                settings.keys().forEach { key -> if (key !in NOT_SETTINGS) putJson(key, settings.getJSONObject(key)) }
            }
        }
        val features = root.optJSONObject("features") ?: JSONObject()
        (featureFiles(context) + features.keys().asSequence()).toSet().forEach { name ->
            if (!name.endsWith("_preferences") || name == defaultName(context)) return@forEach
            val values = features.optJSONObject(name)
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit(commit = true) {
                clear()
                values?.keys()?.forEach { key -> putJson(key, values.getJSONObject(key)) }
            }
        }
        // Only for devices paired here: one that isn't gets its settings once paired again, from
        // the features' files above (those are by device id too).
        val devices = root.optJSONObject("devices") ?: JSONObject()
        val paired = deviceIds(context).toSet()
        devices.keys().forEach { id ->
            if (id !in paired) return@forEach
            val values = devices.getJSONObject(id).optJSONObject("settings") ?: return@forEach
            val prefs = context.getSharedPreferences(id, Context.MODE_PRIVATE)
            prefs.edit(commit = true) {
                prefs.all.keys.filter { it !in DEVICE_FACTS && !values.has(it) }.forEach(::remove)
                values.keys().forEach { key -> if (key !in DEVICE_FACTS) putJson(key, values.getJSONObject(key)) }
            }
        }
    }

    /** Starts the app again, on its first page, so every part reads the settings afresh. */
    private fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        context.startActivity(Intent.makeRestartActivityTask(launch.component))
        Runtime.getRuntime().exit(0)
    }

    // --- The two rows ---

    fun preferences(context: Context): List<Preference> = listOfNotNull(
        importedRow(context),
        Preference(context).apply {
            key = "weld_settings_export"
            isPersistent = false
            setTitle(R.string.weld_backup_export_title)
            setSummary(R.string.weld_backup_export_summary)
            setOnPreferenceClickListener { (it.context as? ComponentActivity)?.let(::pickExportFile); true }
        },
        Preference(context).apply {
            key = "weld_settings_import"
            isPersistent = false
            setTitle(R.string.weld_backup_import_title)
            setSummary(R.string.weld_backup_import_summary)
            setOnPreferenceClickListener { (it.context as? ComponentActivity)?.let(::pickImportFile); true }
        },
    )

    /** Asks for a file through Android's own picker - registered on the activity when tapped
     * (Settings is also built by the search without being shown), let go once answered. */
    private fun <I, O> ask(
        activity: ComponentActivity,
        contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
        input: I,
        answered: (O) -> Unit,
    ) {
        var launcher: androidx.activity.result.ActivityResultLauncher<I>? = null
        launcher = activity.activityResultRegistry.register("weld_backup_${System.nanoTime()}", contract) { result ->
            launcher?.unregister()
            answered(result)
        }
        try {
            launcher.launch(input)
        } catch (_: android.content.ActivityNotFoundException) {
            launcher.unregister()
            Toast.makeText(activity, R.string.no_file_browser, Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickExportFile(activity: ComponentActivity) {
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())
        ask(activity, ActivityResultContracts.CreateDocument("application/json"), "weld-settings-$day.json") { uri: Uri? ->
            uri ?: return@ask
            val done = runCatching {
                activity.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(export(activity).toByteArray()) }
            }.onFailure { Log.w(TAG, "Couldn't export the settings", it) }.isSuccess
            org.kde.kdeconnect.ui.compose.components.WeldSnackbar.shared.show(activity.getString(if (done) R.string.weld_backup_exported else R.string.weld_backup_export_failed))
        }
    }

    private fun pickImportFile(activity: ComponentActivity) {
        ask(activity, ActivityResultContracts.OpenDocument(), arrayOf("application/json", "text/plain", "application/octet-stream")) { uri: Uri? ->
            uri ?: return@ask
            val backup = runCatching {
                activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()?.let(::read)
            if (backup == null) {
                org.kde.kdeconnect.ui.compose.components.WeldSnackbar.shared.show(activity.getString(R.string.weld_backup_not_settings))
                return@ask
            }
            val from = listOfNotNull(
                backup.phone,
                backup.exported.takeIf { it > 0 }?.let(::isoTime),
            ).joinToString(", ")
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.weld_backup_import_confirm_title)
                .setMessage(activity.getString(R.string.weld_backup_import_confirm, from))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.weld_backup_import_action) { _, _ ->
                    runCatching {
                        apply(activity, backup)
                        rememberImported(activity, backup)
                    }
                        .onSuccess { restart(activity) }
                        .onFailure {
                            Log.w(TAG, "Couldn't import the settings", it)
                            org.kde.kdeconnect.ui.compose.components.WeldSnackbar.shared.show(activity.getString(R.string.weld_backup_import_failed))
                        }
                }
                .show()
        }
    }
}
