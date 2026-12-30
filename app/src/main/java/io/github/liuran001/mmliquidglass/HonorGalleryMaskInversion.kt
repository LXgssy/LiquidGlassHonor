package io.github.liuran001.mmliquidglass

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region

/**
 * Port of the official Honor Gallery bottom-bar colour inversion.
 *
 * Source classes (com.hihonor.photos):
 *  - com.hihonor.uikit.hwbottomnavigationview.widget.HnMaskImageView
 *  - com.hihonor.uikit.hwbottomnavigationview.widget.HnMaskTextView
 *  - com.hihonor.uikit.hwbottomnavigationview.widget.indicator.IndicatorInteractionCoordinator
 *
 * Gallery draws the navigation artwork twice:
 *   1. the default artwork outside the transformed follow-indicator path (clip DIFFERENCE)
 *   2. the active/selected artwork inside that path
 * The mask path itself is the follow-indicator pill transformed into the target's
 * coordinate space and intersected with the target bounds. This replaces the
 * module's previous SrcAtop / selected-index tinting implementation.
 */
internal object HonorGalleryMaskInversion {
    fun pillPath(
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        radius: Float = minOf(width, height) * 0.5f,
        scaleX: Float = 1f,
        scaleY: Float = 1f,
    ): Path {
        val path = Path()
        path.addRoundRect(
            RectF(
                centerX - width * 0.5f,
                centerY - height * 0.5f,
                centerX + width * 0.5f,
                centerY + height * 0.5f,
            ),
            radius,
            radius,
            Path.Direction.CW,
        )
        if (scaleX != 1f || scaleY != 1f) {
            val matrix = Matrix()
            matrix.setScale(scaleX, scaleY, centerX, centerY)
            path.transform(matrix)
        }
        return path
    }

    fun overlayPath(indicatorPath: Path, targetRect: RectF): Path? {
        val target = Path().apply { addRect(targetRect, Path.Direction.CW) }
        val result = Path()
        if (!result.op(indicatorPath, target, Path.Op.INTERSECT) || result.isEmpty) return null
        return result
    }

    fun drawMasked(
        canvas: Canvas,
        maskPath: Path?,
        drawDefault: () -> Unit,
        drawActive: () -> Unit,
    ) {
        if (maskPath == null || maskPath.isEmpty) {
            drawDefault()
            return
        }
        // HnMaskImageView / HnMaskTextView: default artwork outside the indicator path.
        val outside = canvas.save()
        canvas.clipPath(maskPath, Region.Op.DIFFERENCE)
        drawDefault()
        canvas.restoreToCount(outside)

        // Active artwork inside the indicator path.
        val inside = canvas.save()
        canvas.clipPath(maskPath)
        drawActive()
        canvas.restoreToCount(inside)
    }
}