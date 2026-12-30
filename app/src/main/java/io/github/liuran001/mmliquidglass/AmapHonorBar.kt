package io.github.liuran001.mmliquidglass

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.InputDevice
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
 * 高德地图 builds a separate five-tab bottom bar for each main page (首页 / 探索 / 我的)
 * inside its fragment container; the 打车 page has no native tab bar. The bar is always
 * native RelativeLayout cells (tab_bar_item_parent) with tab_img + tab_name_v2.
 *
 * We keep one Compose overlay at the top of the window decor so it stays interactive above
 * every page layer, rebind it whenever Amap swaps the active tab row, and keep showing the
 * last known tabs on the full-screen 打车 page so the bar does not vanish there.
 */
object AmapHonorBar {
    internal val controllers = WeakHashMap<View, AmapBarController>()

    @JvmStatic
    fun install(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val decor = activity.window?.decorView ?: return
        val existing = controllers[decor]
        if (existing != null && existing.isAlive()) {
            existing.syncNow()
            return
        }
        val controller = AmapBarController(activity, decor)
        if (controller.attach()) {
            controllers[decor] = controller
            LiquidGlassModule.log(4, "Amap honor controller attached")
        }
    }

    internal fun findActiveRow(root: View): ViewGroup? {
        val id = root.resources.getIdentifier("tab_bar_item_parent", "id", AMAP_PACKAGE)
        if (id == View.NO_ID) return null
        val groups = ArrayList<ViewGroup>()
        collectRowGroups(root, id, groups)
        for (i in groups.indices.reversed()) {
            val row = groups[i]
            if (!row.isAttachedToWindow || !row.isShown || row.visibility != View.VISIBLE) continue
            if (row.width <= 0 || row.height <= 0) continue
            var visibleCells = 0
            for (c in 0 until row.childCount) {
                val child = row.getChildAt(c)
                if (child.id == id && child.visibility == View.VISIBLE) visibleCells++
            }
            if (visibleCells >= 3) return row
        }
        return null
    }

    private fun collectRowGroups(view: View, id: Int, out: MutableList<ViewGroup>) {
        if (view is ViewGroup) {
            var count = 0
            for (i in 0 until view.childCount) {
                if (view.getChildAt(i).id == id) count++
            }
            if (count >= 3) out.add(view)
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child.id == id) continue
                collectRowGroups(child, id, out)
            }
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
) {
    internal lateinit var view: ComposeView
    var selected by mutableStateOf(0)
        private set
    var dark by mutableStateOf(false)
        private set
    var accent by mutableStateOf(Color(AMAP_DEFAULT_ACCENT))
        private set
    var tabs by mutableStateOf<List<HonorTabIcons>>(emptyList())
        private set

    private var boundRow: ViewGroup? = null
    private var currentCells: List<ViewGroup> = emptyList()
    private var lastCells: List<ViewGroup> = emptyList()
    private var lastAccent = 0
    private var lastDark: Boolean? = null
    private var lastCaptureSelected = -2
    private var ridePersistent = false
    private var pendingSelection = -1
    private var pendingUntil = 0L
    private var rideLeavePending = false
    private var rideLeaveToken = 0
    private var lastRideDialogTapAt = 0L
    private var preDraw: ViewTreeObserver.OnPreDrawListener? = null
    private var layoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var lastSyncAt = 0L
    private var lastVisible: Boolean? = null
    private var lastLeft = -1
    private var lastTop = -1
    private var lastWidth = -1
    private var lastHeight = -1

    fun isAlive(): Boolean = ::view.isInitialized && view.parent === decor

    fun attach(): Boolean {
        if (decor !is FrameLayout) return false
        val owner = HonorComposeOwner()
        attachComposeOwners(decor, owner)
        val self = this
        val compose = ComposeView(moduleResourcesContext(decor.context)).apply {
            // This overlay mirrors a native bar; keep it out of the accessibility tree so
            // Compose never resolves its library string ids through the host resource table.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            attachComposeOwners(this, owner)
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
            visibility = View.GONE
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
        decor.addView(compose, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.START))
        val global = ViewTreeObserver.OnGlobalLayoutListener { rescanAndSync() }
        layoutListener = global
        decor.viewTreeObserver.addOnGlobalLayoutListener(global)
        val listener = ViewTreeObserver.OnPreDrawListener {
            val now = SystemClock.uptimeMillis()
            if (now - lastSyncAt >= 80L) {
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

    private fun rescanAndSync() {
        if (!isAlive()) return
        bindActiveRow(AmapHonorBar.findActiveRow(decor))
        syncNow()
    }

    private fun bindActiveRow(row: ViewGroup?) {
        if (row === boundRow) return
        if (boundRow != null && boundRow?.parent != null) {
            // Keep previously hidden rows hidden; a returning row will be rebound explicitly.
        }
        val changedPage = row != null && row !== boundRow
        boundRow = row
        if (row != null) {
            row.alpha = 0f
            lastCaptureSelected = -2
            currentCells = visibleCells(row)
            if (currentCells.size >= 3) lastCells = currentCells
            if (changedPage) {
                ridePersistent = false
                pendingSelection = -1
            }
        } else {
            currentCells = emptyList()
        }
    }

    fun syncNow() {
        if (!isAlive()) return
        var row = boundRow
        if (row == null || !row.isAttachedToWindow || !row.isShown || row.visibility != View.VISIBLE || row.width <= 0 || row.height <= 0) {
            row = AmapHonorBar.findActiveRow(decor)
            bindActiveRow(row)
        }
        if (row != null) {
            if (row.alpha != 0f) row.alpha = 0f
            val cells = visibleCells(row)
            if (cells.size >= 3) {
                currentCells = cells
                lastCells = cells
                updateBounds(row)
                val now = SystemClock.uptimeMillis()
                val selectionLocked = pendingSelection >= 0 && now < pendingUntil
                detectSelection(cells)?.let { s ->
                    if (!selectionLocked && s.selected != selected) selected = s.selected
                    if (s.accent != lastAccent) {
                        lastAccent = s.accent
                        accent = Color(s.accent)
                    }
                    val systemDark = (decor.resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                    val targetDark = io.github.offlineglass.config.ModuleBarSettings.resolveDark(
                        decor.context, AMAP_PACKAGE, s.dark, systemDark)
                    if (dark != targetDark) dark = targetDark
                }
                if (!selectionLocked) pendingSelection = -1
                captureIfNeeded(cells)
                setOverlayVisible(true)
                return
            }
        }
        if (ridePersistent && lastCells.isNotEmpty() && tabs.isNotEmpty()) {
            currentCells = emptyList()
            applySavedBounds()
            setOverlayVisible(true)
        } else {
            currentCells = emptyList()
            setOverlayVisible(false)
        }
    }

    private fun setOverlayVisible(show: Boolean) {
        val target = if (show) View.VISIBLE else View.GONE
        if (view.visibility != target) view.visibility = target
    }

    private fun updateBounds(row: ViewGroup) {
        if (decor !is FrameLayout || !::view.isInitialized) return
        val rowLoc = IntArray(2)
        val decorLoc = IntArray(2)
        row.getLocationInWindow(rowLoc)
        decor.getLocationInWindow(decorLoc)
        val pad = (12f * decor.resources.displayMetrics.density).toInt()
        val left = (rowLoc[0] - decorLoc[0] - pad).coerceAtLeast(0)
        val top = rowLoc[1] - decorLoc[1] - pad
        val width = row.width + pad * 2
        val height = row.height + pad * 2
        if (width <= 0 || height <= 0) return
        applyBounds(left, top, width, height)
    }

    private fun applySavedBounds() {
        if (lastLeft < 0 || lastTop < 0 || lastWidth <= 0 || lastHeight <= 0) return
        applyBounds(lastLeft, lastTop, lastWidth, lastHeight)
    }

    private fun applyBounds(left: Int, top: Int, width: Int, height: Int) {
        if (lastLeft == left && lastTop == top && lastWidth == width && lastHeight == height) return
        lastLeft = left
        lastTop = top
        lastWidth = width
        lastHeight = height
        val lp = view.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.width = width
        lp.height = height
        lp.leftMargin = left
        lp.topMargin = top
        lp.gravity = Gravity.TOP or Gravity.START
        view.layoutParams = lp
    }

    private fun visibleCells(row: ViewGroup): List<ViewGroup> {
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

    private fun captureIfNeeded(cells: List<ViewGroup>) {
        // Don't rescan icons between the optimistic click and the actual page transition:
        // the old page still shows its previous tab selected, which would capture a filled glyph.
        if (pendingSelection >= 0 && SystemClock.uptimeMillis() < pendingUntil) return
        val needCapture = selected != lastCaptureSelected || tabs.size != cells.size || tabs.any { it.normal == null }
        if (!needCapture) return
        val captured = captureTabs(cells)
        if (captured.isNotEmpty()) {
            tabs = captured
            lastCaptureSelected = selected
            lastDark = dark
        }
    }

    private data class Selection(val selected: Int, val accent: Int, val dark: Boolean)

    private fun detectSelection(cells: List<ViewGroup>): Selection? {
        val colors = ArrayList<Int>(cells.size)
        for (cell in cells) {
            val tv = findLabel(cell)
            colors.add(tv?.currentTextColor ?: 0xFF474747.toInt())
        }
        var bgSelected = -1
        val bgId = decor.resources.getIdentifier("tab_bg_layer", "id", AMAP_PACKAGE)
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
            val existing = tabs.getOrNull(i)
            val iconView = findIcon(cell)
            val captured = if (iconView != null) AmapHonorBar.captureIcon(iconView) else null
            // Amap swaps selected tabs to a filled glyph. Keep the neutral glyph captured
            // while the tab was unselected so the Honor accent mask owns the selected color.
            val normal = if (i == selected) existing?.normal ?: captured else captured ?: existing?.normal
            out.add(HonorTabIcons(normal, null, label, existing?.badge))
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
        pendingSelection = index
        pendingUntil = SystemClock.uptimeMillis() + 2500L
        selected = index
        if (ridePersistent) {
            if (index == 3) return
            leaveRideThenClick(index)
            return
        }
        if (currentCells.isEmpty() && index == 3) {
            ridePersistent = true
            return
        }
        val cells = if (currentCells.isNotEmpty()) currentCells else lastCells
        val cell = cells.getOrNull(index) ?: return
        if (index == 3) ridePersistent = true
        performCellClick(cell)
    }

    private fun performCellClick(cell: View) {
        var clicked = false
        runCatching { clicked = cell.performClick() }
        if (!clicked) {
            findClickableDescendant(cell)?.let { c -> runCatching { clicked = c.performClick() } }
        }
        if (!clicked) dispatchTap(cell)
    }

    private fun leaveRideThenClick(index: Int) {
        rideLeavePending = true
        val token = ++rideLeaveToken
        activity.runOnUiThread {
            if (rideLeavePending && token == rideLeaveToken) {
                runCatching { activity.onBackPressed() }
            }
        }
        decor.postDelayed({ rideLeaveStep(token, index, 0) }, 140L)
    }

    private fun rideLeaveStep(token: Int, index: Int, attempt: Int) {
        if (!rideLeavePending || token != rideLeaveToken) return
        val abandon = findDialogAction("放弃")
        if (abandon != null) {
            var clicked = false
            runCatching { clicked = abandon.performClick() }
            if (!clicked) {
                abandon.parent?.let { p -> if (p is View) runCatching { clicked = p.performClick() } }
            }
            if (!clicked) dispatchTap(abandon)
            decor.postDelayed({ rideLeaveStep(token, index, attempt + 1) }, 280L)
            return
        }
        val row = AmapHonorBar.findActiveRow(decor)
        if (row != null) {
            bindActiveRow(row)
            val cells = visibleCells(row)
            val cell = cells.getOrNull(index)
            if (cell != null) {
                rideLeavePending = false
                pendingSelection = index
                pendingUntil = SystemClock.uptimeMillis() + 1500L
                selected = index
                ridePersistent = false
                performCellClick(cell)
                return
            }
        }
        if (attempt >= 2) {
            val now = SystemClock.uptimeMillis()
            if (now - lastRideDialogTapAt >= 420L) {
                lastRideDialogTapAt = now
                tapRideAbandonByPosition()
            }
        }
        if (attempt >= 26) {
            rideLeavePending = false
            return
        }
        decor.postDelayed({ rideLeaveStep(token, index, attempt + 1) }, 120L)
    }

    private fun tapRideAbandonByPosition() {
        val w = decor.width
        val h = decor.height
        if (w <= 0 || h <= 0) return
        val density = decor.resources.displayMetrics.density
        val sx = w / 2f - 70f * density
        val sy = h / 2f + 49f * density
        val decorLoc = IntArray(2)
        decor.getLocationInWindow(decorLoc)
        val xWin = sx + decorLoc[0]
        val yWin = sy + decorLoc[1]
        val chain = ArrayList<View>()
        var node: View = decor
        chain.add(node)
        while (node is ViewGroup) {
            var next: View? = null
            for (i in node.childCount - 1 downTo 0) {
                val c = node.getChildAt(i)
                if (c.visibility != View.VISIBLE || c.width <= 0 || c.height <= 0) continue
                val loc = IntArray(2)
                c.getLocationInWindow(loc)
                val cx = xWin - loc[0]
                val cy = yWin - loc[1]
                if (cx >= 0f && cy >= 0f && cx <= c.width.toFloat() && cy <= c.height.toFloat()) {
                    next = c
                    break
                }
            }
            if (next == null) break
            chain.add(next)
            node = next
        }
        for (i in chain.indices.reversed()) {
            val v = chain[i]
            val loc = IntArray(2)
            v.getLocationInWindow(loc)
            if (dispatchTapAt(v, xWin - loc[0], yWin - loc[1])) return
        }
    }

    private fun dispatchTapAt(view: View, x: Float, y: Float): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, x, y, 0)
        down.source = InputDevice.SOURCE_TOUCHSCREEN
        up.source = InputDevice.SOURCE_TOUCHSCREEN
        return try {
            val downResult = view.dispatchTouchEvent(down)
            val upResult = view.dispatchTouchEvent(up)
            downResult || upResult
        } catch (_: Throwable) {
            false
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private fun findDialogAction(label: String): View? {
        return try {
            val wmg = Class.forName("android.view.WindowManagerGlobal")
            val instance = wmg.getMethod("getInstance").invoke(null)
            val field = wmg.getDeclaredField("mViews")
            field.isAccessible = true
            val roots = field.get(instance) as? List<*> ?: return null
            for (root in roots) {
                if (root is View) findTextAction(root, label)?.let { return it }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun findTextAction(view: View, label: String): View? {
        if (view.visibility != View.VISIBLE) return null
        val text = when {
            view is TextView -> view.text?.toString()?.trim()
            else -> {
                val desc = view.contentDescription?.toString()?.trim()
                if (!desc.isNullOrEmpty()) desc else try {
                    view.createAccessibilityNodeInfo()?.text?.toString()?.trim()
                } catch (_: Throwable) {
                    null
                }
            }
        }
        if (text == label) {
            var target: View? = view
            while (target != null) {
                if (target.hasOnClickListeners()) return target
                target = target.parent as? View
            }
            var clickable: View? = view
            while (clickable != null && !clickable.isClickable) clickable = clickable.parent as? View
            return clickable ?: view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findTextAction(view.getChildAt(i), label)?.let { return it }
            }
        }
        return null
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
        layoutListener?.let { runCatching { decor.viewTreeObserver.removeOnGlobalLayoutListener(it) } }
        layoutListener = null
        preDraw?.let { runCatching { decor.viewTreeObserver.removeOnPreDrawListener(it) } }
        preDraw = null
        if (::view.isInitialized && view.parent != null) {
            runCatching { (view.parent as? ViewGroup)?.removeView(view) }
        }
        AmapHonorBar.controllers.remove(decor)
    }
}
