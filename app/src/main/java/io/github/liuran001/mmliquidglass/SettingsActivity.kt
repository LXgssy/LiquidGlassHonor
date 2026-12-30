package io.github.liuran001.mmliquidglass

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.window.WindowDialog
import io.github.offlineglass.config.GlassConfig
import io.github.offlineglass.config.LocalSettings
import io.github.offlineglass.config.ModernSettingsBridge
import com.themekit.honorglass.HonorGlassBottomBar
import com.themekit.honorglass.HonorGlassBottomBarItem
import com.themekit.honorglass.HonorGlassEngine
import com.themekit.honorglass.HonorGlassTheme

private val mainHandler = Handler(Looper.getMainLooper())
private val ioExecutor = Executors.newSingleThreadExecutor()

internal object AppContextHolder {
    var app: Context? = null
}

internal object FairMemory {
    private const val ACTION_TRIM = "itgsa.intent.action.TRIM"
    private const val ACTION_KILL = "itgsa.intent.action.KILL"
    private const val PREFS = "fair_memory_state"
    private const val TRANSACTION_REPLY = IBinder.FIRST_CALL_TRANSACTION

    @Volatile
    var currentTab: Int = 0
    private var receiver: BroadcastReceiver? = null
    private var thread: HandlerThread? = null

    fun restoreTab(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("tab", 0)

    fun saveTab(context: Context, tab: Int) {
        currentTab = tab
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("tab", tab).apply()
    }

    fun start(context: Context) {
        if (receiver != null) return
        val app = context.applicationContext
        val ht = HandlerThread("itgsa-fair-memory").apply { start() }
        thread = ht
        val handler = Handler(ht.looper)
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                handle(app, intent)
            }
        }
        receiver = r
        val filter = IntentFilter().apply {
            addAction(ACTION_TRIM)
            addAction(ACTION_KILL)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(r, filter, null, handler, Context.RECEIVER_EXPORTED)
            } else {
                app.registerReceiver(r, filter, null, handler)
            }
        } catch (_: Throwable) {
            receiver = null
            ht.quitSafely()
            thread = null
        }
    }

    fun stop(context: Context) {
        val r = receiver ?: return
        receiver = null
        try {
            context.applicationContext.unregisterReceiver(r)
        } catch (_: Throwable) {
        }
        thread?.quitSafely()
        thread = null
    }

    fun trimForSystem() {
        try {
            System.gc()
        } catch (_: Throwable) {
        }
    }

    private fun handle(app: Context, intent: Intent) {
        val data = intent.extras ?: return
        val common = data.getBundle("common") ?: return
        val notifyType = common.getInt("notifyType")
        val notifyId = common.getInt("notifyId")
        val callback = common.getBinder("callback")
        var result = 0
        val replyExtra = Bundle()
        when (intent.action) {
            ACTION_TRIM -> {
                trimForSystem()
                replyExtra.putString("reply", "trimmed")
            }
            ACTION_KILL -> {
                try {
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putInt("tab", currentTab)
                        .putLong("savedAt", System.currentTimeMillis())
                        .commit()
                    replyExtra.putString("reply", "state saved")
                } catch (_: Throwable) {
                    result = 1
                }
            }
            else -> return
        }
        reply(callback, notifyType, notifyId, result, replyExtra)
    }

    private fun reply(
        callback: IBinder?,
        notifyType: Int,
        notifyId: Int,
        result: Int,
        extra: Bundle,
    ) {
        if (callback == null) return
        val parcelData = Parcel.obtain()
        val parcelReply = Parcel.obtain()
        try {
            parcelData.writeInt(notifyType)
            parcelData.writeInt(notifyId)
            parcelData.writeInt(result)
            parcelData.writeBundle(extra)
            callback.transact(TRANSACTION_REPLY, parcelData, parcelReply, IBinder.FLAG_ONEWAY)
            parcelReply.readException()
        } catch (_: Throwable) {
        } finally {
            parcelReply.recycle()
            parcelData.recycle()
        }
    }
}

internal object ModuleConnection {
    private var service: XposedService? = null
    private var appContext: Context? = null
    private var listening = false
    private var activeHost by mutableStateOf<String?>(null)
    var framework by mutableStateOf("等待框架连接")
        private set
    var scope by mutableStateOf("")
        private set
    val connected: Boolean get() = service != null || activeHost != null

    private fun hostLabel(pkg: String): String = when (pkg) {
        "com.ss.android.ugc.aweme" -> "抖音"
        "com.tencent.mm" -> "微信"
        "com.tencent.mobileqq" -> "QQ"
        "com.autonavi.minimap" -> "高德地图"
        "com.zhnz" -> "南职云校园"
        else -> pkg
    }

    fun ensureListening(context: Context? = null) {
        if (context != null) appContext = context.applicationContext
        if (listening) return
        listening = true
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(bound: XposedService) {
                mainHandler.post {
                    service = bound
                    activeHost = null
                    refresh()
                }
            }

            override fun onServiceDied(lost: XposedService) {
                mainHandler.post {
                    if (service !== lost) return@post
                    service = null
                    activeHost = null
                    framework = "框架未连接"
                    scope = ""
                    refresh()
                }
            }
        })
    }

    fun refresh() {
        val bound = service
        val ctx = appContext
        ioExecutor.execute {
            if (bound != null) {
                try {
                    val name = bound.frameworkName + " " + bound.frameworkVersion
                    var targets = ""
                    try {
                        val apps = bound.scope
                        val wx = apps.contains("com.tencent.mm")
                        val qq = apps.contains("com.tencent.mobileqq")
                        targets = when {
                            wx && qq -> "微信、QQ 已勾选"
                            wx -> "已勾选微信"
                            qq -> "已勾选 QQ"
                            else -> "尚未勾选应用"
                        }
                    } catch (_: RuntimeException) {
                    }
                    val result = targets
                    mainHandler.post {
                        if (service === bound) {
                            framework = name
                            scope = result
                        }
                    }
                } catch (_: RuntimeException) {
                    mainHandler.post {
                        if (service === bound) {
                            framework = "暂时无法读取版本"
                            scope = ""
                        }
                    }
                }
                return@execute
            }
            // LSPosed 的 libxposed XposedService 还没绑定到模块进程时，用宿主进程
            // 通过 BarSettingsProvider 上报的活跃记录判断模块实际已经注入并生效。
            val pkg = ctx?.let { c ->
                val prefs = c.getSharedPreferences("offline_glass", Context.MODE_PRIVATE)
                val p = prefs.getString("last_active_package", null)
                val t = prefs.getLong("last_active_time", 0L)
                val age = System.currentTimeMillis() - t
                if (!p.isNullOrBlank() && age in 0..(30 * 60 * 1000L)) p else null
            }
            mainHandler.post {
                if (service == null) {
                    if (pkg != null) {
                        activeHost = pkg
                        framework = "LSPosed · 模块已注入"
                        scope = "已检测到${hostLabel(pkg)}生效"
                    } else if (activeHost != null) {
                        activeHost = null
                        if (framework == "LSPosed · 模块已注入") {
                            framework = "等待框架连接"
                            scope = ""
                        }
                    }
                }
            }
        }
    }
}

internal data class PromptDialog(val title: String, val message: String, val openDownload: Boolean = false)

internal object ReleaseUi {
    var releaseTag by mutableStateOf<String?>(null)
    var checking by mutableStateOf(false)
    var prompt by mutableStateOf<PromptDialog?>(null)
    var autoPromptedTag: String? = null
}

private fun recordFrameworkFailure(context: Context, reason: String) {
    Diagnostics.prefs(context).edit().putString(
        "frameworkFailure",
        Diagnostics.now() + " · " + reason + "\n" + Diagnostics.environment(context),
    ).apply()
}

private fun buildReport(context: Context): String {
    val errors = Diagnostics.failures(context)
    val manual = Diagnostics.prefs(context).getString("manual", "")
    return (if (errors.isEmpty()) "" else "自动记录\n" + errors + "\n\n") + manual
}

private fun exportReport(context: Context, report: String) {
    try {
        val dir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
        val file = File(dir, "LiquidGlassHonor-diagnostics.txt")
        file.writeText(report)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "荣耀液态玻璃适配信息")
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, report)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "导出适配信息").apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (_: Throwable) {
        Toast.makeText(context, "没有可用的导出应用", Toast.LENGTH_SHORT).show()
    }
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
    }
}


@Composable
private fun MiuixAppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val controller = remember(dark) {
        ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light, isDark = dark)
    }
    MiuixTheme(controller = controller) { content() }
}

class SettingsActivity : ComponentActivity() {
    companion object {
        const val OWNER = "LXgssy"
        const val PROJECT = "LiquidGlassHonor"
        const val REPOSITORY = "$OWNER/$PROJECT"
        const val UPSTREAM_OWNER = "AieXile"
        const val UPSTREAM_PROJECT = "WeChat_LiquidGlass"
        const val UPSTREAM_URL = "https://github.com/$UPSTREAM_OWNER/$UPSTREAM_PROJECT"
        const val ORIGINAL_OWNER = "liuran001"
        const val ORIGINAL_PROJECT = "WeChat-LiquidGlass"
        const val ORIGINAL_URL = "https://github.com/$ORIGINAL_OWNER/$ORIGINAL_PROJECT"
        const val LIQUIDTAB_URL = "https://github.com/big-dictator/LiquidTab"
        const val ANDROID_LIQUID_GLASS_URL = "https://github.com/Kyant0/AndroidLiquidGlass"
        const val KYANT_SHAPES_URL = "https://github.com/Kyant0/Shapes"
        const val MIUIX_URL = "https://github.com/compose-miuix-ui/miuix"
        const val LIBXPOSED_API_URL = "https://github.com/libxposed/api"
        const val LIBXPOSED_SERVICE_URL = "https://github.com/libxposed/service"
        const val URL = "https://github.com/$REPOSITORY"
        const val AUTHOR_COOLAPK_URL = "https://www.coolapk.com/u/32675019"
        const val UPDATE_DOWNLOAD_URL = "https://pan.quark.cn/s/ab6cdfae4f7c"

        @JvmStatic
        fun updateRelease(error: String?, manual: Boolean) {
            val context = AppContextHolder.app ?: return
            val tag = ReleaseCheck.available(context)
            ReleaseUi.releaseTag = tag
            ReleaseUi.checking = ReleaseCheck.checking && ReleaseCheck.manualPending
            if (ReleaseCheck.checking) return
            if (!manual) {
                if (error == null && tag != null && ReleaseUi.autoPromptedTag != tag) {
                    ReleaseUi.autoPromptedTag = tag
                    ReleaseUi.prompt = PromptDialog(
                        title = "发现新版本 $tag",
                        message = "点击立即更新前往夸克网盘下载最新安装包。",
                        openDownload = true,
                    )
                }
                return
            }
            val title = when {
                error != null -> "检查更新失败"
                tag == null -> "已是最新版本"
                else -> "发现新版本 $tag"
            }
            val detail = when {
                error != null -> error
                tag == null -> "当前版本与夸克网盘最新安装包一致或更新。"
                else -> "前往夸克网盘下载最新安装包。"
            }
            ReleaseUi.prompt = PromptDialog(title, detail, openDownload = error == null && tag != null)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        AppContextHolder.app = applicationContext
        ModuleConnection.ensureListening(applicationContext)
        FairMemory.start(this)
        ModernSettingsBridge.initialize(applicationContext)
        LocalSettings.applyFormalDefaultsOnce(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            MiuixAppTheme { MainTabsScreen() }
        }
    }

    override fun onResume() {
        super.onResume()
        AppContextHolder.app = applicationContext
        ModuleConnection.refresh()
        ReleaseCheck.check(this, false)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            FairMemory.trimForSystem()
        }
    }

    override fun onDestroy() {
        FairMemory.stop(this)
        super.onDestroy()
    }
}

@Composable
private fun immersiveListPadding(bottomClearance: Dp, topPadding: Dp = 4.dp): PaddingValues {
    val nav = WindowInsets.navigationBars.asPaddingValues()
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = 12.dp + nav.calculateStartPadding(direction),
        end = 12.dp + nav.calculateEndPadding(direction),
        top = topPadding,
        bottom = bottomClearance + nav.calculateBottomPadding(),
    )
}

@Composable
private fun glassCardColors() = CardDefaults.defaultColors(
    color = if (isSystemInDarkTheme()) {
        Color(0xFF2C2C2E).copy(alpha = 0.78f)
    } else {
        Color.White.copy(alpha = 0.72f)
    },
)

@Composable
private fun MainTabsScreen() {
    val context = LocalContext.current
    val cs = MiuixTheme.colorScheme
    val titleColor = cs.onSurface
    val pageBackground = if (isSystemInDarkTheme()) Color(0xFF111113) else Color(0xFFF2F3F5)
    var tab by rememberSaveable { mutableStateOf(FairMemory.restoreTab(context).coerceIn(0, 2)) }
    LaunchedEffect(tab) { FairMemory.saveTab(context, tab) }
    val backdrop = rememberLayerBackdrop()
    val topBarScrollBehavior = MiuixScrollBehavior()
    LaunchedEffect(tab) {
        // 切换页面时顶部栏回到展开态，避免残留上一页的折叠/模糊状态。
        topBarScrollBehavior.state.heightOffset = 0f
        topBarScrollBehavior.state.contentOffset = 0f
    }
    val glassBackdrop = rememberGraphicsLayer()
    val topBlurLayer = rememberGraphicsLayer()
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    val progressBlurEffect = rememberProgressiveTopBlurEffect(40.dp)
    val density = LocalDensity.current
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topBlurBandHeightPx = with(density) {
        computeTopBlurBandHeightPx(
            statusBarHeight.toPx(),
            56.dp.toPx(), // 与 Miuix TopAppBar 折叠高度一致
        )
    }
    val pageTitle = when (tab) { 0 -> "荣耀液态玻璃"; 1 -> "设置"; else -> "关于" }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackground)
            .nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        containerColor = pageBackground,
        topBar = {
            // 顶部栏背景透明，页面内容滚动到其下方时叠一层自上而下渐隐的渐进模糊，
            // 展开时大标题、滚动后收起为居中标题并出现顶部渐变悬浮标题栏。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawTopBarProgressiveBlur(
                            backdropLayer = glassBackdrop,
                            blurLayer = topBlurLayer,
                            backdropSize = contentSize,
                            bandHeightPx = topBlurBandHeightPx,
                            progress = topBarScrollBehavior.state.collapsedFraction,
                            effect = progressBlurEffect,
                        )
                    },
            ) {
                TopAppBar(
                    title = pageTitle,
                    largeTitle = pageTitle,
                    color = Color.Transparent,
                    titleColor = titleColor,
                    largeTitleColor = titleColor,
                    scrollBehavior = topBarScrollBehavior,
                    actions = {
                        if (tab == 2) {
                            TextButton(
                                text = if (ReleaseUi.checking) "检查中…" else "检查更新",
                                enabled = !ReleaseUi.checking,
                                onClick = { ReleaseCheck.check(context, true) },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            // 页面内容层供顶部渐进模糊与液态玻璃底栏采样；底栏作为同级节点不参与录制。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { contentSize = it }
                    .layerBackdrop(backdrop)
                    .drawWithContent {
                        glassBackdrop.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(glassBackdrop)
                    }
                    .background(pageBackground),
            ) {
                when (tab) {
                    0 -> MainPage(topPadding = padding.calculateTopPadding() + 4.dp)
                    1 -> SettingsPage(topPadding = padding.calculateTopPadding() + 4.dp)
                    else -> AboutPage(topPadding = padding.calculateTopPadding() + 4.dp)
                }
            }

            HonorGlassTheme {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HonorGlassBottomBar(
                        modifier = Modifier.width(240.dp),
                        selectedIndex = tab,
                        onSelected = { tab = it },
                        backdrop = backdrop,
                        tabsCount = 3,
                        glassMode = HonorGlassEngine.MODE_LIQUID,
                        accentColor = cs.primary,
                        tabContentColor = cs.onSurface,
                        surfaceContainer = Color.Transparent,
                    ) { activate ->
                        HonorGlassBottomBarItem(
                            selected = tab == 0,
                            onClick = { activate(0) },
                            index = 0,
                        ) {
                            HonorBottomTabContent(MiuixIcons.Home, "主页", tab == 0, cs.onSurface)
                        }
                        HonorGlassBottomBarItem(
                            selected = tab == 1,
                            onClick = { activate(1) },
                            index = 1,
                        ) {
                            HonorBottomTabContent(MiuixIcons.Settings, "设置", tab == 1, cs.onSurface)
                        }
                        HonorGlassBottomBarItem(
                            selected = tab == 2,
                            onClick = { activate(2) },
                            index = 2,
                        ) {
                            HonorBottomTabContent(MiuixIcons.Info, "关于", tab == 2, cs.onSurface)
                        }
                    }
                }
            }
        }
    }

    val prompt = ReleaseUi.prompt
    if (prompt != null) {
        WindowDialog(
            show = true,
            title = prompt.title,
            summary = prompt.message,
            onDismissRequest = { ReleaseUi.prompt = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "关闭",
                    onClick = { ReleaseUi.prompt = null },
                    modifier = Modifier.weight(1f),
                )
                if (prompt.openDownload) {
                    Button(
                        onClick = {
                            ReleaseUi.prompt = null
                            openUrl(context, SettingsActivity.UPDATE_DOWNLOAD_URL)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text(
                            text = "立即更新",
                            style = MiuixTheme.textStyles.button,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HonorBottomTabContent(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    color: Color,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun MainPage(topPadding: Dp = 4.dp) {
    val context = LocalContext.current
    val cs = MiuixTheme.colorScheme
    var failuresText by remember { mutableStateOf(Diagnostics.failures(context)) }
    var manualAvailable by remember { mutableStateOf(Diagnostics.prefs(context).contains("manual")) }
    var collecting by remember { mutableStateOf(false) }
    var reportDialog by remember { mutableStateOf<String?>(null) }
    var reportedScopeFailure by remember { mutableStateOf(false) }

    val refreshReports = {
        failuresText = Diagnostics.failures(context)
        manualAvailable = Diagnostics.prefs(context).contains("manual")
    }
    DisposableEffect(context) {
        val prefs = Diagnostics.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshReports() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            ModuleConnection.refresh()
        }
    }
    LaunchedEffect(ModuleConnection.scope) {
        if (ModuleConnection.scope == "尚未勾选应用" && !reportedScopeFailure) {
            reportedScopeFailure = true
            recordFrameworkFailure(context, ModuleConnection.framework + " · " + ModuleConnection.scope)
        }
    }

    val framework = ModuleConnection.framework
    val scope = ModuleConnection.scope
    val connected = ModuleConnection.connected
    LaunchedEffect(connected) {
        if (connected) {
            Diagnostics.prefs(context).edit().remove("frameworkFailure").apply()
            refreshReports()
        }
    }
    val status = if (scope.isEmpty()) framework else context.getString(R.string.framework_scope, framework, scope)
    val failureLabel = when {
        failuresText.isNotEmpty() -> "已自动记录异常"
        manualAvailable -> "已保存手动报告"
        else -> "暂无异常记录"
    }
    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    val startCollect = {
        if (!collecting) {
            collecting = true
            val app = context.applicationContext
            ioExecutor.execute {
                val report = Diagnostics.collect(app, status)
                Diagnostics.prefs(app).edit().putString("manual", report).apply()
                mainHandler.post {
                    collecting = false
                    if (context is Activity && !context.isFinishing && !context.isDestroyed && context.hasWindowFocus()) {
                        reportDialog = buildReport(context)
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = immersiveListPadding(96.dp, topPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // XposedService binding is optional on some LSPosed builds; without a
        // service or a host heartbeat we are still waiting, not necessarily inactive.
        val connectionFailed = !connected && framework == "框架未连接"
        if (connectionFailed) {
            item { CirnoBanner("此模块尚未被 Xposed 激活！") }
            item {
                CirnoBanner("框架连接已断开：请检查 LSPosed 中「荣耀液态玻璃」是否启用，并勾选微信 / QQ 作用域后重启。")
            }
        } else if (connected && scope == "尚未勾选应用") {
            item { CirnoBanner("尚未勾选应用：请在 LSPosed 中为「荣耀液态玻璃」勾选微信和/或 QQ。") }
        }

        ReleaseUi.releaseTag?.let { tag ->
            item { UpdateBanner(tag) { openUrl(context, SettingsActivity.UPDATE_DOWNLOAD_URL) } }
        }

        item {
            KsuStatusCard(
                title = when {
                    !connected && framework == "等待框架连接" -> "连接中…"
                    !connected -> "未激活"
                    scope == "尚未勾选应用" -> "未勾选作用域"
                    else -> "工作中"
                },
                version = "版本: $versionName",
                state = when {
                    !connected && framework == "等待框架连接" -> KsuStatusState.Waiting
                    connected && scope != "尚未勾选应用" -> KsuStatusState.Working
                    else -> KsuStatusState.Warning
                },
                badge = if (connected) "已连接" else "LSPosed",
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                colors = glassCardColors(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                    KsuInfoRow(KsuGlyph.Hash, "模块版本", versionName)
                    KsuInfoRow(KsuGlyph.Layers, "框架版本", framework)
                    KsuInfoRow(
                        KsuGlyph.Phone,
                        "设备型号",
                        "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    )
                    KsuInfoRow(
                        KsuGlyph.Android,
                        "Android 版本",
                        "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                colors = glassCardColors(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KsuGlyphIcon(KsuGlyph.Shield)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "适配诊断",
                                fontSize = 18.sp,
                                lineHeight = 23.sp,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = failureLabel,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                color = cs.onSurfaceVariantSummary,
                            )
                        }
                        TextButton(
                            text = if (collecting) "正在收集…" else "收集信息",
                            enabled = !collecting,
                            onClick = { startCollect() },
                        )
                    }
                    if (manualAvailable || failuresText.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                text = "查看记录",
                                onClick = { reportDialog = buildReport(context) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                colors = glassCardColors(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KsuGlyphIcon(KsuGlyph.Book)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "使用指南",
                            fontSize = 18.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "在 LSPosed 中启用本模块，勾选微信和/或 QQ，然后重新打开对应应用即可生效。",
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            color = cs.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    val report = reportDialog
    if (report != null) {
        WindowDialog(
            show = true,
            title = "适配信息",
            onDismissRequest = { reportDialog = null },
        ) {
            SelectionContainer {
                Text(
                    text = report.trim(),
                    style = MiuixTheme.textStyles.body2,
                    color = cs.onSurface,
                    lineHeight = 19.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "清空记录",
                    onClick = {
                        Diagnostics.prefs(context).edit().clear().commit()
                        reportDialog = null
                        refreshReports()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "关闭",
                    onClick = { reportDialog = null },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "复制",
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("LiquidGlass", report))
                        Toast.makeText(context, "适配信息已复制", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { exportReport(context, report) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "导出",
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }

    }

@Composable
private fun CirnoBanner(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        colors = glassCardColors(),
    ) {
        Text(
            text = text,
            color = Color(0xFFD93025),
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
        )
    }
}

@Composable
private fun UpdateBanner(tag: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        cornerRadius = 24.dp,
        colors = CardDefaults.defaultColors(color = Color(0xFFFFF4DA).copy(alpha = 0.94f)),
    ) {
        Text(
            text = "发现新版本：$tag，点击升级！",
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFE68A00),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        )
    }
}

private enum class KsuStatusState { Working, Waiting, Warning }

@Composable
private fun KsuStatusCard(
    title: String,
    version: String,
    state: KsuStatusState,
    badge: String,
) {
    val cs = MiuixTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val accent = when (state) {
        KsuStatusState.Working -> if (dark) Color(0xFF30D158) else Color(0xFF34C759)
        KsuStatusState.Waiting -> if (dark) Color(0xFFFFB340) else Color(0xFFFF9F0A)
        KsuStatusState.Warning -> if (dark) Color(0xFFFF6B60) else Color(0xFFD93025)
    }
    // KernelSU-style tonal status card: light tint in light mode, deep tinted
    // container with bright accent and light text in dark mode.
    val background = when (state) {
        KsuStatusState.Working -> if (dark) Color(0xFF1E3A2B) else Color(0xFFD6F5E2)
        KsuStatusState.Waiting -> if (dark) Color(0xFF3B2F16) else Color(0xFFFFF1CF)
        KsuStatusState.Warning -> if (dark) Color(0xFF3D1E1B) else Color(0xFFFFE2DF)
    }
    val cardText = if (dark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    Card(
        modifier = Modifier.fillMaxWidth().heightIn(min = 144.dp),
        cornerRadius = 28.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 144.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(background),
        ) {
            KsuCheckWatermark(
                color = accent,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 18.dp, y = 18.dp).size(138.dp),
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp)) {
                Text(
                    text = title,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = cardText,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = version,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = cardText,
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = badge,
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (dark) accent else Color(0xFF1C1C1E),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KsuCheckWatermark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 10.dp.toPx()
        val radius = size.minDimension * 0.42f
        drawCircle(
            color = color.copy(alpha = 0.30f),
            radius = radius,
            center = Offset(size.width * 0.58f, size.height * 0.55f),
            style = Stroke(width = stroke),
        )
        val check = Path().apply {
            moveTo(size.width * 0.38f, size.height * 0.55f)
            lineTo(size.width * 0.52f, size.height * 0.69f)
            lineTo(size.width * 0.78f, size.height * 0.39f)
        }
        drawPath(
            path = check,
            color = color.copy(alpha = 0.48f),
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private enum class KsuGlyph { Hash, Layers, Phone, Android, Fingerprint, Shield, Book }

@Composable
private fun KsuInfoRow(glyph: KsuGlyph, title: String, value: String) {
    val cs = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KsuGlyphIcon(glyph)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 18.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = cs.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun KsuGlyphIcon(glyph: KsuGlyph) {
    val tint = MiuixTheme.colorScheme.onSurface
    Box(Modifier.width(30.dp).height(30.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(26.dp)) {
            val strokeWidth = 2.2.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = size.width
            val h = size.height
            when (glyph) {
                KsuGlyph.Hash -> {
                    drawLine(tint, Offset(w * 0.36f, h * 0.12f), Offset(w * 0.28f, h * 0.88f), strokeWidth, StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.68f, h * 0.12f), Offset(w * 0.60f, h * 0.88f), strokeWidth, StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.12f, h * 0.36f), Offset(w * 0.88f, h * 0.36f), strokeWidth, StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.10f, h * 0.64f), Offset(w * 0.86f, h * 0.64f), strokeWidth, StrokeCap.Round)
                }
                KsuGlyph.Layers -> {
                    val p1 = Path().apply {
                        moveTo(w * 0.5f, h * 0.14f); lineTo(w * 0.90f, h * 0.34f)
                        lineTo(w * 0.5f, h * 0.54f); lineTo(w * 0.10f, h * 0.34f); close()
                    }
                    drawPath(p1, tint, style = stroke)
                    val p2 = Path().apply {
                        moveTo(w * 0.14f, h * 0.56f); lineTo(w * 0.5f, h * 0.74f); lineTo(w * 0.86f, h * 0.56f)
                    }
                    drawPath(p2, tint, style = stroke)
                }
                KsuGlyph.Phone -> {
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * 0.23f, h * 0.08f),
                        size = Size(w * 0.54f, h * 0.84f),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                        style = stroke,
                    )
                    drawLine(tint, Offset(w * 0.42f, h * 0.80f), Offset(w * 0.58f, h * 0.80f), strokeWidth, StrokeCap.Round)
                }
                KsuGlyph.Android -> {
                    drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.55f), style = stroke)
                    drawLine(tint, Offset(w * 0.5f, h * 0.34f), Offset(w * 0.5f, h * 0.56f), strokeWidth, StrokeCap.Round)
                    drawCircle(tint, radius = w * 0.035f, center = Offset(w * 0.5f, h * 0.70f))
                }
                KsuGlyph.Fingerprint -> {
                    val insetStep = 3.5.dp.toPx()
                    for (i in 0..2) {
                        val inset = i * insetStep
                        drawArc(
                            color = tint,
                            startAngle = 200f,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = Offset(w * 0.12f + inset, h * 0.26f + inset),
                            size = Size(w * 0.76f - inset * 2, h * 0.70f - inset * 2),
                            style = stroke,
                        )
                    }
                    drawLine(tint, Offset(w * 0.5f, h * 0.60f), Offset(w * 0.5f, h * 0.86f), strokeWidth, StrokeCap.Round)
                }
                KsuGlyph.Shield -> {
                    val shield = Path().apply {
                        moveTo(w * 0.5f, h * 0.08f); lineTo(w * 0.86f, h * 0.20f)
                        lineTo(w * 0.84f, h * 0.56f)
                        quadraticTo(w * 0.78f, h * 0.78f, w * 0.5f, h * 0.92f)
                        quadraticTo(w * 0.22f, h * 0.78f, w * 0.16f, h * 0.56f)
                        lineTo(w * 0.14f, h * 0.20f); close()
                    }
                    drawPath(shield, tint, style = stroke)
                    drawLine(tint, Offset(w * 0.5f, h * 0.20f), Offset(w * 0.5f, h * 0.80f), strokeWidth * 0.8f, StrokeCap.Round)
                }
                KsuGlyph.Book -> {
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * 0.18f, h * 0.12f),
                        size = Size(w * 0.64f, h * 0.76f),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                        style = stroke,
                    )
                    drawLine(tint, Offset(w * 0.34f, h * 0.38f), Offset(w * 0.66f, h * 0.38f), strokeWidth, StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.34f, h * 0.58f), Offset(w * 0.60f, h * 0.58f), strokeWidth, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val cs = MiuixTheme.colorScheme
    Card(
        modifier = modifier,
        cornerRadius = 26.dp,
        colors = glassCardColors(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text(
                text = title,
                fontSize = 23.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
            )
        }
    }
}

@Composable
private fun QuotaCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val cs = MiuixTheme.colorScheme
    Card(
        modifier = modifier,
        cornerRadius = 26.dp,
        colors = glassCardColors(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(
                text = label,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = if (compact) 18.sp else 24.sp,
                lineHeight = if (compact) 22.sp else 29.sp,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StackInfoRow(title: String, value: String) {
    val cs = MiuixTheme.colorScheme
    Column {
        Text(
            text = title,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = cs.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = cs.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun CirnoSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp),
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun HeroBanner(status: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        colors = glassCardColors(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1254D5), Color(0xFF2478F5), Color(0xFF55ADFF)),
                    ),
                )
                .padding(horizontal = 21.dp, vertical = 24.dp),
        ) {
            Text(
                text = "LiquidGlassHonor",
                style = MiuixTheme.textStyles.headline1,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = status,
                style = MiuixTheme.textStyles.body2,
                color = Color.White.copy(alpha = 0.9f),
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun UsageCard(appName: String, routes: List<Triple<String, String, String>>) {
    val cs = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        colors = glassCardColors(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                text = appName,
                style = MiuixTheme.textStyles.headline2,
                color = cs.primary,
                fontWeight = FontWeight.Bold,
            )
            routes.forEachIndexed { index, (title, path, note) ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
                        color = cs.dividerLine,
                    )
                }
                Spacer(Modifier.height(if (index == 0) 10.dp else 8.dp))
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.title4,
                    color = cs.onSurface,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(text = path, style = MiuixTheme.textStyles.body2, color = cs.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = note,
                    style = MiuixTheme.textStyles.footnote1,
                    color = cs.onSurfaceVariantSummary,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

private data class AdaptedBarApp(val label: String, val packageName: String, val note: String)

private val ADAPTED_BAR_APPS = listOf(
    AdaptedBarApp("微信", "com.tencent.mm", "微信首页液态玻璃底栏"),
    AdaptedBarApp("QQ", "com.tencent.mobileqq", "QQ 首页液态玻璃底栏"),
    AdaptedBarApp("高德地图", "com.autonavi.minimap", "高德地图液态玻璃底栏"),
    AdaptedBarApp("南职云校园", "com.zhnz", "南职云校园液态玻璃底栏"),
    AdaptedBarApp("抖音", "com.ss.android.ugc.aweme", "抖音沉浸式液态玻璃底栏"),
)

@Composable
private fun ThemeChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) cs.primary else cs.onSurface.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else cs.onSurface,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsPage(topPadding: Dp = 4.dp) {
    val context = LocalContext.current
    val installedBarApps = remember {
        val pm = context.packageManager
        ADAPTED_BAR_APPS.filter { app ->
            runCatching { pm.getPackageInfo(app.packageName, 0) }.isSuccess
        }
    }
    val cs = MiuixTheme.colorScheme
    var revision by remember { mutableIntStateOf(0) }
    val globalAuto = remember(revision) { LocalSettings.globalAutoInvert(context) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = immersiveListPadding(96.dp, topPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SmallTitle(
                text = "自动反色",
                insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                colors = glassCardColors(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "开启自动反色",
                            style = MiuixTheme.textStyles.title4,
                            color = cs.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "关闭后各应用底栏不再根据页面内容自动切换深浅色，改为跟随系统。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = cs.onSurfaceVariantSummary,
                            lineHeight = 17.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = globalAuto,
                        onCheckedChange = {
                            LocalSettings.setGlobalAutoInvert(context, it)
                            revision++
                        },
                    )
                }
            }
        }

        item {
            SmallTitle(
                text = "应用单独设置",
                insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
            )
        }
        installedBarApps.forEach { app ->
            item(key = app.packageName) {
                val appAuto = remember(revision, app.packageName) {
                    LocalSettings.appAutoInvertRaw(context, app.packageName)
                }
                val themeMode = remember(revision, app.packageName) {
                    LocalSettings.appThemeModeRaw(context, app.packageName)
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp,
                    colors = glassCardColors(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MiuixTheme.textStyles.title4,
                                    color = cs.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = app.note,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = cs.onSurfaceVariantSummary,
                                )
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                            color = cs.dividerLine,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "自动反色",
                                    style = MiuixTheme.textStyles.body1,
                                    color = cs.onSurface,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = if (globalAuto) "跟随页面内容自动切换深浅色" else "全局自动反色已关闭",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = cs.onSurfaceVariantSummary,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = appAuto,
                                enabled = globalAuto,
                                onCheckedChange = {
                                    LocalSettings.setAppAutoInvert(context, app.packageName, it)
                                    revision++
                                },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "底栏外观",
                            style = MiuixTheme.textStyles.body1,
                            color = cs.onSurface,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeChoiceChip(
                                label = "跟随系统",
                                selected = themeMode == GlassConfig.THEME_SYSTEM,
                                onClick = {
                                    LocalSettings.setAppThemeMode(
                                        context, app.packageName, GlassConfig.THEME_SYSTEM)
                                    revision++
                                },
                                modifier = Modifier.weight(1f),
                            )
                            ThemeChoiceChip(
                                label = "浅色底栏",
                                selected = themeMode == GlassConfig.THEME_LIGHT,
                                onClick = {
                                    LocalSettings.setAppThemeMode(
                                        context, app.packageName, GlassConfig.THEME_LIGHT)
                                    revision++
                                },
                                modifier = Modifier.weight(1f),
                            )
                            ThemeChoiceChip(
                                label = "深色底栏",
                                selected = themeMode == GlassConfig.THEME_DARK,
                                onClick = {
                                    LocalSettings.setAppThemeMode(
                                        context, app.packageName, GlassConfig.THEME_DARK)
                                    revision++
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutPage(topPadding: Dp = 4.dp) {
    val context = LocalContext.current
    val cs = MiuixTheme.colorScheme
    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Throwable) {
            ""
        }
    }
    val model = remember {
        var value = Build.MODEL ?: ""
        val maker = Build.MANUFACTURER ?: ""
        if (!maker.isNullOrEmpty() && !value.lowercase(Locale.ROOT).startsWith(maker.lowercase(Locale.ROOT))) {
            value = if (value.isEmpty()) maker else "$maker $value"
        }
        value
    }
    val framework = ModuleConnection.framework

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = immersiveListPadding(96.dp, topPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                colors = glassCardColors(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
                    Text(
                        text = "荣耀液态玻璃",
                        style = MiuixTheme.textStyles.headline1,
                        color = cs.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "LiquidGlassHonor · 版本 $versionName",
                        style = MiuixTheme.textStyles.body2,
                        color = cs.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(top = 14.dp, bottom = 2.dp), color = cs.dividerLine)
                    AboutAuthorRow(
                        name = "LXgssy",
                        onClick = { openUrl(context, SettingsActivity.AUTHOR_COOLAPK_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutInfoRow(
                        name = "项目地址",
                        value = "github.com/LXgssy/LiquidGlassHonor",
                        valueColor = cs.primary,
                        onClick = { openUrl(context, SettingsActivity.URL) },
                    )
                }
            }
        }
        item {
            SmallTitle(
                text = "开源项目",
                insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                colors = glassCardColors(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                    AboutProjectRow(
                        name = "AieXile/WeChat_LiquidGlass",
                        note = "本模块的直接基础项目",
                        onClick = { openUrl(context, SettingsActivity.UPSTREAM_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "liuran001/WeChat-LiquidGlass",
                        note = "原项目 · 作者 liuran001",
                        onClick = { openUrl(context, SettingsActivity.ORIGINAL_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "big-dictator/LiquidTab",
                        note = "抖音沉浸式底栏与页面控制器实现参考",
                        onClick = { openUrl(context, SettingsActivity.LIQUIDTAB_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "Kyant0/AndroidLiquidGlass",
                        note = "液态玻璃视觉效果与 Backdrop 参考",
                        onClick = { openUrl(context, SettingsActivity.ANDROID_LIQUID_GLASS_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "Kyant0/Shapes",
                        note = "液态玻璃形状组件库",
                        onClick = { openUrl(context, SettingsActivity.KYANT_SHAPES_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "compose-miuix-ui/miuix",
                        note = "模块页面 UI 框架",
                        onClick = { openUrl(context, SettingsActivity.MIUIX_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "Jetpack Compose",
                        note = "模块页面声明式 UI 框架",
                        onClick = { openUrl(context, "https://developer.android.com/jetpack/compose") },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "libxposed/api",
                        note = "Modern Xposed API",
                        onClick = { openUrl(context, SettingsActivity.LIBXPOSED_API_URL) },
                    )
                    HorizontalDivider(color = cs.dividerLine)
                    AboutProjectRow(
                        name = "libxposed/service",
                        note = "LSPosed 模块服务接口",
                        onClick = { openUrl(context, SettingsActivity.LIBXPOSED_SERVICE_URL) },
                    )
                }
            }
        }
        item {
            SmallTitle(
                text = "运行环境",
                insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                colors = glassCardColors(),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                    AboutInfoRow("当前机型", model)
                    HorizontalDivider(color = cs.dividerLine)
                    AboutInfoRow("系统版本", "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                    HorizontalDivider(color = cs.dividerLine)
                    AboutInfoRow("系统构建", Build.DISPLAY ?: "")
                    HorizontalDivider(color = cs.dividerLine)
                    AboutInfoRow("框架版本", framework)
                }
            }
        }
    }
}

@Composable
private fun AboutProjectRow(
    name: String,
    note: String,
    onClick: () -> Unit,
) {
    val cs = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MiuixTheme.textStyles.title4,
                color = cs.primary,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = note,
                style = MiuixTheme.textStyles.footnote1,
                color = cs.onSurfaceVariantSummary,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "↗",
            style = MiuixTheme.textStyles.body1,
            color = cs.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun AboutAuthorRow(
    name: String,
    onClick: () -> Unit,
) {
    val cs = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "作者",
            style = MiuixTheme.textStyles.body2,
            color = cs.onSurfaceVariantSummary,
        )
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_author_avatar),
                contentDescription = "${name} 的头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, cs.dividerLine, RoundedCornerShape(50)),
            )
            Spacer(Modifier.width(9.dp))
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = name,
                    style = MiuixTheme.textStyles.body1,
                    color = cs.primary,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "我的酷安主页",
                    style = MiuixTheme.textStyles.footnote1,
                    color = cs.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(cs.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "↗",
                    style = MiuixTheme.textStyles.body1,
                    color = cs.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun AboutInfoRow(
    name: String,
    value: String,
    valueColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
) {
    val cs = MiuixTheme.colorScheme
    val rowModifier = if (onClick != null) {
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp)
    } else {
        Modifier.fillMaxWidth().padding(vertical = 11.dp)
    }
    Row(modifier = rowModifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            style = MiuixTheme.textStyles.body2,
            color = cs.onSurfaceVariantSummary,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.body1,
            color = if (valueColor == Color.Unspecified) cs.onSurface else valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}


