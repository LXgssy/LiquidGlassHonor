package io.github.liuran001.mmliquidglass

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import io.github.offlineglass.config.LocalSettings

/** Exposes per-app bar appearance settings to LSPosed host processes without requiring XposedService. */
class BarSettingsProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return Bundle()
        val packageName = arg.orEmpty()
        if (method == "report_active") {
            val callers = runCatching {
                ctx.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
            }.getOrDefault(emptyArray())
            if (packageName.isNotBlank() && packageName in callers) {
                LocalSettings.reportActive(ctx, packageName)
            }
            return Bundle.EMPTY
        }
        val prefs = LocalSettings.exportPreferences(ctx)
        val globalAuto = prefs.getBoolean("glass_auto_invert_enabled", true)
        val prefix = "appcfg_${packageName}_"
        val override = prefs.getBoolean(prefix + "override", false)
        val appAuto = if (override) {
            prefs.getBoolean(prefix + "auto_invert_enabled", true)
        } else {
            true
        }
        val theme = if (override) {
            prefs.getInt(prefix + "theme_mode", 0)
        } else {
            prefs.getInt("glass_theme_mode", 0)
        }
        return Bundle().apply {
            putInt("theme_mode", theme.coerceIn(0, 2))
            putBoolean("auto_invert_enabled", globalAuto && appAuto)
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
