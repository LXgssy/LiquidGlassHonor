package io.github.liuran001.mmliquidglass

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max

/**
 * 顶部渐进模糊（参考 SukiSU Nova / Haze 的 ProgressiveBlur 效果）。
 *
 * 思路与 Haze 一致：把页面内容层做一次高斯模糊，再用自上而下的透明度渐变
 * 叠回清晰页面之上——顶部完全不透明（只有模糊画面），越往下越透明，
 * 直到导航栏下缘恢复为清晰内容，形成“往下渐隐”的模糊带。
 */
@Composable
internal fun rememberProgressiveTopBlurEffect(blurRadius: Dp = 40.dp): BlurEffect? {
    val density = LocalDensity.current
    return remember(blurRadius, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                // Haze 的渐进模糊最强档约为 blurRadius * 0.45 像素（sigma），
                // RenderEffect 的 radius 与 sigma 之间换算系数为 0.57735。
                val sigma = with(density) { blurRadius.toPx() } * 0.45f
                val renderRadius = (sigma / 0.57735f).coerceAtLeast(0f)
                BlurEffect(renderRadius, renderRadius, TileMode.Clamp)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }
}

/**
 * 在顶部栏的绘制阶段，把 [backdropLayer]（页面内容层）模糊后按竖向渐变叠到顶部。
 * 只在页面发生滚动（[progress] > 0）时绘制。
 */
internal fun DrawScope.drawTopBarProgressiveBlur(
    backdropLayer: GraphicsLayer,
    blurLayer: GraphicsLayer,
    backdropSize: IntSize,
    bandHeightPx: Float,
    progress: Float,
    effect: BlurEffect?,
) {
    if (effect == null || progress <= 0.01f) return
    if (backdropSize.width <= 0 || backdropSize.height <= 0 || bandHeightPx <= 0f) return

    val bandPx = ceil(bandHeightPx).toInt().coerceAtMost(backdropSize.height)
    if (bandPx <= 0) return
    val w = backdropSize.width.toFloat()
    val h = bandPx.toFloat()

    // 只录制页面顶部的一条区域，避免整屏离屏模糊带来的开销。
    blurLayer.renderEffect = effect
    blurLayer.record(
        density = this,
        layoutDirection = layoutDirection,
        size = IntSize(backdropSize.width, bandPx),
    ) {
        drawLayer(backdropLayer)
    }

    val p = progress.coerceIn(0f, 1f)
    // 顶部到标题栏中部保持接近全强度模糊，只在下方约三分之一处平滑淡出到清晰，
    // 这样滚动到标题栏后面的文字会被充分糊掉，不会和居中的标题叠在一起影响可读性。
    val brush = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to Color.Black.copy(alpha = p),
            0.78f to Color.Black.copy(alpha = p * 0.98f),
            0.90f to Color.Black.copy(alpha = p * 0.62f),
            0.97f to Color.Black.copy(alpha = p * 0.22f),
            1f to Color.Transparent,
        ),
        startY = 0f,
        endY = h,
    )

    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(0f, 0f, w, h), Paint())
    drawLayer(blurLayer)
    drawRect(brush = brush, blendMode = BlendMode.DstIn)
    canvas.restore()
}

/** 计算顶部模糊带的高度（像素）：状态栏 + 折叠后的标题栏高度。 */
internal fun computeTopBlurBandHeightPx(statusBarHeightPx: Float, collapsedBarHeightPx: Float): Float =
    max(0f, statusBarHeightPx + collapsedBarHeightPx)