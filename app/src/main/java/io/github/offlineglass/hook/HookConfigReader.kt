package io.github.offlineglass.hook

import android.content.Context
import io.github.offlineglass.config.GlassConfig
import io.github.offlineglass.config.ModuleBarSettings
import io.github.offlineglass.targets.AppCatalog

/**
 * Merged-module configuration adapter.
 *
 * The Douyin bottom bar now ships inside LiquidGlassHonor and uses its built-in defaults.
 * The old standalone LiquidTab provider/preferences are intentionally not required.
 */
object HookConfigReader {
    @Volatile private var runtimeContext: Context? = null

    private fun defaults(packageName: String, context: Context? = runtimeContext): GlassConfig {
        val spec = AppCatalog.forPackage(packageName)
        val global = GlassConfig()
        val base = global.materialDefaults(packageName).copy(
            enabled = true,
            iconOnly = (spec?.defaultIconOnly == true) || global.iconOnly,
            hiddenMask = global.hiddenMask or (spec?.defaultHiddenMask ?: 0),
            customAccentColor = spec?.defaultAccentColor ?: global.customAccentColor,
            detachedPublish = (spec?.defaultDetachedPublish == true) || global.detachedPublish,
        ).normalized(packageName)
        return ModuleBarSettings.applyTo(base, packageName, context)
    }

    private fun GlassConfig.materialDefaults(packageName: String): GlassConfig =
        if (packageName == "com.ss.android.ugc.aweme") this else this

    fun startupSnapshot(packageName: String): GlassConfig? = defaults(packageName)

    fun cachedSnapshot(packageName: String): GlassConfig? = defaults(packageName)

    fun isAppEnabledAtProcessLoad(packageName: String): Boolean = true

    fun readStartupConfig(context: Context, packageName: String): GlassConfig? {
        runtimeContext = context.applicationContext
        reportActive(context, packageName)
        return defaults(packageName, runtimeContext)
    }

    fun read(context: Context, packageName: String): GlassConfig {
        runtimeContext = context.applicationContext
        return defaults(packageName, runtimeContext)
    }

    fun readFresh(context: Context, packageName: String): GlassConfig {
        runtimeContext = context.applicationContext
        return defaults(packageName, runtimeContext)
    }

    fun readFreshAsync(context: Context, packageName: String, complete: (GlassConfig?) -> Unit) {
        complete(defaults(packageName))
    }

    fun acceptPushedConfig(
        packageName: String,
        config: GlassConfig,
        transient: Boolean = false,
        revision: Long = -1L,
    ): Boolean = false

    fun requestConfigSync(
        context: Context,
        packageName: String,
        complete: ((GlassConfig?) -> Unit)? = null,
    ) {
        runtimeContext = context.applicationContext
        complete?.invoke(defaults(packageName, runtimeContext))
    }

    fun reportActive(context: Context, packageName: String) {
        runCatching {
            context.applicationContext.contentResolver.call(
                android.net.Uri.parse("content://io.github.lxgssy.liquidglasshonor.settings"),
                "report_active",
                packageName,
                null,
            )
        }
    }

    fun reportActive(context: Context, packageName: String, detail: String) = reportActive(context, packageName)
}
