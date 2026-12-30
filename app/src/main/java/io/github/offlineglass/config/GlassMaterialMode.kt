package io.github.offlineglass.config

/** Material only: this never owns native view binding, layout or navigation. */
internal enum class GlassMaterialMode {
    LIQUID, FROSTED, SOLID, CLEAR;

    companion object {
        fun resolve(solid: Boolean, liquid: Boolean, blurRadius: Float): GlassMaterialMode = when {
            solid -> SOLID
            liquid -> LIQUID
            blurRadius > 0f -> FROSTED
            else -> CLEAR
        }

        fun usesIndependentSettings(packageName: String): Boolean =
            packageName == "com.miui.home" || packageName == "com.android.systemui"

        /** Do not change adapter-owned calibration while in liquid mode. */
        fun forHost(raw: GlassConfig, adapted: GlassConfig, packageName: String): GlassConfig {
            val policy = if (usesIndependentSettings(packageName)) adapted.materialMode else raw.materialMode
            val solid = policy == SOLID || (policy == LIQUID && adapted.solidBarEnabled)
            val liquid = policy == LIQUID && adapted.liquidGlassEnabled && !solid
            val blur = when (policy) {
                SOLID, CLEAR -> 0f
                FROSTED -> if (usesIndependentSettings(packageName)) adapted.blurRadius else raw.blurRadius
                LIQUID -> adapted.blurRadius
            }
            return adapted.copy(
                solidBarEnabled = false,
                // Honor build: every bar uses the shared LiquidTab host so the native
                // Honor 流光通透 surface can replace all self-drawn glass materials.
                liquidGlassEnabled = true,
                glassmioEnabled = false,
                outlineEnabled = false,
                blurRadius = 0f,
                backdropCapture = false,
                nativeBlur = false,
                topGradientBlurEnabled = false,
                bottomGradientBlurEnabled = false,
            )
        }
    }
}

internal val GlassConfig.materialMode: GlassMaterialMode
    get() = GlassMaterialMode.resolve(solidBarEnabled, liquidGlassEnabled, blurRadius)

/** App-specific modes for the two system surfaces do not inherit the manager's switches. */
internal fun GlassConfig.materialDefaultsFor(packageName: String): GlassConfig {
    if (!GlassMaterialMode.usesIndependentSettings(packageName)) return this
    val independent = GlassConfig()
    return copy(
        liquidGlassEnabled = independent.liquidGlassEnabled,
        solidBarEnabled = independent.solidBarEnabled,
        blurRadius = independent.blurRadius,
        systemUiExtraBlurRadius = independent.systemUiExtraBlurRadius,
    )
}

/** The registry resolves package aliases to the same navigation adapter key. */
internal fun supportsBottomEdgeBlur(adapterKey: String?): Boolean = when (adapterKey) {
    null, "douyin", "tiktok", "hongguo" -> false
    else -> true
}
