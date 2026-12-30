package io.github.liuran001.mmliquidglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import com.themekit.honorglass.HonorGlassEngine
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * QQ AIO page controls rebuilt with the component library's Honor liquid glass.
 *
 * Only three native controls are replaced:
 *  - top-left back (Honor standalone button)
 *  - top-right more (Honor standalone button)
 *  - message input bar (Honor search-input glass material + search animator)
 *
 * The shortcut/function row below the input (PanelIconLinearLayout) is intentionally left
 * completely untouched, as is the rest of QQ's own UI.
 */
object QQHonorChat {
    private const val WATCHER_TAG = 0x7f5a0012
    private const val ROOT_CLASS = "com.tencent.qqnt.aio.widget.AIOGestureLayout"
    private const val INPUT_ID_NAME = "input"
    private const val BUTTON_SIZE_DP = 48f
    private const val ICON_SIZE_DP = 22f
    private const val INPUT_SIDE_DP = 8f
    private const val INPUT_GAP_DP = 2.5f

    private val windows = WeakHashMap<View, Watcher>()
    private val touchRoots = WeakHashMap<View, Watcher>()
    private var touchClass: Class<*>? = null

    @JvmStatic
    fun watch(decor: View) {
        if (!GlassConfig.floatingChat) {
            windows[decor]?.let {
                it.dispose()
                windows.remove(decor)
            }
            return
        }
        val watcher = windows[decor] ?: Watcher(decor).also { windows[decor] = it }
        watcher.dirty = true
    }

    @JvmStatic
    fun refresh(enable: Boolean) {
        if (!enable) {
            windows.keys.toList().forEach { decor ->
                windows.remove(decor)?.dispose()
            }
            touchRoots.clear()
            return
        }
        windows.keys.toList().forEach { decor -> if (decor != null) watch(decor) }
    }

    private class Watcher(private val decor: View) :
        ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnGlobalLayoutListener,
        View.OnAttachStateChangeListener {

        private val tree = object : QQChatLayout.Tree<View> {
            override fun type(v: View): String = v.javaClass.name
            override fun id(v: View): String {
                if (v.id == View.NO_ID) return ""
                return try {
                    v.resources.getResourceEntryName(v.id)
                } catch (_: Throwable) {
                    ""
                }
            }
            override fun visible(v: View): Boolean = v.visibility == View.VISIBLE
            override fun alignedEnd(v: View): Boolean {
                val params = v.layoutParams as? RelativeLayout.LayoutParams ?: return false
                val side = if (v.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                    RelativeLayout.ALIGN_PARENT_LEFT else RelativeLayout.ALIGN_PARENT_RIGHT
                return params.getRule(RelativeLayout.ALIGN_PARENT_END) != 0 ||
                    params.getRule(side) != 0
            }
            override fun wallpaper(v: View): Boolean =
                "com.tencent.mobileqq.vas.nt.AIOBackgroundContainer" == type(v)
            override fun count(v: View): Int = if (v is ViewGroup) v.childCount else 0
            override fun child(v: View, i: Int): View = (v as ViewGroup).getChildAt(i)
        }

        private val views = QQChatLayout<View>(tree)
        private val density = decor.resources.displayMetrics.density
        private val inputId = decor.resources.getIdentifier(INPUT_ID_NAME, "id", HostApp.QQ.pkg)
        internal var dirty = true
        private var root: View? = null
        private var boundKey: List<View?>? = null
        private val controls = ArrayList<Control>()
        private var input: HonorInput? = null
        private var headerGlass: QQChatGlass? = null
        private var headerShadows: QQChatShadows? = null
        private var headerOriginalBackground: Drawable? = null
        private var sendButton: QQSendButton? = null
        private var inputAction: QQInputAction? = null
        private var forwarding = false

        init {
            decor.setTag(WATCHER_TAG, this)
            decor.addOnAttachStateChangeListener(this)
            decor.viewTreeObserver.addOnPreDrawListener(this)
            decor.viewTreeObserver.addOnGlobalLayoutListener(this)
        }

        override fun onGlobalLayout() {
            dirty = true
        }

        override fun onViewAttachedToWindow(v: View) {}
        override fun onViewDetachedFromWindow(v: View) {
            dispose()
        }

        override fun onPreDraw(): Boolean {
            try {
                if (!GlassConfig.floatingChat) {
                    dispose()
                    return true
                }
                val currentRoot = root
                if (dirty || currentRoot == null || !currentRoot.isAttachedToWindow || !currentRoot.isShown) {
                    dirty = false
                    val found = findChat()
                    if (found !== root) {
                        restore()
                        root = found
                        boundKey = null
                    }
                    if (found != null) bind(found)
                }
                if (input != null || headerGlass != null || controls.isNotEmpty()) updateGeometry()
            } catch (t: Throwable) {
                LiquidGlassModule.logErr("QQ honor chat layout skipped", t)
            }
            return true
        }

        private fun findChat(): View? {
            val existing = root
            if (existing != null && existing.isAttachedToWindow && existing.isShown) return existing
            val input = if (inputId != 0) decor.findViewById<View>(inputId) else null
            if (input != null && input.isShown && QQChatLayout.EDIT == input.javaClass.name) {
                var v: View? = input
                while (v != null) {
                    if (ROOT_CLASS == v.javaClass.name) return v
                    v = v.parent as? View
                }
            }
            return findDeep(decor)
        }

        private fun findDeep(v: View): View? {
            if (v.visibility != View.VISIBLE) return null
            if (ROOT_CLASS == v.javaClass.name && v.width > 0 && v.height > 0) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    val found = findDeep(v.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }

        private fun bind(current: View) {
            if (!views.locate(current)) return
            val row = views.row ?: return
            if (row.width <= 0 || row.height <= 0) return
            val key = listOf(views.title, views.back, views.menu, views.row, views.editor, views.send)
            if (current === root && key == boundKey) return
            restore()
            boundKey = key
            val title = views.title
            if (title is ViewGroup && views.back is TextView && views.menu != null) {
                try {
                    val shadows = if (Build.VERSION.SDK_INT >= 31) QQChatShadows.bind(views) else null
                    headerShadows = shadows
                    val glass = QQChatGlass(title, views, shadows)
                    headerGlass = glass
                    headerOriginalBackground = title.background
                    ViewGeom.replaceBackground(title, glass)
                    glass.update(isDark())
                } catch (t: Throwable) {
                    LiquidGlassModule.logErr("QQ honor header legacy fallback", t)
                }
            }
            input = HonorInput(this, row as ViewGroup, views.editor).also { it.attach() }
            sendButton = views.send?.let { QQSendButton(it, row) }
            inputAction = sendButton?.let {
                QQInputAction(row as ViewGroup, it,
                    decor.resources.getIdentifier("kc", "id", HostApp.QQ.pkg))
            }
            observeTouch(current)
            LiquidGlassModule.log(4, "QQ honor chat bound: back=" + (views.back != null) +
                " menu=" + (views.menu != null) + " input=true toolsUntouched=" + (views.tools != null))
        }

        private fun isUsable(v: View): Boolean =
            v.isShown && v.width > 0 && v.height > 0 && v.visibility == View.VISIBLE

        private fun observeTouch(current: View) {
            touchRoots[current] = this
            val type = current.javaClass
            if (type == touchClass) return
            try {
                val dispatch = type.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
                if (dispatch.returnType != Boolean::class.javaPrimitiveType) return
                LiquidGlassModule.hookBefore(dispatch) { chain ->
                    val owner = chain.thisObject as? View ?: return@hookBefore
                    val watcher = touchRoots[owner] ?: return@hookBefore
                    val event = chain.getArg(0) as? MotionEvent ?: return@hookBefore
                    watcher.forwardInputTouch(owner, event)
                }
                touchClass = type
                LiquidGlassModule.log(4, "QQ honor chat touch observer installed")
            } catch (t: Throwable) {
                LiquidGlassModule.logErr("QQ honor chat touch observer unavailable", t)
            }
        }

        private fun forwardInputTouch(owner: View, event: MotionEvent) {
            headerGlass?.touch(event)
            val target = input?.glass ?: run {
                forwarding = false
                return
            }
            if (!target.isAttachedToWindow || target.parent == null) return
            val rootLoc = IntArray(2)
            val glassLoc = IntArray(2)
            owner.getLocationInWindow(rootLoc)
            target.getLocationInWindow(glassLoc)
            val action = event.actionMasked
            val rawIndex = event.actionIndex
            val localX = rootLoc[0] + event.getX(rawIndex) - glassLoc[0]
            val localY = rootLoc[1] + event.getY(rawIndex) - glassLoc[1]
            if (action == MotionEvent.ACTION_DOWN) {
                forwarding = localX >= 0f && localY >= 0f &&
                    localX <= target.width && localY <= target.height
            }
            if (!forwarding) return
            if (event.pointerCount > 1) {
                sendTouch(target, event.downTime, event.eventTime, MotionEvent.ACTION_CANCEL, localX, localY)
                forwarding = false
                return
            }
            sendTouch(target, event.downTime, event.eventTime, action, localX, localY)
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) forwarding = false
        }

        private fun sendTouch(target: View, downTime: Long, eventTime: Long, action: Int, x: Float, y: Float) {
            val copy = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
            try {
                target.dispatchTouchEvent(copy)
            } catch (_: Throwable) {
            } finally {
                copy.recycle()
            }
        }

        fun isDark(): Boolean {
            val ink = (views.editor as? EditText)?.currentTextColor ?: 0
            return if (Color.alpha(ink) == 0) {
                GlassDialog.night(decor.context)
            } else {
                Color.luminance(ink) > 0.5f
            }
        }

        private fun updateGeometry() {
            controls.forEach { it.update() }
            headerGlass?.update(isDark())
            headerShadows?.update()
            input?.refreshGeometry()
            input?.followSend(sendButton)
            input?.followAction(inputAction)
        }

        private fun restore() {
            controls.forEach { it.detach() }
            controls.clear()
            headerGlass?.let { glass ->
                glass.restore()
                val title = views.title
                if (title != null && title.background === glass) {
                    ViewGeom.replaceBackground(title, headerOriginalBackground)
                }
            }
            headerGlass = null
            headerShadows?.detach()
            headerShadows = null
            headerOriginalBackground = null
            inputAction?.restore()
            inputAction = null
            sendButton?.restore()
            sendButton = null
            input?.detach()
            input = null
            boundKey = null
            forwarding = false
        }

        fun dispose() {
            restore()
            decor.setTag(WATCHER_TAG, null)
            decor.removeOnAttachStateChangeListener(this)
            val observer = decor.viewTreeObserver
            if (observer.isAlive) {
                observer.removeOnGlobalLayoutListener(this)
                observer.removeOnPreDrawListener(this)
            }
            touchRoots.entries.removeAll { it.value === this }
            root = null
            windows.remove(decor)
        }
    }

    private abstract class Control(protected val watcher: Watcher) {
        abstract fun update()
        abstract fun detach()
    }

    private class BackControl(
        watcher: Watcher,
        private val title: ViewGroup,
        private val overlay: ViewGroup,
        private val anchor: View,
        private val isBack: Boolean,
    ) : Control(watcher) {
        private val context: Context = overlay.context
        private val sizePx = (BUTTON_SIZE_DP * context.resources.displayMetrics.density).toInt()
        private val radiusPx = sizePx * 0.5f
        private val engine = HonorGlassEngine.get(context)
        private val wrapper = FrameLayout(context)
        private val glass: View
        private val icon = ImageView(context)
        private val originalAlpha = anchor.alpha
        private var applied = false
        private var logged = false

        init {
            glass = engine.createLayout(radiusPx) ?: FrameLayout(context)
            val fallback = circleDrawable(Color.argb(205, 255, 255, 255), Color.argb(180, 255, 255, 255))
            glass.background = fallback
            glass.isClickable = true
            glass.contentDescription = anchor.contentDescription ?: if (isBack) "返回" else "更多"
            glass.setOnClickListener {
                if (!anchor.performClick()) dispatchClick(anchor)
            }
            wrapper.clipChildren = false
            wrapper.clipToPadding = false
            wrapper.addView(glass, FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER))
            val iconSize = (ICON_SIZE_DP * context.resources.displayMetrics.density).toInt()
            icon.scaleType = ImageView.ScaleType.FIT_CENTER
            captureIcon(anchor)?.let { icon.setImageBitmap(it) }
            wrapper.addView(icon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
            overlay.addView(wrapper, FrameLayout.LayoutParams(sizePx, sizePx))
            anchor.alpha = 0f
            glass.post {
                if (!glass.isAttachedToWindow) return@post
                val ok = try {
                    engine.apply(
                        glass, HonorGlassEngine.MODE_LIQUID, radiusPx,
                        interactive = true, followMaterial = false, selectedMaterial = false,
                        skipRenderLayer = false, buttonAnimator = true, searchAnimator = false,
                        useDefaultRepo = false, scene = "AUTO",
                    )
                } catch (_: Throwable) {
                    false
                }
                if (!ok) glass.background = fallback
                applied = true
                relaxClip(glass)
            }
            update()
        }

        override fun update() {
            if (anchor.visibility != View.VISIBLE || anchor.width <= 0 || anchor.height <= 0) {
                wrapper.visibility = View.GONE
                return
            }
            wrapper.visibility = View.VISIBLE
            val a = IntArray(2)
            val t = IntArray(2)
            anchor.getLocationInWindow(a)
            overlay.getLocationInWindow(t)
            val cx = a[0] - t[0] + anchor.width * 0.5f
            val cy = a[1] - t[1] + anchor.height * 0.5f
            wrapper.translationX = cx - sizePx * 0.5f
            wrapper.translationY = cy - sizePx * 0.5f
            if (!logged) {
                logged = true
                LiquidGlassModule.log(4, "QQ honor button update $isBack attached=" + (wrapper.parent != null) +
                    " vis=" + wrapper.visibility + " title=" + title.javaClass.simpleName +
                    " anchor=" + anchor.left + "," + anchor.top + " size=" + anchor.width + "x" + anchor.height +
                    " cx=" + cx + " cy=" + cy + " tx=" + wrapper.translationX + " ty=" + wrapper.translationY +
                    " glass=" + glass.width + "x" + glass.height + " icon=" + (icon.drawable != null))
            }
            if (applied) {
                icon.scaleX = glass.scaleX
                icon.scaleY = glass.scaleY
                icon.translationX = glass.translationX
                icon.translationY = glass.translationY
            }
        }

        override fun detach() {
            if (anchor.alpha == 0f) anchor.alpha = originalAlpha
            (wrapper.parent as? ViewGroup)?.removeView(wrapper)
        }
    }

    private class HonorInput(
        watcher: Watcher,
        private val row: ViewGroup,
        private val editor: View?,
    ) : Control(watcher) {
        private val context: Context = row.context
        private val engine = HonorGlassEngine.get(context)
        private val density = context.resources.displayMetrics.density
        private val sidePx = (INPUT_SIDE_DP * density).toInt()
        private val gapPx = (INPUT_GAP_DP * density).toInt()
        private val rowBackground = row.background
        private val editorBackground = editor?.background
        private val rowClipChildren = row.clipChildren
        private val rowClipToPadding = row.clipToPadding
        private var fallback: GradientDrawable? = null
        private var fallbackDark = watcher.isDark()
        private var nativeApplied = false
        private var lastRadius = -1f
        internal val glass: View
        internal val frame: FrameLayout
        private var host: TouchThroughHost? = null
        private var added = false

        init {
            val h = max(1, row.height - gapPx * 2)
            val w = max(1, row.width - sidePx * 2)
            val radius = h * 0.5f
            glass = engine.createLayout(radius) ?: FrameLayout(context)
            fallback = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(fallbackFill(fallbackDark))
                setStroke(strokeWidth(), fallbackStroke(fallbackDark))
            }
            glass.background = fallback
            glass.alpha = 1f
            frame = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
                addView(glass, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ))
            }
            val host0 = TouchThroughHost(context)
            host = host0
            host0.clipChildren = false
            host0.clipToPadding = false
            host0.addView(frame, FrameLayout.LayoutParams(w, h))
            // Keep the host behind the row's native children (text, send and action
            // buttons) so the glass refracts the page, never the text itself. The host
            // itself stays 1x1 so it can never take part in the row's measurement; only
            // the child frame follows the row bounds and grows upward with the editor.
            row.clipChildren = false
            row.clipToPadding = false
            row.addView(host0, 0, FrameLayout.LayoutParams(1, 1))
            added = true
            row.background = ColorDrawable(Color.TRANSPARENT)
            editor?.background = ColorDrawable(Color.TRANSPARENT)
            refreshGeometry()
            glass.postDelayed({
                if (!glass.isAttachedToWindow) return@postDelayed
                val applyRadius = max(1, row.height - gapPx * 2) * 0.5f
                val ok = try {
                    engine.apply(
                        glass, HonorGlassEngine.MODE_LIQUID, applyRadius,
                        interactive = true, followMaterial = false, selectedMaterial = false,
                        skipRenderLayer = false, buttonAnimator = false, searchAnimator = true,
                        useDefaultRepo = false, scene = "AUTO",
                    )
                } catch (_: Throwable) {
                    false
                }
                lastRadius = applyRadius
                fallback?.cornerRadius = applyRadius
                nativeApplied = ok
                if (!ok) glass.background = fallback
                LiquidGlassModule.log(4, "QQ honor input applied=$ok glass=" + glass.width + "x" + glass.height +
                    " host=" + host0.width + "x" + host0.height +
                    " row=" + row.javaClass.name + " " + row.width + "x" + row.height)
            }, 250)
        }

        fun attach() {
            if (added) return
        }

        fun refreshGeometry() {
            // A layout pass can change the row height (fold/IME inline states and
            // multi-line editor growth), so keep the floating glass frame in sync.
            if (!added) return
            if (host == null || row.width <= 0 || row.height <= 0) return
            val w = max(1, row.width - sidePx * 2)
            val h = max(1, row.height - gapPx * 2)
            val tx = (sidePx - row.paddingLeft).toFloat()
            val ty = (gapPx - row.paddingTop).toFloat()
            if (frame.translationX != tx) frame.translationX = tx
            if (frame.translationY != ty) frame.translationY = ty
            val lp = frame.layoutParams
            if (lp != null && (lp.width != w || lp.height != h)) {
                lp.width = w
                lp.height = h
                frame.layoutParams = lp
            }
            val radius = h * 0.5f
            fallback?.cornerRadius = radius
            if (kotlin.math.abs(radius - lastRadius) >= 0.5f) {
                lastRadius = radius
                engine.setCornerRadius(glass, radius, true)
                glass.invalidate()
            }
        }

        internal fun followSend(button: QQSendButton?) {
            if (!added || !glass.isAttachedToWindow || !frame.isAttachedToWindow) return
            button?.follow(glass, frame)
        }

        internal fun followAction(action: QQInputAction?) {
            if (!added || !glass.isAttachedToWindow || !frame.isAttachedToWindow) return
            action?.sync(glass, frame)
        }

        private fun strokeWidth(): Int = max(1, (0.75f * density).toInt())

        private fun fallbackFill(dark: Boolean): Int =
            if (dark) Color.argb(214, 28, 29, 32) else Color.argb(214, 255, 255, 255)

        private fun fallbackStroke(dark: Boolean): Int =
            if (dark) Color.argb(110, 255, 255, 255) else Color.argb(150, 255, 255, 255)

        /** Keep the pre-native placeholder in the conversation's tone so dark AIO does not flash white. */
        private fun updateFallbackTone(dark: Boolean) {
            val fb = fallback ?: return
            if (fallbackDark == dark) return
            fallbackDark = dark
            fb.setColor(fallbackFill(dark))
            fb.setStroke(strokeWidth(), fallbackStroke(dark))
            if (!nativeApplied) {
                glass.background = fb
                glass.invalidate()
            }
        }

        override fun update() {
            updateFallbackTone(watcher.isDark())
        }

        override fun detach() {
            if (row.background === ColorDrawable(Color.TRANSPARENT) || row.background === rowBackground) {
                row.background = rowBackground
            } else if (row.background is ColorDrawable && (row.background as ColorDrawable).color == Color.TRANSPARENT) {
                row.background = rowBackground
            }
            if (editor != null &&
                (editor.background === editorBackground ||
                    (editor.background is ColorDrawable && (editor.background as ColorDrawable).color == Color.TRANSPARENT))
            ) {
                editor.background = editorBackground
            }
            host?.let { h ->
                (h.parent as? ViewGroup)?.removeView(h)
                h.removeAllViews()
            }
            row.clipChildren = rowClipChildren
            row.clipToPadding = rowClipToPadding
            host = null
            added = false
        }
    }

    private class TouchThroughHost(context: Context) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean = false
    }

    private fun relaxClip(view: View) {
        var parent: ViewParent? = view.parent
        var depth = 0
        while (parent is ViewGroup && depth < 6) {
            parent.clipChildren = false
            parent.clipToPadding = false
            parent = parent.parent
            depth++
        }
    }

    private fun circleDrawable(fill: Int, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            setStroke(2, stroke)
        }

    private fun captureIcon(view: View): Bitmap? {
        if (view.width <= 0 || view.height <= 0) return null
        return try {
            val source = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(source)
            view.draw(canvas)
            trimTransparent(source)
        } catch (_: Throwable) {
            null
        }
    }

    private fun trimTransparent(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        var left = w
        var top = h
        var right = -1
        var bottom = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if ((pixels[y * w + x] ushr 24) > 8) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return source
        val out = Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
        if (out !== source) source.recycle()
        return out
    }

    private fun dispatchClick(view: View) {
        val x = view.width * 0.5f
        val y = view.height * 0.5f
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 30, MotionEvent.ACTION_UP, x, y, 0)
        try {
            view.dispatchTouchEvent(down)
            view.dispatchTouchEvent(up)
        } catch (_: Throwable) {
        } finally {
            down.recycle()
            up.recycle()
        }
    }
}