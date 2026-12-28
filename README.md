# LiquidGlassHonor（荣耀液态玻璃）

LiquidGlassHonor 是一个 Android LSPosed 模块，为微信、QQ、南职云校园和高德地图提供荣耀风格的液态玻璃界面。

- 包名：`io.github.lxgssy.liquidglasshonor`

- 作者：LXgssy
- 基于开源项目：[AieXile/WeChat_LiquidGlass](https://github.com/AieXile/WeChat_LiquidGlass)
- 原项目：[liuran001/WeChat-LiquidGlass](https://github.com/liuran001/WeChat-LiquidGlass)（作者：liuran001）

## 功能

- 微信首页荣耀液态玻璃底栏
- 微信聊天页悬浮输入栏
- QQ 首页荣耀液态玻璃底栏
- QQ 聊天页顶栏、输入框和快捷工具栏液态玻璃
- 南职云校园（`com.zhnz`）首页液态玻璃底栏与沉浸式导航栏
- 高德地图（`com.autonavi.minimap`）首页液态玻璃底栏
- 深色模式图标文字反白与底部导航栏沉浸
- 模块管理页面使用 Miuix 重构，包含主页与关于页

## 使用

1. 安装 APK，并确认设备已安装支持 libxposed API 102 的 LSPosed 框架。
2. 在 LSPosed 中启用「荣耀液态玻璃」模块。
3. 在作用域中勾选微信 `com.tencent.mm`、QQ `com.tencent.mobileqq`、南职云校园 `com.zhnz` 和/或高德地图 `com.autonavi.minimap`。
4. 重新打开对应应用即可生效。

本模块不会向微信或 QQ 的设置页面注入任何入口，也没有额外的应用内开关；所有液态玻璃效果按 LSPosed 作用域自动适配。

## 构建

使用 JDK 21、Android SDK Platform 37.2 和 Android Build Tools 37.0.0。

```bash
./gradlew :app:assembleRelease
```

Windows 可使用：

```bat
gradlew.bat :app:assembleRelease
```

## 更新检查

模块主页和关于页会优先读取夸克网盘分享中的最新安装包；读取失败时回退到 GitHub Releases 检查本仓库的新版本。

- 夸克网盘：https://pan.quark.cn/s/ab6cdfae4f7c
- GitHub Releases：https://github.com/LXgssy/LiquidGlassHonor/releases

## 开源与许可

本项目基于 [AieXile/WeChat_LiquidGlass](https://github.com/AieXile/WeChat_LiquidGlass) 改造，遵循 MIT 许可证。使用到的开源项目包括：

- [AieXile/WeChat_LiquidGlass](https://github.com/AieXile/WeChat_LiquidGlass)
- [liuran001/WeChat-LiquidGlass](https://github.com/liuran001/WeChat-LiquidGlass)
- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)
- [Jetpack Compose](https://developer.android.com/jetpack/compose)

本项目与腾讯、微信、QQ 及荣耀均无官方关联，仅供学习、研究和测试使用。