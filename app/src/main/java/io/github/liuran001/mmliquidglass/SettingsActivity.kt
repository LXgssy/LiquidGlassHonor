package io.github.liuran001.mmliquidglass

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.window.WindowDialog

private val mainHandler = Handler(Looper.getMainLooper())
private val ioExecutor = Executors.newSingleThreadExecutor()

internal object AppContextHolder {
    var app: Context? = null
}

internal object ModuleConnection {
    private var service: XposedService? = null
    private var listening = false
    var framework by mutableStateOf("等待框架连接")
        private set
    var scope by mutableStateOf("")
        private set
    val connected: Boolean get() = service != null

    fun ensureListening() {
        if (listening) return
        listening = true
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(bound: XposedService) {
                mainHandler.post {
                    service = bound
                    refresh()
                }
            }

            override fun onServiceDied(lost: XposedService) {
                mainHandler.post {
                    if (service !== lost) return@post
                    service = null
                    framework = "框架未连接"
                    scope = ""
                }
            }
        })
    }

    fun refresh() {
        val bound = service ?: return
        ioExecutor.execute {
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
        }
    }
}

internal data class PromptDialog(val title: String, val message: String, val openGithub: Boolean = false)

internal object ReleaseUi {
    var releaseTag by mutableStateOf<String?>(null)
    var checking by mutableStateOf(false)
    var prompt by mutableStateOf<PromptDialog?>(null)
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
        const val ANDROID_LIQUID_GLASS_URL = "https://github.com/Kyant0/AndroidLiquidGlass"
        const val MIUIX_URL = "https://github.com/compose-miuix-ui/miuix"
        const val URL = "https://github.com/$REPOSITORY"

        @JvmStatic
        fun updateRelease(error: String?, manual: Boolean) {
            val context = AppContextHolder.app ?: return
            val tag = ReleaseCheck.available(context)
            ReleaseUi.releaseTag = tag
            ReleaseUi.checking = ReleaseCheck.checking && ReleaseCheck.manualPending
            if (!manual || ReleaseCheck.checking) return
            val title = when {
                error != null -> "检查更新失败"
                tag == null -> "已是最新版本"
                else -> "发现新版本 $tag"
            }
            val detail = when {
                error != null -> error
                tag == null -> "当前版本与 GitHub 正式版一致或更新。"
                else -> "前往 GitHub 查看更新说明和安装包。"
            }
            ReleaseUi.prompt = PromptDialog(title, detail, openGithub = error == null && tag != null)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        AppContextHolder.app = applicationContext
        ModuleConnection.ensureListening()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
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
}

@Composable
private fun MainTabsScreen() {
    val context = LocalContext.current
    val cs = MiuixTheme.colorScheme
    var tab by rememberSaveable { mutableStateOf(0) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = cs.surface,
        topBar = {
            TopAppBar(
                title = if (tab == 0) "荣耀液态玻璃" else "关于",
                largeTitle = if (tab == 0) "荣耀液态玻璃" else "关于",
                titleColor = cs.onSurface,
                largeTitleColor = cs.onSurface,
                actions = {
                    if (tab == 1) {
                        TextButton(
                            text = if (ReleaseUi.checking) "检查中…" else "检查更新",
                            enabled = !ReleaseUi.checking,
                            onClick = { ReleaseCheck.check(context, true) },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = MiuixIcons.Home,
                    label = "主页",
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = MiuixIcons.Info,
                    label = "关于",
                )
            }
        },
    ) { padding ->
        if (tab == 0) {
            MainPage(padding)
        } else {
            AboutPage(padding)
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
                if (prompt.openGithub) {
                    Button(
                        onClick = {
                            ReleaseUi.prompt = null
                            openUrl(context, ReleaseCheck.PAGE)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text(
                            text = "打开 GitHub",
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
private fun MainPage(padding: PaddingValues) {
    val context = LocalContext.current
    val cs = MiuixTheme.colorScheme
    var failuresText by remember { mutableStateOf(Diagnostics.failures(context)) }
    var manualAvailable by remember { mutableStateOf(Diagnostics.prefs(context).contains("manual")) }
    var collecting by remember { mutableStateOf(false) }
    var reportDialog by remember { mutableStateOf<String?>(null) }
    var reportedConnectionFailure by remember { mutableStateOf(false) }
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
        delay(5000)
        if (!ModuleConnection.connected && !reportedConnectionFailure) {
            reportedConnectionFailure = true
            recordFrameworkFailure(context, "打开模块 5 秒后仍未连接框架")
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
    val status = if (scope.isEmpty()) framework else context.getString(R.string.framework_scope, framework, scope)
    val failureLabel = when {
        failuresText.isNotEmpty() -> "已自动记录异常"
        manualAvailable -> "已保存手动报告"
        else -> "暂无异常记录"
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
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = padding.calculateTopPadding() + 2.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { HeroBanner(status) }

            ReleaseUi.releaseTag?.let { tag ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { openUrl(context, ReleaseCheck.PAGE) },
                        cornerRadius = 18.dp,
                        colors = CardDefaults.defaultColors(),
                    ) {
                        Text(
                            text = "发现新版本 $tag   ·   查看发布页",
                            style = MiuixTheme.textStyles.body1,
                            color = cs.primary,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            item {
                SmallTitle(
                    text = "适配诊断",
                    insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    colors = CardDefaults.defaultColors(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp)) {
                        Text(
                            text = "适配诊断",
                            style = MiuixTheme.textStyles.headline2,
                            color = cs.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(text = failureLabel, style = MiuixTheme.textStyles.body2, color = cs.onSurfaceVariantSummary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "检测到异常时自动记录。仅保存在本机，不含聊天内容，复制后可自行反馈。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = cs.onSurfaceVariantSummary,
                            lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { startCollect() },
                                enabled = !collecting,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColorsPrimary(),
                            ) {
                                Text(
                                    text = if (collecting) "正在收集…" else "收集信息",
                                    style = MiuixTheme.textStyles.button,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (manualAvailable || failuresText.isNotEmpty()) {
                                TextButton(
                                    text = "查看记录",
                                    onClick = { reportDialog = buildReport(context) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(
                    text = "使用指南",
                    insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    colors = CardDefaults.defaultColors(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Text(
                            text = "在 LSPosed 中启用本模块，勾选微信和/或 QQ，然后重新打开对应应用即可生效。",
                            style = MiuixTheme.textStyles.body2,
                            color = cs.onSurface,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "模块不向微信和 QQ 的设置页面注入任何选项，所有液态玻璃效果会按作用域自动适配。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = cs.onSurfaceVariantSummary,
                            lineHeight = 18.sp,
                        )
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
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "清空",
                    onClick = {
                        Diagnostics.prefs(context).edit().clear().apply()
                        refreshReports()
                        reportDialog = null
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "关闭",
                    onClick = { reportDialog = null },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("LiquidGlass", report))
                        Toast.makeText(context, "适配信息已复制", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "复制",
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }

    }

@Composable
private fun HeroBanner(status: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        colors = CardDefaults.defaultColors(),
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
        colors = CardDefaults.defaultColors(),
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

@Composable
private fun AboutPage(padding: PaddingValues) {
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
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = padding.calculateTopPadding() + 2.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                colors = CardDefaults.defaultColors(),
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
                    AboutInfoRow("作者", "LXgssy")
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
                colors = CardDefaults.defaultColors(),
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
                        name = "Kyant0/AndroidLiquidGlass",
                        note = "液态玻璃视觉效果参考",
                        onClick = { openUrl(context, SettingsActivity.ANDROID_LIQUID_GLASS_URL) },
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
                colors = CardDefaults.defaultColors(),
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


