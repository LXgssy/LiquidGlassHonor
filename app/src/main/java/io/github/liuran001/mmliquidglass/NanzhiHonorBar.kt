package io.github.liuran001.mmliquidglass

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Insets
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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
import java.lang.ref.WeakReference
import java.util.WeakHashMap

private val NanzhiHonorBarTokens = HonorGlassTokens(
    barHeight = 58.dp,
    itemHeight = 52.dp,
    baseCornerRadius = 29.dp,
    indicatorCornerRadius = 26.dp,
)

private const val NANZHI_PACKAGE = "com.zhnz"
private val NANZHI_DEFAULT_LABELS = listOf("首页", "服务", "开锁", "我的")

/**
 * 南职云校园 (com.zhnz, DCloud/uni-app) keeps its four-tab navigation as a native
 * LinearLayout inside PandoraEntryActivity. The app's WebView only occupies the
 * area above that row, so we extend the WebView container behind the bar and draw
 * an HonorGlassBottomBar overlay on top while keeping the stock cells as click proxies.
 */
object NanzhiHonorBar {
    internal val controllers = WeakHashMap<View, NanzhiBarController>()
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
        val parent = row.parent as? ViewGroup ?: return false
        val controller = NanzhiBarController(activity, decor, parent, row)
        if (!controller.attach()) return false
        controllers[decor] = controller
        watchers.remove(decor)?.let { l ->
            runCatching { decor.viewTreeObserver.removeOnGlobalLayoutListener(l) }
        }
        LiquidGlassModule.log(4, "Nanzhi honor bar attached row=${row.javaClass.name} parent=${parent.javaClass.name}")
        return true
    }

    private fun findTabRow(root: View): ViewGroup? {
        val tabTvId = root.resources.getIdentifier("tabTV", "id", NANZHI_PACKAGE)
        if (tabTvId != View.NO_ID) {
            val tv = findFirstById(root, tabTvId)
            if (tv != null) {
                var p: View? = tv.parent as? View
                while (p != null && p !== root) {
                    if (p is ViewGroup && isTabRow(p)) return p
                    p = p.parent as? View
                }
            }
        }
        return findTabRowByShape(root)
    }

    private fun findFirstById(view: View, id: Int): View? {
        if (view.id == id) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstById(view.getChildAt(i), id)?.let { return it }
            }
        }
        return null
    }

    private fun isTabRow(group: ViewGroup): Boolean {
        if (group !is LinearLayout || group.orientation != LinearLayout.HORIZONTAL) return false
        if (group.childCount !in 3..5) return false
        var valid = 0
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility == View.GONE) continue
            if (child is ViewGroup && findTabLabel(child) != null) valid++
        }
        return valid >= 3
    }

    private fun findTabRowByShape(root: View): ViewGroup? {
        if (root is ViewGroup && root !is FrameLayout) {
            // continue walking below
        }
        if (root is ViewGroup) {
            if (root is LinearLayout && root.orientation == LinearLayout.HORIZONTAL && isTabRow(root)) {
                return root
            }
            for (i in 0 until root.childCount) {
                findTabRowByShape(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findTabLabel(cell: ViewGroup): TextView? {
        val id = cell.resources.getIdentifier("tabTV", "id", NANZHI_PACKAGE)
        if (id != View.NO_ID) {
            findFirstById(cell, id)?.let { if (it is TextView) return it }
        }
        var found: TextView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is TextView && v.text?.isNotBlank() == true) {
                found = v
                return
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(cell)
        return found
    }

    private fun findTabIcon(cell: ViewGroup): ImageView? {
        val id = cell.resources.getIdentifier("tabIV", "id", NANZHI_PACKAGE)
        if (id != View.NO_ID) {
            findFirstById(cell, id)?.let { if (it is ImageView) return it }
        }
        var found: ImageView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is ImageView && v.visibility == View.VISIBLE) {
                found = v
                return
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(cell)
        return found
    }

    internal fun captureIcon(icon: ImageView): ImageBitmap? {
        if (icon.width <= 0 || icon.height <= 0) return null
        if (icon.drawable == null) return null
        return try {
            val out = Bitmap.createBitmap(icon.width, icon.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            icon.draw(canvas)
            var hasAlpha = false
            val px = IntArray(out.width * out.height)
            out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
            for (p in px) if ((p ushr 24) > 8) { hasAlpha = true; break }
            if (!hasAlpha) {
                canvas.drawARGB(0, 0, 0, 0)
                icon.drawable.setBounds(0, 0, out.width, out.height)
                icon.drawable.draw(canvas)
            }
            out.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    internal fun defaultLabel(index: Int): String = NANZHI_DEFAULT_LABELS.getOrElse(index) { "" }
}

internal class NanzhiBarController(
    private val activity: Activity,
    private val decor: View,
    private val parent: ViewGroup,
    private val row: ViewGroup,
) {
    internal lateinit var view: ComposeView
    var selected by mutableStateOf(0)
        private set
    var dark by mutableStateOf(false)
        private set
    var accent by mutableStateOf(Color(0xFF6984E8))
        private set
    var tabs by mutableStateOf<List<HonorTabIcons>>(emptyList())
        private set

    private var divider: View? = null
    private var webContainer: View? = null
    private var preDraw: ViewTreeObserver.OnPreDrawListener? = null
    private var lastSyncAt = 0L
    private var lastSelected = -1
    private var lastAccent = 0
    private var lastDark: Boolean? = null
    private var firstCaptureDone = false
    private var navInset = 0
    private var navBackground: View? = null
    private var insetsHooked = false

    fun isAttached(): Boolean = ::view.isInitialized && view.parent === parent && view.isAttachedToWindow

    fun attach(): Boolean {
        if (row.parent !== parent) return false
        val owner = HonorComposeOwner()
        val windowDecor = activity.window?.decorView
        if (windowDecor != null) attachComposeOwners(windowDecor, owner)
        val self = this
        val compose = ComposeView(moduleResourcesContext(parent.context)).apply {
            // This overlay mirrors a native bar; keep it out of the accessibility tree so
            // Compose never resolves its library string ids through the host resource table.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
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
                    HonorGlassTheme(tokens = NanzhiHonorBarTokens) { self.Content() }
                }
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { cleanup() }
            })
        }
        view = compose
        prepareLayout()
        navInset = measureNavInset()
        val density = parent.resources.displayMetrics.density
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.round((58f + 14f + 8f) * density),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        )
        lp.bottomMargin = navInset
        parent.addView(compose, lp)
        runCatching { parent.clipChildren = false }
        applyImmersiveNav()

        val listener = ViewTreeObserver.OnPreDrawListener {
            val now = SystemClock.uptimeMillis()
            if (now - lastSyncAt >= 120L) {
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

    private fun measureNavInset(): Int {
        try {
            val insets = decor.rootWindowInsets
            if (insets != null) {
                val bottom = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
                if (bottom > 0) return bottom
            }
        } catch (_: Throwable) {
        }
        if (parent.height > 0 && decor.height > parent.height) {
            val diff = decor.height - parent.height
            if (diff < 300) return diff
        }
        return navInset
    }

    private fun applyImmersiveNav() {
        try {
            val window = activity.window
            window.navigationBarColor = AndroidColor.TRANSPARENT
            window.isNavigationBarContrastEnforced = false
            val controller = window.insetsController
            if (controller != null) {
                val night = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                val mask = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                controller.setSystemBarsAppearance(if (night) 0 else mask, mask)
            }
            decor.systemUiVisibility = decor.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            stretchContentRoot()
            ensureNavBackgroundGone()
            if (!insetsHooked) {
                insetsHooked = true
                decor.setOnApplyWindowInsetsListener { v, insets ->
                    try {
                        val bottom = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
                        if (bottom > 0 && bottom != navInset) {
                            navInset = bottom
                            updateOverlayBottomMargin()
                        }
                    } catch (_: Throwable) {
                    }
                    val stripped = WindowInsets.Builder(insets)
                        .setInsets(WindowInsets.Type.navigationBars(), Insets.NONE)
                        .build()
                    v.onApplyWindowInsets(stripped)
                }
            }
            decor.requestApplyInsets()
            updateOverlayBottomMargin()
        } catch (t: Throwable) {
            LiquidGlassModule.logErr("Nanzhi immersive nav failed", t)
        }
    }

    private fun stretchContentRoot() {
        var v: View? = parent
        while (v != null && v !== decor) {
            val p = v.parent
            if (p === decor) {
                val lp = v.layoutParams
                if (lp != null && lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    v.layoutParams = lp
                }
                break
            }
            v = p as? View
        }
    }

    private fun ensureNavBackgroundGone() {
        var bg = navBackground
        if (bg == null || bg.parent == null) {
            val id = decor.resources.getIdentifier("navigationBarBackground", "id", "android")
            bg = if (id != 0) decor.findViewById(id) else null
            navBackground = bg
        }
        if (bg != null && bg.visibility != View.GONE) bg.visibility = View.GONE
    }

    private fun updateOverlayBottomMargin() {
        if (!::view.isInitialized) return
        val lp = view.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.bottomMargin != navInset) {
            lp.bottomMargin = navInset
            view.layoutParams = lp
        }
    }

    private fun prepareLayout() {
        val density = parent.resources.displayMetrics.density
        val dividerMaxH = Math.round(4f * density)
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child === row) continue
            if (child.javaClass == View::class.java && child.height <= dividerMaxH && !child.isClickable) {
                divider = child
            }
        }
        if (webContainer == null) {
            webContainer = locateWebContainer()
        }
        ensureContentFills()
        divider?.visibility = View.INVISIBLE
        row.alpha = 0f
    }

    private fun locateWebContainer(): View? {
        var host: ViewGroup? = parent
        var depth = 0
        while (host != null && depth < 3) {
            for (i in 0 until host.childCount) {
                val child = host.getChildAt(i)
                if (child === parent || child === row) continue
                if (containsWebView(child)) return child
            }
            host = host.parent as? ViewGroup
            depth++
        }
        return null
    }

    private fun ensureContentFills() {
        val child = webContainer ?: return
        if (child.parent == null) {
            webContainer = null
            return
        }
        fixFill(child)
        if (child is ViewGroup) normalizeWebChildren(child)
    }

    private fun fixFill(v: View): Int {
        var n = 0
        val lp = v.layoutParams
        if (lp != null) {
            var ch = false
            if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                ch = true
            }
            if (lp is ViewGroup.MarginLayoutParams && lp.bottomMargin != 0) {
                lp.bottomMargin = 0
                ch = true
            }
            if (ch) {
                v.layoutParams = lp
                v.requestLayout()
                n++
            }
        }
        if (v.paddingBottom != 0) {
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 0)
            n++
        }
        return n
    }

    private fun normalizeWebChildren(vg: ViewGroup): Int {
        var n = 0
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is WebView) {
                n += fixFill(c)
                continue
            }
            if (containsWebView(c)) {
                n += fixFill(c)
                if (c is ViewGroup) n += normalizeWebChildren(c)
            }
        }
        return n
    }

    private fun containsWebView(view: View): Boolean {
        if (view is WebView) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (containsWebView(view.getChildAt(i))) return true
            }
        }
        return false
    }

    fun syncNow() {
        if (!isAttached()) return
        if (row.parent !== parent) return
        ensureNavBackgroundGone()
        updateOverlayBottomMargin()
        if (webContainer == null || webContainer?.parent == null) webContainer = locateWebContainer()
        ensureContentFills()
        if (divider == null) {
            val density = parent.resources.displayMetrics.density
            val dividerMaxH = Math.round(4f * density)
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                if (child !== row && child.javaClass == View::class.java && child.height <= dividerMaxH) {
                    divider = child
                    child.visibility = View.INVISIBLE
                    break
                }
            }
        }
        divider?.visibility = View.INVISIBLE
        if (row.alpha != 0f) row.alpha = 0f

        val visible = row.visibility == View.VISIBLE && row.isShown
        val targetVis = if (visible) View.VISIBLE else View.GONE
        if (view.visibility != targetVis) view.visibility = targetVis

        val cells = visibleCells()
        if (cells.size < 3) return

        detectSelection(cells)?.let { s ->
            if (s.selected != selected) selected = s.selected
            if (s.accent != lastAccent) {
                lastAccent = s.accent
                accent = Color(s.accent)
            }
            val systemDark = (parent.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            val targetDark = io.github.offlineglass.config.ModuleBarSettings.resolveDark(
                parent.context, NANZHI_PACKAGE, s.dark, systemDark)
            if (targetDark != lastDark) {
                lastDark = targetDark
                dark = targetDark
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
        lastSelected = selected
    }

    private fun visibleCells(): List<ViewGroup> {
        val out = ArrayList<ViewGroup>()
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i)
            if (child.visibility != View.VISIBLE || child !is ViewGroup) continue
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
        if (bestIdx < 0 || bestSat < 0.15f) return null
        val accent = colors[bestIdx]
        val other = colors.indices.firstOrNull { it != bestIdx }?.let { colors[it] } ?: accent
        val lum = (0.299f * AndroidColor.red(other) + 0.587f * AndroidColor.green(other) + 0.114f * AndroidColor.blue(other)) / 255f
        return Selection(bestIdx, accent, lum > 0.5f)
    }

    private fun findLabel(cell: ViewGroup): TextView? {
        val id = cell.resources.getIdentifier("tabTV", "id", NANZHI_PACKAGE)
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
        val id = cell.resources.getIdentifier("tabIV", "id", NANZHI_PACKAGE)
        if (id != View.NO_ID) {
            findFirstById(cell, id)?.let { if (it is ImageView) return it }
        }
        var found: ImageView? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is ImageView && v.visibility == View.VISIBLE) { found = v; return }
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
                ?: NanzhiHonorBar.defaultLabel(i)
            val icon = findIcon(cell)?.let { NanzhiHonorBar.captureIcon(it) }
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
            modifier = Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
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
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                val bmp = tab.normal ?: tab.selected
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = tab.label,
                        modifier = Modifier.size(25.dp),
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
        NanzhiHonorBar.controllers.remove(decor)
    }
}