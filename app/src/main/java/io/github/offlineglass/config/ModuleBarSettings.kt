package io.github.offlineglass.config

import android.content.Context
import android.net.Uri

/**
 * Runtime appearance settings shared with target processes through the module's exported
 * provider. Values are cached once per host process so bar controllers can poll safely at
 * frame rate; reopen a target app after changing module settings.
 */
object ModuleBarSettings {
    private const val AUTHORITY = "io.github.lxgssy.liquidglasshonor.settings"
    private val cache = HashMap<String, Pair<Int, Boolean>>()

    @JvmStatic
    fun read(context: Context?, packageName: String): Pair<Int, Boolean> {
        synchronized(this) { cache[packageName]?.let { return it } }
        // Do not cache defaults before the host Context is available: early
        // hook callbacks run before Application.attach and would otherwise
        // permanently pin every later read to "follow system".
        if (context == null) return GlassConfig.THEME_SYSTEM to true
        val result = runCatching {
            val extras = context.applicationContext.contentResolver.call(
                Uri.parse("content://$AUTHORITY"), "get", packageName, null,
            )
            if (extras != null) {
                extras.getInt("theme_mode", GlassConfig.THEME_SYSTEM)
                    .coerceIn(GlassConfig.THEME_SYSTEM, GlassConfig.THEME_DARK) to
                    extras.getBoolean("auto_invert_enabled", true)
            } else null
        }.onFailure {
            android.util.Log.w("LiquidTabSettings", "bar settings provider failed pkg=$packageName", it)
        }.getOrNull()
        if (result != null) {
            synchronized(this) { cache[packageName] = result }
            return result
        }
        return GlassConfig.THEME_SYSTEM to true
    }

    @JvmStatic
    fun effective(context: Context?, packageName: String): GlassConfig {
        val (theme, auto) = read(context, packageName)
        return GlassConfig(themeMode = theme, autoInvert = auto)
    }

    @JvmStatic
    fun applyTo(config: GlassConfig, packageName: String, context: Context?): GlassConfig {
        val runtime = effective(context, packageName)
        return config.copy(themeMode = runtime.themeMode, autoInvert = runtime.autoInvert)
    }

    /**
     * Resolve a bottom bar's dark state.
     *  - explicit light/dark theme always wins;
     *  - otherwise auto-invert follows page content when enabled;
     *  - with auto-invert disabled, follow the system night mode.
     */
    @JvmStatic
    fun resolveDark(context: Context?, packageName: String, contentDark: Boolean, systemDark: Boolean): Boolean {
        val (theme, autoInvert) = read(context, packageName)
        return when (theme) {
            GlassConfig.THEME_LIGHT -> false
            GlassConfig.THEME_DARK -> true
            else -> if (autoInvert) contentDark else systemDark
        }
    }
}
