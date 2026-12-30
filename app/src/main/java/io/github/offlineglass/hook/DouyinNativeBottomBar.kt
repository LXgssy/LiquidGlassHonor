package io.github.offlineglass.hook

import android.content.Context
import android.view.ContextThemeWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.themekit.honorglass.HonorGlassBottomBarItem
import com.themekit.honorglass.HonorGlassBottomBarWithAction
import com.themekit.honorglass.HonorGlassEngine
import io.github.offlineglass.hook.adapters.douyin.DouyinIconArtwork
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.LocalContentColor
import kotlin.math.roundToInt

/**
 * Douyin bottom bar built directly from the Honor glass component library's combined control:
 * [HonorGlassBottomBarWithAction] = the liquid-glass tab capsule plus the standalone circular
 * action button, with smart z-order layering handled by the library itself.
 *
 * This controller only adapts LiquidTab's View host (visibility, touch forwarding, scene state
 * and navigation selection) to that combined Compose control. It does not draw or simulate the
 * glass/controls by hand.
 */
internal class DouyinNativeBottomBar(private val host: GlassHostLayout) {
    private companion object {
        val LIGHT_NORMAL = Color(180, 178, 185)
        val LIGHT_SELECTED = Color(44, 44, 44)
        val DARK_NORMAL = Color(205, 203, 210)
        val DARK_SELECTED = Color.White
    }

    private var composeView: ComposeView? = null
    private var attached = false

    internal fun hostContext(): Context = host.context

    /** Compose resources live in the module APK; the host package has different resource IDs. */
    private val moduleResourceContext: Context by lazy<Context> {
        val base = host.context
        val modulePkg = "io.github.lxgssy.liquidglasshonor"
        val res: Resources? = runCatching {
            base.packageManager.getResourcesForApplication(modulePkg)
        }.getOrNull() ?: runCatching {
            base.createPackageContext(modulePkg, Context.CONTEXT_IGNORE_SECURITY).resources
        }.getOrNull()
        if (res == null) {
            android.util.Log.w("LiquidTabCompat", "module resources unavailable; Compose fallback")
            base
        } else {
            object : ContextThemeWrapper(base, 0) {
                override fun getResources(): Resources = res
                override fun getAssets() = res.assets
            }
        }
    }
    private var hostOwner: HostViewTreeOwner? = null
    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            hostOwner?.resume()
        }

        override fun onViewDetachedFromWindow(v: View) {
            disposeComposition()
        }
    }

    // Snapshot state driving the library combined control.
    private var selectedHostSlot by mutableIntStateOf(0)
    private var selectedLocal by mutableIntStateOf(0)
    private var darkScene by mutableStateOf(true)
    private var slotsState by mutableStateOf<List<Int>>(emptyList())
    private var messageBadgeText by mutableStateOf<String?>(null)
    private var lastBadgeScanAt = 0L

    private fun currentSelectableSlots(): List<Int> {
        val count = host.dnBarSlotCount()
        if (count <= 0) return emptyList()
        return (0 until count).filter { host.dnBarIsSelectable(it) }
    }

    private fun syncState() {
        val slots = currentSelectableSlots()
        if (slotsState != slots) slotsState = slots
        val selected = host.dnBarSelectedIndex()
        if (selectedHostSlot != selected) selectedHostSlot = selected
        val local = slots.indexOf(selected)
        if (local >= 0 && selectedLocal != local) selectedLocal = local
        val dark = host.dnBarIsDark()
        if (darkScene != dark) darkScene = dark
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastBadgeScanAt >= 250L) {
            lastBadgeScanAt = now
            val badge = host.dnBarMessageBadgeText()
            if (messageBadgeText != badge) messageBadgeText = badge
        }
    }

    private fun layoutComposeView() {
        val view = composeView ?: return
        val w = host.width.coerceAtLeast(1)
        val h = host.height.coerceAtLeast(1)
        val lp = view.layoutParams
        if (lp == null || lp.width != w || lp.height != h) {
            view.layoutParams = FrameLayout.LayoutParams(w, h)
        }
        if (view.left != 0 || view.top != 0 || view.right != w || view.bottom != h) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, w, h)
        }
    }

    fun attach() {
        if (!host.isAttachedToWindow || host.width <= 0 || host.height <= 0) return
        syncState()
        if (!attached) {
            val view = ComposeView(moduleResourceContext)
            view.clipChildren = false
            val owner = hostOwner ?: HostViewTreeOwner().also {
                hostOwner = it
                host.addOnAttachStateChangeListener(attachListener)
            }
            owner.resume()
            host.setViewTreeLifecycleOwner(owner)
            host.setViewTreeSavedStateRegistryOwner(owner)
            host.setViewTreeViewModelStoreOwner(owner)
            view.setViewTreeLifecycleOwner(owner)
            view.setViewTreeSavedStateRegistryOwner(owner)
            view.setViewTreeViewModelStoreOwner(owner)
            host.dnBarAddNativeChild(view, 0, FrameLayout.LayoutParams(host.width, host.height))
            composeView = view
            attached = true
            host.dnBarRelaxAncestorClips()
            view.setContent {
                DouyinHonorCombinedBarContent(this)
            }
        }
        layoutComposeView()
        host.postInvalidateOnAnimation()
    }

    private fun disposeComposition() {
        val view = composeView
        composeView = null
        attached = false
        runCatching { host.removeOnAttachStateChangeListener(attachListener) }
        hostOwner?.destroy()
        hostOwner = null
        if (view != null) runCatching { host.removeView(view) }
    }

    fun onHostSizeChanged() {
        syncState()
        layoutComposeView()
        host.postInvalidateOnAnimation()
    }

    fun onLayout() {
        if (!host.isAttachedToWindow || host.width <= 0 || host.height <= 0) return
        syncState()
        if (!attached) attach()
        layoutComposeView()
    }

    fun draw(canvas: Canvas, drawingTime: Long) {
        syncState()
        val view = composeView ?: return
        val show = host.dnBarVisibleNow()
        val alpha = if (show) {
            (host.alpha * host.dnBarAppChromeAlpha()).coerceIn(0f, 1f)
        } else 0f
        view.visibility = if (alpha > 0.01f) View.VISIBLE else View.INVISIBLE
        view.alpha = alpha
        if (alpha > 0.01f) host.dnBarDrawNativeGlassChild(canvas, view, drawingTime)
    }

    fun handleTouchEvent(event: MotionEvent): Boolean {
        if (!host.dnBarVisibleNow()) return false
        if (!host.dnBarAllowsTouch()) return false
        val action = event.actionMasked
        if (host.dnBarHasOverlayTouch()) {
            when (action) {
                MotionEvent.ACTION_DOWN -> if (host.dnBarBeginOverlayTouch(event)) return true
                MotionEvent.ACTION_MOVE -> {
                    host.dnBarForwardOverlayTouch(event)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    host.dnBarForwardOverlayTouch(event)
                    host.dnBarClearOverlayTouch()
                    return true
                }
            }
        }
        if (!attached) attach()
        val view = composeView ?: return false
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                if (host.dnBarBeginOverlayTouch(event)) return true
                host.dnBarOnGesture(0)
                host.dnBarOnTouchDown()
                host.parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> host.dnBarOnGesture(1)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> host.dnBarOnGesture(2)
        }
        return view.dispatchTouchEvent(event)
    }

    internal fun onTabSelected(local: Int) {
        val slot = slotsState.getOrNull(local) ?: return
        selectedLocal = local
        selectedHostSlot = slot
        host.dnBarSelect(slot)
    }

    internal fun onActionClick() {
        val actionSlot = host.dnBarActionIndex()
        if (actionSlot >= 0) host.dnBarSelect(actionSlot)
        runCatching { host.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    }

    internal fun currentSelectedLocal(): Int = selectedLocal
    internal fun currentSelectedHostSlot(): Int = selectedHostSlot
    internal fun currentSlots(): List<Int> = slotsState
    internal fun isDarkScene(): Boolean = darkScene
    internal fun glassTone(): Int = host.dnBarGlassTone()
    internal fun currentMessageBadge(): String? = messageBadgeText

    private fun tabArtwork(slot: Int): String = when (slot) {
        0 -> "home"
        1 -> "friends"
        3 -> "inbox"
        4 -> "profile"
        else -> "home"
    }
}

private class HostViewTreeOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        if (registry.currentState != Lifecycle.State.DESTROYED) {
            registry.currentState = Lifecycle.State.RESUMED
        }
    }

    fun destroy() {
        if (registry.currentState != Lifecycle.State.DESTROYED) {
            registry.currentState = Lifecycle.State.DESTROYED
        }
        viewModelStore.clear()
    }
}

private object DouyinComposeArtworkCache {
    private val cache = HashMap<String, ImageBitmap?>()

    fun load(name: String): ImageBitmap? {
        if (cache.containsKey(name)) return cache[name]
        val bytes = DouyinIconArtwork.bytes(name)
        val bitmap = bytes?.let {
            runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull()
        }?.asImageBitmap()
        cache[name] = bitmap
        return bitmap
    }
}

@Composable
private fun DouyinHonorCombinedBarContent(controller: DouyinNativeBottomBar) {
    val dark = controller.isDarkScene()
    val slots = controller.currentSlots()
    val selectedSlot = controller.currentSelectedHostSlot()
    val selectedLocal = controller.currentSelectedLocal().coerceIn(
        0,
        (slots.size - 1).coerceAtLeast(0),
    )
    // Same light-page icon palette as Douyin's 消息/我 tabs in LiquidTab.
    val glassTone = controller.glassTone()
    val lightNavigation = glassTone == 2 || (glassTone == 0 && !dark && (selectedSlot == 3 || selectedSlot == 4))
    val normalColor = if (lightNavigation) DouyinNativeBottomBarLightNormal else DouyinNativeBottomBarDarkNormal
    val selectedColor = DouyinNativeBottomBarBlue
    // Use Honor's native color-mode switch rather than a painted scrim layer, so the
    // forced light/dark modes keep the official rim highlight, refraction and glow.
    val glassColorMode = when (glassTone) {
        1 -> 1
        2 -> 0
        else -> -1
    }
    // No painted underlay: forced light/dark is rendered by Honor's native glass
    // color mode (setAdaptToBackground(false) + AbsViewStyle.updateColorMode).
    val glassTint = Color.Transparent
    val actionGlassTint = Color.Transparent

    val config = LocalConfiguration.current
    val darkConfig = remember(config, dark) {
        Configuration(config).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
    }
    val backdrop = rememberLayerBackdrop()
    var overlayPosition by remember { mutableStateOf(Offset.Zero) }
    var overlayMeasured by remember { mutableStateOf(false) }
    var messageIconBounds by remember { mutableStateOf<Rect?>(null) }

    CompositionLocalProvider(
        LocalConfiguration provides darkConfig,
        LocalContext provides controller.hostContext(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HonorGlassBottomBarWithAction(
                selectedIndex = selectedLocal,
                onSelected = { controller.onTabSelected(it) },
                backdrop = backdrop,
                tabsCount = slots.size.coerceAtLeast(1),
                onActionClick = { controller.onActionClick() },
                actionContent = {
                    val plusColor = LocalContentColor.current
                    ComposeCanvas(Modifier.size(18.dp)) {
                        val stroke = 2.4.dp.toPx()
                        val half = size.minDimension * 0.42f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        drawLine(
                            color = plusColor,
                            start = androidx.compose.ui.geometry.Offset(cx - half, cy),
                            end = androidx.compose.ui.geometry.Offset(cx + half, cy),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = plusColor,
                            start = androidx.compose.ui.geometry.Offset(cx, cy - half),
                            end = androidx.compose.ui.geometry.Offset(cx, cy + half),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                isBlurEnabled = true,
                glassMode = HonorGlassEngine.MODE_LIQUID,
                accentColor = selectedColor,
                tabContentColor = normalColor,
                surfaceContainer = Color.Transparent,
                glassColorMode = glassColorMode,
                glassTint = glassTint,
                actionGlassTint = actionGlassTint,
                actionContentColor = normalColor,
                actionEnabled = true,
                actionSize = 52.dp,
                actionGap = 12.dp,
                actionFallbackColor = 0x66FFFFFF,
                selectedMaskWidthInset = 1.dp,
                overlayContent = {
                    Box(
                        Modifier
                            .matchParentSize()
                            .onGloballyPositioned { coords ->
                                overlayPosition = coords.positionInRoot()
                                overlayMeasured = true
                            }
                    ) {
                        val bounds = messageIconBounds
                        val badgeText = controller.currentMessageBadge()
                        if (overlayMeasured && bounds != null && !badgeText.isNullOrEmpty()) {
                            val density = LocalDensity.current
                            val badgeWidthDp = if (badgeText.length > 1) 26.dp else 16.dp
                            val overlapPx = with(density) { 3.dp.toPx() }
                            // Anchor the badge's left edge near the icon's right edge so a wide
                            // "99+" capsule sits to the upper-right instead of covering the glyph.
                            val x = (bounds.right - overlayPosition.x) - overlapPx
                            val y = (bounds.top - overlayPosition.y) - overlapPx
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                                    .height(16.dp)
                                    .widthIn(min = badgeWidthDp)
                                    .background(Color(0xFFFF2C38), CircleShape)
                                    .padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = badgeText,
                                    color = Color.White,
                                    fontSize = if (badgeText.length > 1) 9.sp else 10.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                },
            ) { activateTab ->
                slots.forEachIndexed { local, slot ->
                    val selected = local == selectedLocal
                    val name = when (slot) {
                        0 -> "home"
                        1 -> "friends"
                        3 -> "inbox"
                        4 -> "profile"
                        else -> "home"
                    }
                    val label = when (name) {
                        "home" -> "首页"
                        "friends" -> "朋友"
                        "inbox" -> "消息"
                        "profile" -> "我"
                        else -> ""
                    }
                    HonorGlassBottomBarItem(
                        selected = selected,
                        onClick = { activateTab(local) },
                        index = local,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            val bitmap = remember(name) {
                                DouyinComposeArtworkCache.load("${name}_fill")
                            }
                            val iconModifier = if (name == "inbox") {
                                Modifier.size(22.dp).onGloballyPositioned { coords ->
                                    messageIconBounds = coords.boundsInRoot()
                                }
                            } else {
                                Modifier.size(22.dp)
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = label,
                                    colorFilter = ColorFilter.tint(LocalContentColor.current),
                                    modifier = iconModifier,
                                )
                            } else {
                                Box(iconModifier)
                            }
                            Text(
                                text = label,
                                color = LocalContentColor.current,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val DouyinNativeBottomBarLightNormal = Color(180, 178, 185)
private val DouyinNativeBottomBarBlue = Color(0xFF007DFF)
private val DouyinNativeBottomBarDarkNormal = Color(205, 203, 210)
