package io.github.liuran001.mmliquidglass

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.themekit.honorglass.HonorGlassBottomBar
import com.themekit.honorglass.HonorGlassBottomBarItem
import com.themekit.honorglass.HonorGlassEngine
import com.themekit.honorglass.HonorGlassTheme
import com.themekit.honorglass.HonorGlassTokens
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import java.util.WeakHashMap

private val AmapHonorBarTokens = HonorGlassTokens(
    barHeight = 60.dp,
    itemHeight = 52.dp,
    bottomBarPadding = 4.dp,
    bottomBarItemMarginOffset = 2.dp,
    baseCornerRadius = 30.dp,
    indicatorCornerRadius = 26.dp,
)

private const val AMAP_PACKAGE = "com.autonavi.minimap"
private val AMAP_DEFAULT_LABELS = listOf("首页", "探索", "长按说话", "打车", "我的")
private val AMAP_DEFAULT_ACCENT = 0xFF2878FF.toInt()

/**
 * 高德地图 keeps its five-tab home navigation as a native LinearLayout inside
 * SplashActivity. Each item is a RelativeLayout (tab_bar_item_parent) containing
 * tab_img and tab_name_v2; the selected item gets a visible child under tab_bg_layer.
 * We mirror those cells into HonorGlassBottomBar while proxying clicks to the cells.
 */
object AmapHonorBar {
    internal val controllers = WeakHashMap<View, AmapBarController>()
    private val pendingDecors = WeakHashMap<View, Boolean>()
    private val watchers = WeakHashMap<View, ViewTreeObserver.OnGlobalLayoutListener>()

    @JvmStatic
    fun install(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val decor = activity.window?.decorView ?: return
        val existing = controllers[decor]
        if (existing != null && existing.isAttached()) {
            existing.syncNow()
            return
        }
        ensureLayoutWatcher(activity, decor)
        if (pendingDecors[decor] == true) return
        pendingDecors[decor] = true
        val runnable = object : Runnable {
            private var attempts = 0
            override fun run() {
                if (activity.isFinishing || activity.isDestroyed) {
                    pendingDecors.remove(decor)
                    return
                }
                if (tryAttach(activity)) {
                    pendingDecors.remove(decor)
                    return
                }
                if (++attempts >= 40) {
                    pendingDecors.remove(decor)
                    return
                }
                decor.postDelayed(this, 150L)
            }
        }
        decor.post(runnable)
    }

    private fun ensureLayoutWatcher(activity: Activity, decor: View) {
        if (watchers.containsKey(decor)) return
        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (activity.isFinishing || activity.isDestroyed) return
                val current = controllers[decor]
                if (current != null && current.isAttached()) {
                    current.syncNow()
                    return
                }
                if (tryAttach(activity)) {
                    removeWatcher(decor, this)
                }
            }
        }
        watchers[decor] = listener
        decor.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    private fun removeWatcher(decor: View, listener: ViewTreeObserver.OnGlobalLayoutListener) {
        watchers.remove(decor)
        runCatching { decor.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }

    private fun tryAttach(activity: Activity): Boolean {
        val decor = activity.window?.decorView ?: return false
        controllers[decor]?.let { if (it.isAttached()) return true }
        val row = findTabRow(decor) ?: return false
        val controller = AmapBarController(activity, decor, row)
        if (!controller.attach()) return false
        controllers[decor] = controller
        watchers.remove(decor)?.let { l ->
            runCatching { decor.viewTreeObserver.removeOnGlobalLayoutListener(l) }
        }
        LiquidGlassModule.log(4, "Amap honor bar attached row=${row.javaClass.name}")
        return true
    }

    private fun findTabRow(root: View): ViewGroup? {
        val id = root.resources.getIdentifier("tab_bar_item_parent", "id", AMAP_PACKAGE)
        if (id == View.NO_ID) return null
        val cells = ArrayList<View>()
        collectCells(root, id, cells)
        if (cells.size < 3) return null
        var parent = cells[0].parent
        while (parent is ViewGroup) {
            var count = 0
            for (i in 0 until parent.childCount) {
                if (parent.getChildAt(i).id == id) count++
            }
            if (count >= 3) return parent
            parent = parent.parent as? ViewGroup
        }
        return null
    }

    private fun collectCells(view: View, id: Int, out: MutableList<View>) {
        if (view.id == id) out.add(view)
        if (out.size >= 8) return
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) collectCells(view.getChildAt(i), id, out)
        }
    }

    internal fun defaultLabel(index: Int): String = AMAP_DEFAULT_LABELS.getOrElse(index) { "" }

    internal fun captureIcon(icon: ImageView): ImageBitmap? {
        if (icon.width <= 0 || icon.height <= 0) return null
        return try {
            val out = Bitmap.createBitmap(icon.width, icon.height, Bitmap.Config.ARGB_8888)
            icon.draw(Canvas(out))
            out.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }
}

internal class AmapBarController(
    private val activity: Activity,
    private val decor: View,
    private val row: ViewGroup,
) {
    private val host: ViewGroup = findHost(row)
    internal lateinit var view: ComposeView
    var selected by mutableStateOf(0)
        private set
    var dark by mutableStateOf(false)
        private set
    var accent by mutableStateOf(Color(AMAP_DEFAULT_ACCENT))
        private set
    var tabs by mutableStateOf<List<HonorTabIcons>>(emptyList())
        private set

    private var preDraw: ViewTreeObserver.OnPreDrawListener? = null
    private var lastSyncAt = 0L
    private var lastAccent = 0
    private var lastDark: Boolean? = null
    private var firstCaptureDone = false

    fun isAttached(): Boolean = ::view.isInitialized && view.parent === host && row.parent != null

    fun attach(): Boolean {
        if (row.parent == null) return false
        val owner = HonorComposeOwner()
        val windowDecor = activity.window?.decorView
        if (windowDecor != null) attachComposeOwners(windowDecor, owner)
        val self = this
        val pad = (12f * row.resources.displayMetrics.density).toInt()
        val compose = ComposeView(moduleResourcesContext(host.context)).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            attachComposeOwners(this, owner)
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
            setContent {
                val d = dark
                val scheme = remember(d) {
                    ThemeController(if (d) ColorSchemeMode.Dark else ColorSchemeMode.Light, isDark = d)
                }
                MiuixTheme(controller = scheme) {
                    HonorGlassTheme(tokens = AmapHonorBarTokens) { self.Content() }
                }
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { cleanup() }
            })
        }
        view = compose
        row.alpha = 0f
        if (host is FrameLayout) {
            val params = FrameLayout.LayoutParams(
                row.width + pad * 2,
                row.height + pad * 2,
                Gravity.TOP or Gravity.START,
            )
            host.addView(compose, params)
        } else {
            host.addView(compose)
        }
        runCatching { host.clipChildren = false }
        updateBounds()
        val listener = ViewTreeObserver.OnPreDrawListener {
            val now = SystemClock.uptimeMillis()
            if (now - lastSyncAt >= 100L) {
                lastSyncAt = now
                syncNow()
            }
            true
        }
        preDraw = listener
        decor.viewTreeObserver.addOnPreDrawListener(listener)
        compose.post { syncNow() }
        return true
    }

    private fun updateBounds() {
        if (host !is FrameLayout || !::view.isInitialized) return
        val rowLoc = IntArray(2)
        val hostLoc = IntArray(2)
        row.getLocationInWindow(rowLoc)
        host.getLocationInWindow(hostLoc)
        val pad = (12f * host.resources.displayMetrics.density).toInt()
        val left = (rowLoc[0] - hostLoc[0] - pad).coerceAtLeast(0)
        val top = rowLoc[1] - hostLoc[1] - pad
        val width = row.width + pad * 2
        val height = row.height + pad * 2
        if (width <= 0 || height <= 0) return
        val lp = view.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width != width || lp.height != height || lp.leftMargin != left || lp.topMargin != top) {
            lp.width = width
            lp.height = height
            lp.leftMargin = left
            lp.topMargin = top
            lp.gravity = Gravity.TOP or Gravity.START
            view.layoutParams = lp
        }
    }

    fun syncNow() {
        if (!isAttached()) return
        updateBounds()
        if (row.alpha != 0f) row.alpha = 0f
        val visible = row.visibility == View.VISIBLE && row.isShown && row.width > 0
        val targetVis = if (visible) View.VISIBLE else View.GONE
        if (view.visibility != targetVis) view.visibility = targetVis
        if (!visible) return

        val cells = visibleCells()
        if (cells.size < 3) return
        detectSelection(cells)?.let { s ->
            if (s.selected != selected) selected = s.selected
            if (s.accent != lastAccent) {
                lastAccent = s.accent
                accent = Color(s.accent)
            }
            if (s.dark != lastDark) {
                lastDark = s.dark
                dark = s.dark
            }
        }
        val needCapture = !firstCaptureDone || tabs.size != cells.size || tabs.any { it.normal == null }
        if (needCapture) {
            val captured = captureTabs(cells)
            if (captured.isNotEmpty() && (captured.any { it.normal != null } || tabs.isEmpty())) {
                tabs = captured
                firstCaptureDone = captured.all { it.normal != null }
            }
        }
    }

    private fun visibleCells(): List<ViewGroup> {
        val id = row.resources.getIdentifier("tab_bar_item_parent", "id", AMAP_PACKAGE)
        val out = ArrayList<ViewGroup>()
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i)
            if (child.visibility != View.VISIBLE || child !is ViewGroup) continue
            if (id != View.NO_ID && child.id != id) continue
            out.add(child)
        }
        return out
    }

    private data class Selection(val selected: Int, val accent: Int, val dark: Boolean)

    private fun detectSelection(cells: List<ViewGroup>): Selection? {
        val colors = ArrayList<Int>(cells.size)
        for (cell in cells) {
            val tv = findLabel(cell)
            colors.add(tv?.currentTextColor ?: 0xFF474747.toInt())
        }
        var bgSelected = -1
        val bgId = row.resources.getIdentifier("tab_bg_layer", "id", AMAP_PACKAGE)
        if (bgId != View.NO_ID) {
            for (i in cells.indices) {
                val bg = findFirstById(cells[i], bgId)
                if (hasVisibleChild(bg)) {
                    bgSelected = i
                    break
                }
            }
        }
        var bestIdx = -1
        var bestSat = 0f
        val hsv = FloatArray(3)
        for (i in colors.indices) {
            AndroidColor.colorToHSV(colors[i], hsv)
            if (hsv[1] > bestSat) {
                bestSat = hsv[1]
                bestIdx = i
            }
        }
        val idx = when {
            bgSelected >= 0 -> bgSelected
            bestIdx >= 0 && bestSat >= 0.15f -> bestIdx
            else -> -1
        }
        if (idx < 0) return null
        val accent = if (bestIdx == idx && bestSat >= 0.15f) colors[idx] else AMAP_DEFAULT_ACCENT
        val other = colors.indices.firstOrNull { it != idx }?.let { colors[it] } ?: accent
        val lum = (0.299f * AndroidColor.red(other) + 0.587f * AndroidColor.green(other) + 0.114f * AndroidColor.blue(other)) / 255f
        return Selection(idx, accent, lum > 0.55f)
    }

    private fun hasVisibleChild(view: View?): Boolean {
        if (view == null || view.visibility != View.VISIBLE || view.alpha <= 0.01f) return false
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child.visibility == View.VISIBLE && child.alpha > 0.01f &&
                    child.width > 0 && child.height > 0) return true
            }
        }
        return false
    }

    private fun findLabel(cell: ViewGroup): TextView? {
        val id = cell.resources.getIdentifier("tab_name_v2", "id", AMAP_PACKAGE)
        if (id != View.NO_ID) {
            findFirstById(cell, id)?.let { if (it is TextView) return it }
        }
        var found: TextView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is TextView && v.text?.isNotBlank() == true) { found = v; return }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(cell)
        return found
    }

    private fun findIcon(cell: ViewGroup): ImageView? {
        val id = cell.resources.getIdentifier("tab_img", "id", AMAP_PACKAGE)
        if (id != View.NO_ID) {
            findFirstById(cell, id)?.let { if (it is ImageView) return it }
        }
        var found: ImageView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is ImageView && v.visibility == View.VISIBLE && v.drawable != null) { found = v; return }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(cell)
        return found
    }

    private fun findFirstById(view: View, id: Int): View? {
        if (view.id == id) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findFirstById(view.getChildAt(i), id)?.let { return it }
        }
        return null
    }

    private fun captureTabs(cells: List<ViewGroup>): List<HonorTabIcons> {
        val out = ArrayList<HonorTabIcons>(cells.size)
        for (i in 0 until cells.size.coerceAtMost(5)) {
            val cell = cells[i]
            val labelView = findLabel(cell)
            val label = labelView?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: AmapHonorBar.defaultLabel(i)
            val icon = findIcon(cell)?.let { AmapHonorBar.captureIcon(it) }
            out.add(HonorTabIcons(icon, null, label, null))
        }
        return out
    }

    @Composable
    private fun Content() {
        val backdrop = rememberLayerBackdrop()
        val contentColor = if (dark) Color.White else Color(0xFF191919)
        val list = tabs
        Box(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (list.isNotEmpty()) {
                key(dark) {
                    HonorGlassBottomBar(
                        modifier = Modifier.fillMaxWidth(),
                        selectedIndex = selected.coerceIn(0, list.lastIndex),
                        onSelected = { index -> clickTab(index) },
                        backdrop = backdrop,
                        tabsCount = list.size,
                        glassMode = HonorGlassEngine.MODE_LIQUID,
                        accentColor = accent,
                        tabContentColor = contentColor,
                        surfaceContainer = Color.Transparent,
                    ) { activate ->
                        list.forEachIndexed { index, tab ->
                            HonorGlassBottomBarItem(
                                selected = selected == index,
                                onClick = { activate(index) },
                                index = index,
                            ) {
                                renderTab(tab, contentColor)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun renderTab(tab: HonorTabIcons, tint: Color) {
        Column(
            modifier = Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(27.dp), contentAlignment = Alignment.Center) {
                val bmp = tab.normal ?: tab.selected
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = tab.label,
                        modifier = Modifier.size(26.dp),
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(tint),
                    )
                }
            }
            Text(
                text = tab.label,
                color = tint,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }

    private fun clickTab(index: Int) {
        val cell = visibleCells().getOrNull(index) ?: return
        if (index != selected) selected = index
        var clicked = false
        runCatching { clicked = cell.performClick() }
        if (!clicked) {
            findClickableDescendant(cell)?.let { c -> runCatching { clicked = c.performClick() } }
        }
        if (!clicked) dispatchTap(cell)
    }

    private fun findClickableDescendant(view: View): View? {
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child.visibility != View.VISIBLE) continue
                if (child.isClickable || child.hasOnClickListeners()) return child
                findClickableDescendant(child)?.let { return it }
            }
        }
        return null
    }

    private fun dispatchTap(view: View): Boolean {
        if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return false
        val now = SystemClock.uptimeMillis()
        val x = view.width / 2f
        val y = view.height / 2f
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, x, y, 0)
        return try {
            view.dispatchTouchEvent(down) && view.dispatchTouchEvent(up)
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun cleanup() {
        preDraw?.let { runCatching { decor.viewTreeObserver.removeOnPreDrawListener(it) } }
        preDraw = null
        if (::view.isInitialized && view.parent != null) {
            runCatching { (view.parent as? ViewGroup)?.removeView(view) }
        }
        AmapHonorBar.controllers.remove(decor)
    }

    companion object {
        private fun findHost(row: ViewGroup): ViewGroup {
            var parent = row.parent
            while (parent is ViewGroup) {
                if (parent is FrameLayout) return parent
                parent = parent.parent as? ViewGroup
            }
            return (row.rootView as? ViewGroup) ?: row
        }
    }
}
