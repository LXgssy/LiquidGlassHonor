package io.github.liuran001.mmliquidglass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.themekit.honorglass.HonorGlassBottomBar
import com.themekit.honorglass.HonorGlassBottomBarItem
import com.themekit.honorglass.HonorGlassEngine
import com.themekit.honorglass.HonorGlassTheme
import com.themekit.honorglass.HonorGlassTokens
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** Lifecycle/saved-state owner for a ComposeView hosted inside WeChat's plain Activity window. */
internal class HonorComposeOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this).apply {
        performAttach()
        performRestore(Bundle())
    }

    init {
        registry.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
}

internal fun attachComposeOwners(view: View, owner: HonorComposeOwner) {
    runCatching {
        Class.forName("androidx.lifecycle.ViewTreeLifecycleOwner")
            .getMethod("set", View::class.java, LifecycleOwner::class.java)
            .invoke(null, view, owner)
    }
    runCatching {
        Class.forName("androidx.savedstate.ViewTreeSavedStateRegistryOwner")
            .getMethod("set", View::class.java, SavedStateRegistryOwner::class.java)
            .invoke(null, view, owner)
    }
}

/**
 * WeChat Launcher bottom navigation rebuilt on the Honor component library
 * (`HonorGlassBottomBar`). The original tab row stays in the tree as the selection source of
 * truth; this overlay mirrors its icons/labels and forwards taps back to the native cells.
 */
/** Slightly taller bar for WeChat so its vertical thickness matches the stock bottom tab bar. */
private val WeChatHonorBarTokens = HonorGlassTokens(
    barHeight = 58.dp,
    itemHeight = 52.dp,
    baseCornerRadius = 29.dp,
    indicatorCornerRadius = 26.dp,
)

/** QQ's glyphs are trimmed to their ink bounds, so use a smaller icon box and highlight capsule. */
private val QqHonorBarTokens = HonorGlassTokens(
    barHeight = 58.dp,
    itemHeight = 44.dp,
    bottomBarPadding = 5.dp,
    baseCornerRadius = 29.dp,
    indicatorCornerRadius = 22.dp,
    bottomBarItemMarginOffset = 3.dp,
)

private class ModuleResourcesContext(
    base: Context,
    private val moduleResources: Resources,
    private val moduleAssets: AssetManager,
) : ContextWrapper(base) {
    override fun getResources(): Resources = moduleResources
    override fun getAssets(): AssetManager = moduleAssets
}

/**
 * Compose reads a few library string ids (for accessibility actions) through the view context.
 * Running inside a host process whose resource table shares package id 0x7f resolves those ids
 * against the host APK and crashes; give the ComposeView a context backed by our module APK.
 */
internal fun moduleResourcesContext(base: Context): Context {
    var apk = LiquidGlassModule.moduleApkPath()
    if (apk.isNullOrEmpty() || !java.io.File(apk).exists()) {
        apk = runCatching {
            base.packageManager.getApplicationInfo(BuildConfig.APPLICATION_ID, 0).sourceDir
        }.getOrNull() ?: apk
    }
    if (!apk.isNullOrEmpty() && java.io.File(apk).exists()) {
        runCatching {
            val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
            val addAssetPath = AssetManager::class.java.getMethod("addAssetPath", String::class.java)
            addAssetPath.invoke(assets, apk)
            val hostRes = base.resources
            val res = Resources(assets, hostRes.displayMetrics, hostRes.configuration)
            LiquidGlassModule.log(4, "moduleResourcesContext=module apk=" + apk)
            return ModuleResourcesContext(base, res, assets)
        }
    }
    val fallback = runCatching {
        base.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY)
    }.getOrNull()
    LiquidGlassModule.log(4, "moduleResourcesContext=" + if (fallback != null) "pkg" else "host-fallback")
    return fallback ?: base
}

object WeChatHonorBar {
    @JvmStatic
    fun attach(host: ViewGroup, bar: ViewGroup, dark: Boolean): WeChatHonorBarController {
        val padPx = host.paddingLeft
        val owner = HonorComposeOwner()
        val controller = WeChatHonorBarController(host, bar, padPx)
        val activity = findActivity(host.context)
        if (activity != null) {
            attachComposeOwners(activity.window.decorView, owner)
        }
        val compose = ComposeView(moduleResourcesContext(host.context)).apply {
            // This overlay mirrors a native bar; keep it out of the accessibility tree so
            // Compose never resolves its library string ids through the host resource table.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            attachComposeOwners(this, owner)
            clipChildren = false
            clipToPadding = false
            isClickable = false
            setContent {
                val d = controller.dark
                val scheme = remember(d) {
                    ThemeController(if (d) ColorSchemeMode.Dark else ColorSchemeMode.Light, isDark = d)
                }
                MiuixTheme(controller = scheme) {
                    HonorGlassTheme(tokens = if (controller.isQq) QqHonorBarTokens else WeChatHonorBarTokens) { controller.Content() }
                }
            }
        }
        controller.view = compose
        // The Compose bar owns the capsule padding itself, so let the overlay fill the host.
        host.setPadding(0, 0, 0, 0)
        host.addView(compose, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))
        runCatching {
            val initial = TabBarBridge.currentIndex(bar).let { if (it >= 0) it else 0 }
            controller.sync(initial, dark, forceCapture = true)
        }
        return controller
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            val base = ctx.baseContext
            if (base === ctx) break
            ctx = base
        }
        return null
    }
}

class WeChatHonorBarController internal constructor(
    private val host: ViewGroup,
    private val bar: ViewGroup,
    private val shadowPadPx: Int,
) {
    internal lateinit var view: ComposeView

    fun composeView(): View = view

    var selected by mutableStateOf(0)
        private set
    var dark by mutableStateOf(false)
        private set
    var tabs by mutableStateOf<List<HonorTabIcons>>(emptyList())
        private set

    private var lastSelected = -1
    private var lastDark: Boolean? = null
    private var lastCaptureAt = 0L
    private var lastCaptureSelected = -2
    private var lastCaptureDark: Boolean? = null

    internal val isQq: Boolean
        get() = LiquidGlassModule.app() === HostApp.QQ

    @JvmOverloads
    fun sync(selectedIndex: Int, isDark: Boolean, forceCapture: Boolean = false) {
        val index = if (selectedIndex >= 0) selectedIndex else 0
        if (index != selected) selected = index
        if (isDark != dark) dark = isDark
        val now = android.os.SystemClock.uptimeMillis()
        val previousDark = lastDark
        if (forceCapture || tabs.isEmpty()) {
            val captured = captureTabs(bar, index)
            if (captured.isNotEmpty()) {
                tabs = captured
                LiquidGlassModule.log(4, "QQ capture labels=" + captured.joinToString("|") { it.label }
                    + " dark=" + isDark)
            }
            lastCaptureAt = now
            lastCaptureSelected = index
            lastCaptureDark = isDark
        } else if (previousDark != null && previousDark != isDark) {
            // QQ rebuilds its tab theme in place; wait for captions to settle before recapturing.
            lastCaptureDark = isDark
            view.postDelayed({
                if (dark == isDark) {
                    val captured = captureTabs(bar, selected)
                    if (captured.isNotEmpty()) {
                        tabs = captured
                        LiquidGlassModule.log(4, "QQ capture labels=" + captured.joinToString("|") { it.label }
                            + " dark=" + isDark)
                    }
                    lastCaptureSelected = selected
                    lastCaptureAt = android.os.SystemClock.uptimeMillis()
                }
            }, 350L)
        } else if (index != lastCaptureSelected ||
            (now - lastCaptureAt > 600L && (lastCaptureAt == 0L || lastSelected != index))) {
            lastCaptureAt = now
            lastCaptureSelected = index
            lastCaptureDark = isDark
            val captured = captureTabs(bar, index)
            if (captured.isNotEmpty()) {
                tabs = captured
                LiquidGlassModule.log(4, "QQ capture labels=" + captured.joinToString("|") { it.label }
                    + " dark=" + isDark)
            }
        }
        lastSelected = index
        lastDark = isDark
    }

    @Composable
    fun Content() {
        val density = LocalDensity.current
        val horizontalPad = with(density) { shadowPadPx.toDp() }
        val backdrop = rememberLayerBackdrop()
        val contentColor = if (dark) Color.White else Color(0xFF191919)
        val accent = if (isQq) Color(0xFF4397F7) else Color(0xFF07C160)
        val list = tabs
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = horizontalPad, vertical = horizontalPad),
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
                    selectedMaskWidthInset = 1.dp,
                    restingIndicatorExpand = if (isQq) 1.dp else 0.dp,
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
            val glyphBox = if (isQq) 23.dp else 26.dp
            val glyphSize = if (isQq) 22.dp else 25.dp
            Box(Modifier.size(glyphBox), contentAlignment = Alignment.Center) {
                // Always draw the unselected glyph: HonorGlassBottomBar's selected-accent mask
                // recolors pixels under the moving capsule live, so the old item returns to its
                // normal color the moment the indicator leaves it.
                val bmp = tab.normal ?: tab.selected
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = tab.label,
                        modifier = Modifier.size(glyphSize),
                        contentScale = ContentScale.Fit,
                        // Normalize WeChat's captured icon to the neutral on-surface tone; the
                        // Honor accent mask then owns all selected-coloring live under the capsule.
                        colorFilter = ColorFilter.tint(tint),
                    )
                }
                val badge = tab.badge
                if (badge != null) {
                    if (badge.isEmpty()) {
                        Box(
                            Modifier.align(Alignment.TopEnd).size(8.dp)
                                .background(Color(0xFFFF3B30), CircleShape),
                        )
                    } else {
                        Box(
                            Modifier.align(Alignment.TopEnd).background(Color(0xFFFF3B30), CircleShape)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(badge, color = Color.White, fontSize = 8.sp, lineHeight = 10.sp, maxLines = 1)
                        }
                    }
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
        val row = TabBarBridge.findTabRow(bar)
        val tab = row?.let { TabBarBridge.tabAt(it, index) }
        if (tab != null) {
            var clicked = false
            runCatching { clicked = tab.performClick() }
            if (!clicked) {
                val clickable = findClickableDescendant(tab)
                if (clickable != null) runCatching { clicked = clickable.performClick() }
            }
            if (!clicked) runCatching { clicked = dispatchTap(tab) }
            if (clicked) return
        }
        // QQ 9.x keeps its tab widget method on the native bar container, which may be an
        // ancestor or descendant of the wrapper the installer reparented.
        val methodName = if (isQq) "setCurrentTab" else "setTo"
        var target: View? = bar
        while (target != null) {
            val invoked = runCatching {
                target!!.javaClass.getMethod(methodName, Int::class.javaPrimitiveType).invoke(target, index)
            }.isSuccess
            if (invoked) return
            val parent = target!!.parent
            target = if (parent is View) parent else null
        }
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

    companion object {
        private val WECHAT_LABELS = listOf("微信", "通讯录", "发现", "我")
        private val QQ_LABELS = listOf("消息", "频道", "联系人", "动态")
        private var debugLogged = false

        private fun describeCell(cell: ViewGroup): String {
            val sb = StringBuilder()
            fun walk(v: View, depth: Int) {
                if (sb.length > 900) return
                sb.append(depth).append(':').append(v.javaClass.name)
                if (v.id != View.NO_ID) {
                    val name = runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull()
                    if (!name.isNullOrEmpty()) sb.append('#').append(name)
                }
                sb.append('[').append(v.width).append('x').append(v.height).append("] ")
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1)
            }
            walk(cell, 0)
            return sb.toString()
        }

        private fun defaultLabels(): List<String> =
            if (LiquidGlassModule.app() === HostApp.QQ) QQ_LABELS else WECHAT_LABELS

        internal fun captureTabs(bar: ViewGroup, selected: Int): List<HonorTabIcons> {
            val row = TabBarBridge.findTabRow(bar) ?: return emptyList()
            val qq = LiquidGlassModule.app() === HostApp.QQ
            val cells = ArrayList<ViewGroup>()
            for (i in 0 until row.childCount) {
                val child = row.getChildAt(i)
                if (child.visibility != View.VISIBLE || child !is ViewGroup) continue
                cells.add(child)
            }
            if (cells.isEmpty()) return emptyList()
            val count = cells.size.coerceAtMost(5)
            val out = ArrayList<HonorTabIcons>(count)
            for (i in 0 until count) {
                val cell = cells[i]
                val labelView = findLabel(cell, i)
                val rawLabel = labelView?.text?.toString()?.trim().orEmpty()
                val label = rawLabel.takeIf { it.isNotEmpty() && it.any { ch -> ch.isLetterOrDigit() } }
                    ?: defaultLabels().getOrElse(i) { "" }
                val icon = findIcon(cell, labelView)
                val badge = findBadge(cell, labelView)
                if (qq && !debugLogged) {
                    debugLogged = true
                    val bg = icon?.background
                    LiquidGlassModule.log(4, "QQ tab debug cell=" + cell.javaClass.name
                        + " icon=" + icon?.javaClass?.name
                        + " bg=" + bg?.javaClass?.name
                        + " iconCheckable=" + (icon is android.widget.Checkable)
                        + " cellCheckable=" + (cell is android.widget.Checkable)
                        + " iconSel=" + icon?.isSelected + " iconAct=" + icon?.isActivated
                        + " label=" + labelView?.javaClass?.name
                        + " ink=" + Integer.toHexString(labelView?.currentTextColor ?: 0)
                        + " def=" + Integer.toHexString(labelView?.textColors?.defaultColor ?: 0)
                        + " tree=" + describeCell(cell))
                }
                val normal = icon?.let { captureNormalIcon(it, cell, trim = qq) }
                out.add(HonorTabIcons(normal, null, label, badge))
            }
            return out
        }

        private fun findLabel(cell: ViewGroup, index: Int): TextView? {
            val texts = ArrayList<TextView>()
            fun walk(v: View) {
                if (v.visibility != View.VISIBLE) return
                if (v is TextView && !isInsideTabIcon(cell, v) && v.text?.isNotBlank() == true) {
                    texts.add(v)
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(cell)
            if (texts.isEmpty()) return null
            val expected = defaultLabels().getOrElse(index) { "" }
            texts.firstOrNull { it.text.toString().trim() == expected }?.let { return it }
            val qqLabelId = cell.resources.getIdentifier("kbi", "id", cell.context.packageName)
            if (qqLabelId != View.NO_ID) {
                texts.firstOrNull { it.id == qqLabelId }?.let { return it }
            }
            return texts.filter { !looksLikeBadge(it.text?.toString().orEmpty()) }
                .maxByOrNull { it.bottom.toLong() * 10000L + it.width }
                ?: texts.maxByOrNull { it.bottom.toLong() * 10000L + it.width }
        }

        private fun looksLikeBadge(text: String): Boolean {
            val t = text.trim()
            if (t.isEmpty()) return false
            if (t.all { it.isDigit() || it == '+' || it == '.' || it == '万' }) return true
            return false
        }

        private fun findIcon(cell: ViewGroup, labelView: TextView?): View? {
            findDescendant(cell) {
                it.visibility == View.VISIBLE && (it.javaClass.simpleName.contains("TabIconView") ||
                    it.javaClass.name.endsWith("TabIconView"))
            }?.let { return it }
            val qqIconId = cell.resources.getIdentifier("j_k", "id", cell.context.packageName)
            if (qqIconId != View.NO_ID) {
                findDescendant(cell) { it.visibility == View.VISIBLE && it.id == qqIconId }?.let { return it }
            }
            findDescendant(cell) { it is ImageView && it.visibility == View.VISIBLE }?.let { return it }
            return findLargestIconLeaf(cell, labelView)
        }

        /** QQ 9.x draws the tab glyph inside a plain custom View spanning the whole cell. */
        private fun findLargestIconLeaf(cell: ViewGroup, labelView: TextView?): View? {
            val labelTop = labelView?.let { labelTopIn(cell, it) } ?: Int.MAX_VALUE
            var best: View? = null
            var bestArea = 0
            fun walk(v: View) {
                if (v === cell || v.visibility != View.VISIBLE) return
                if (v is TextView || v is ImageView) return
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                    return
                }
                if (v.width <= 0 || v.height <= 0) return
                if (v.javaClass.simpleName.contains("Badge", true)) return
                if (labelTop != Int.MAX_VALUE && topIn(cell, v) >= labelTop) return
                val area = v.width * v.height
                if (area > bestArea) {
                    bestArea = area
                    best = v
                }
            }
            walk(cell)
            return best
        }

        private fun topIn(ancestor: ViewGroup, view: View): Int {
            var y = view.top
            var p = view.parent
            while (p is View && p !== ancestor) {
                y += p.top
                p = p.parent
            }
            return y
        }

        private fun labelTopIn(ancestor: ViewGroup, view: View): Int = topIn(ancestor, view)

        private fun findBadge(cell: ViewGroup, label: TextView?): String? {
            var found: String? = null
            fun walk(v: View) {
                if (found != null || v.visibility != View.VISIBLE) return
                if (v is TextView && v !== label) {
                    val t = v.text?.toString()?.trim().orEmpty()
                    if (t.isNotEmpty() && t != label?.text?.toString()) {
                        found = t
                        return
                    }
                } else if (v is ImageView && v.javaClass.simpleName.contains("Badge", true)) {
                    found = ""
                    return
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(cell)
            return found
        }

        private fun isInsideTabIcon(cell: ViewGroup, view: View): Boolean {
            var p = view.parent
            while (p is View && p !== cell) {
                if (p.javaClass.simpleName.contains("TabIconView")) return true
                p = p.parent
            }
            return false
        }

        private fun findDescendant(root: ViewGroup, pred: (View) -> Boolean): View? {
            for (i in 0 until root.childCount) {
                val c = root.getChildAt(i)
                if (pred(c)) return c
                if (c is ViewGroup) {
                    findDescendant(c, pred)?.let { return it }
                }
            }
            return null
        }

        /**
         * WeChat's TabIconView preloads several glyph bitmaps (normal outline, selected solid,
         * focus) and picks them internally, so toggling View.isSelected does not always change
         * what draw() renders. Prefer the sparsest glyph bitmap (the outline variant); the Honor
         * accent mask supplies the selected color, so only the neutral outline shape is needed.
         */
        private fun captureNormalIcon(icon: View, cell: ViewGroup, trim: Boolean = false): ImageBitmap? {
            if (icon.javaClass.simpleName.contains("TabIconView") && icon.width > 0 && icon.height > 0) {
                try {
                    var best: Bitmap? = null
                    var bestOpaque = Int.MAX_VALUE
                    for (fld in icon.javaClass.declaredFields) {
                        if (fld.type != Bitmap::class.java) continue
                        fld.isAccessible = true
                        val bmp = fld.get(icon) as? Bitmap ?: continue
                        if (bmp.width <= 0 || bmp.height <= 0 || bmp.isRecycled) continue
                        val px = IntArray(bmp.width * bmp.height)
                        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                        var opaque = 0
                        for (p in px) if ((p ushr 24) > 24) opaque++
                        if (opaque in 1 until bestOpaque) {
                            bestOpaque = opaque
                            best = bmp
                        }
                    }
                    val chosen = best
                    if (chosen != null) {
                        val out = Bitmap.createBitmap(icon.width, icon.height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(out)
                        canvas.drawBitmap(
                            chosen,
                            null,
                            android.graphics.Rect(0, 0, icon.width, icon.height),
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG),
                        )
                        return out.asImageBitmap()
                    }
                } catch (_: Throwable) {
                    // Fall through to the generic state-toggled capture below.
                }
            }
            return captureIcon(icon, cell, false, trim)
        }

        private fun captureIcon(icon: View, cell: ViewGroup, selected: Boolean, trim: Boolean = false): ImageBitmap? {
            val oldCellSel = cell.isSelected
            val oldCellAct = cell.isActivated
            val oldIconSel = icon.isSelected
            val oldIconAct = icon.isActivated
            val chain = ArrayList<View>()
            var cur: View? = icon
            while (cur != null) {
                chain.add(cur)
                if (cur === cell) break
                cur = cur.parent as? View
            }
            val oldChecked = chain.map { if (it is android.widget.Checkable) it.isChecked else null }
            // QQ's TabDragAnimationView keeps its selected/solid glyph in a private I flag that
            // View.isSelected does not touch. Force the normal glyph before capturing so a tab
            // that was ever selected never gets cached as the solid variant.
            var qqPressMethod: java.lang.reflect.Method? = null
            var qqLottieMethod: java.lang.reflect.Method? = null
            var qqOldPress = oldCellSel || oldIconSel
            if (icon.javaClass.name == "com.tencent.mobileqq.widget.TabDragAnimationView") {
                runCatching {
                    val press = icon.javaClass.getMethod(
                        "setPressChanged", java.lang.Boolean.TYPE,
                    )
                    val lottie = icon.javaClass.getMethod(
                        "setEnableLottie", java.lang.Boolean.TYPE,
                    )
                    qqPressMethod = press
                    qqLottieMethod = lottie
                    // Disable Lottie so onDraw uses the static normal drawable immediately
                    // instead of the still-selected animation frame.
                    lottie.invoke(icon, false)
                    press.invoke(icon, false)
                }
            }
            try {
                if (cell.isSelected != selected || cell.isActivated != selected) {
                    cell.isSelected = selected
                    cell.isActivated = selected
                    cell.refreshDrawableState()
                }
                if (icon.isSelected != selected || icon.isActivated != selected) {
                    icon.isSelected = selected
                    icon.isActivated = selected
                    icon.refreshDrawableState()
                }
                for (v in chain) {
                    if (v is android.widget.Checkable && v.isChecked != selected) {
                        v.isChecked = selected
                        v.refreshDrawableState()
                    }
                }
                icon.jumpDrawablesToCurrentState()
                cell.jumpDrawablesToCurrentState()
                if (icon.width <= 0 || icon.height <= 0) return null
                val bmp = Bitmap.createBitmap(icon.width, icon.height, Bitmap.Config.ARGB_8888)
                icon.draw(Canvas(bmp))
                val finalBmp = if (trim) trimTransparent(bmp) else bmp
                return finalBmp.asImageBitmap()
            } catch (_: Throwable) {
                return null
            } finally {
                if (cell.isSelected != oldCellSel || cell.isActivated != oldCellAct) {
                    cell.isSelected = oldCellSel
                    cell.isActivated = oldCellAct
                    cell.refreshDrawableState()
                }
                if (icon.isSelected != oldIconSel || icon.isActivated != oldIconAct) {
                    icon.isSelected = oldIconSel
                    icon.isActivated = oldIconAct
                    icon.refreshDrawableState()
                }
                chain.forEachIndexed { index, v ->
                    val old = oldChecked.getOrNull(index) ?: return@forEachIndexed
                    if (v is android.widget.Checkable && v.isChecked != old) {
                        v.isChecked = old
                        v.refreshDrawableState()
                    }
                }
                cell.jumpDrawablesToCurrentState()
                val restorePress = qqOldPress
                if (qqPressMethod != null) {
                    runCatching { qqPressMethod!!.invoke(icon, restorePress) }
                }
                if (qqLottieMethod != null) {
                    runCatching { qqLottieMethod!!.invoke(icon, true) }
                }
            }
        }

        /** Trim transparent margins so a cell-sized QQ icon view fits the 25dp glyph box. */
        private fun trimTransparent(src: Bitmap): Bitmap {
            val w = src.width
            val h = src.height
            if (w <= 0 || h <= 0) return src
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)
            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    if ((px[row + x] ushr 24) > 12) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX < minX || maxY < minY) return src
            if (minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1) return src
            val pad = 2
            val left = (minX - pad).coerceAtLeast(0)
            val top = (minY - pad).coerceAtLeast(0)
            val right = (maxX + pad).coerceAtMost(w - 1)
            val bottom = (maxY + pad).coerceAtMost(h - 1)
            return Bitmap.createBitmap(src, left, top, right - left + 1, bottom - top + 1)
        }
    }
}

data class HonorTabIcons(
    val normal: ImageBitmap?,
    val selected: ImageBitmap?,
    val label: String,
    val badge: String?,
)