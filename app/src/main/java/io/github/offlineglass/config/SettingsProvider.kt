package io.github.offlineglass.config

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle

class SettingsProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let { LocalSettings.applyFormalDefaultsOnce(it) }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = requireNotNull(context)
        return when (method) {
            ConfigContract.METHOD_DOUYIN_TOP_TABS -> {
                val callers = context.packageManager.getPackagesForUid(android.os.Binder.getCallingUid()).orEmpty()
                val accepted = "com.ss.android.ugc.aweme" in callers && arg == "com.ss.android.ugc.aweme"
                if (accepted) extras?.getString(ConfigContract.KEY_DOUYIN_TOP_TABS)?.let {
                    LocalSettings.reportDouyinTopChannels(context, it)
                }
                Bundle().apply { putBoolean("accepted", accepted) }
            }
            ConfigContract.METHOD_REPORT_NAVIGATION -> {
                val packageName = arg.orEmpty()
                val callers = context.packageManager.getPackagesForUid(android.os.Binder.getCallingUid()).orEmpty()
                if (packageName in callers) {
                    extras?.getStringArrayList(ConfigContract.KEY_NAVIGATION_LABELS)?.let {
                        LocalSettings.reportNavigationLabels(context, packageName, it)
                    }
                }
                Bundle.EMPTY
            }
            ConfigContract.METHOD_GET -> {
                val packageName = arg.orEmpty()
                LocalSettings.configSnapshot(context, packageName).apply {
                    putBoolean(ConfigContract.KEY_SYSTEM_DARK, SystemTheme.isDark(context))
                }
            }
            ConfigContract.METHOD_REPORT_ACTIVE -> {
                arg?.takeIf { it.isNotBlank() }?.let { LocalSettings.reportActive(context, it) }
                Bundle.EMPTY
            }
            ConfigContract.METHOD_SNAPSHOT -> {
                val settings = LocalSettings.snapshot(context)
                Bundle().apply {
                    putString(ConfigContract.KEY_LAST_ACTIVE_PACKAGE, settings.lastActivePackage)
                    putLong(ConfigContract.KEY_LAST_ACTIVE_TIME, settings.lastActiveTime)
                }
            }
            else -> super.call(method, arg, extras) ?: Bundle.EMPTY
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val packageName = selectionArgs?.firstOrNull().orEmpty()
        val config = LocalSettings.configFor(requireNotNull(context), packageName)
        return MatrixCursor(arrayOf("package", "enabled", "blur", "light_alpha", "dark_alpha")).apply {
            addRow(arrayOf<Any?>(
                packageName,
                if (config.enabled) 1 else 0,
                config.blurRadius,
                config.lightAlpha,
                config.darkAlpha,
            ))
        }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.offlineglass.config"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
