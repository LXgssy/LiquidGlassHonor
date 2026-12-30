package io.github.offlineglass.hook.glasmio

import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.RenderNode
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import io.github.offlineglass.hook.adapters.AdapterBarLayout
import io.github.offlineglass.hook.adapters.NavigationColors

internal interface GlasmioCustomItem {
    @Composable fun Content(selected: Boolean)
}

internal val LocalNavigationPalette = compositionLocalOf<NavigationColors?> { null }

internal class GlasmioPanel(
    private val owner: ViewGroup,
    var dark: Boolean,
    drawScene: (Canvas) -> Unit = {},
    private val onTabSelected: (Int) -> Unit = {},
    private val onIconCenter: ((Int, Float, Float) -> Unit)? = null,
    val labelInlineActions: Boolean = false,
    initialContour: Shape? = null,
) {
    var pageTint: Float = 1f
    var restingTint: Color = Color.White
    var normalTint: Color? = null
    var accentColor: Int = 0

    fun restoreNavigation() {}
    fun invalidateArtwork() {}
    fun sceneReady(live: Boolean, signature: Long, changed: Boolean, retained: Boolean = false) {}
    fun refreshTexture() {}
    fun setTheme(value: Boolean) { dark = value }
    fun button(bounds: RectF? = null, cornerRadiusPx: Float? = null,
               smoothing: Float = 0f, contour: Shape? = null) {}
    fun button() = button(null, null, 0f, null)
    fun channel(center: Float, width: Float, press: Float) {}
    fun navigation(layout: AdapterBarLayout?, sourceLayout: AdapterBarLayout?, indices: List<Int>,
                   actions: Set<Int>, selected: Int, labels: List<String>, accent: Int, iconOnly: Boolean,
                   actionColor: Int?, opacity: Float, palette: NavigationColors?,
                   artworkInHostCoordinates: Boolean) {}
    fun prepareMaterial() {}
    fun gesture(event: MotionEvent): Boolean = false
    fun record(key: Any?, press: Float, draw: (Canvas, RenderNode?) -> Unit) {}
    fun drawMaterial(canvas: Canvas) {}
    fun drawMaterial(canvas: Canvas, chrome: Any?) {}
    fun dispose() {}
}
