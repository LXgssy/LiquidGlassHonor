package io.github.offlineglass.hook.glasmio

import android.graphics.Canvas
import android.view.View
import io.github.offlineglass.hook.GlassHostLayout

/** Stub kept for the merged Douyin-only host; glasmio rendering is not included. */
internal class BottomEdgeBlur(private val host: GlassHostLayout) : View(host.context) {
    fun dispose() {}
    override fun draw(canvas: Canvas) {}
}
