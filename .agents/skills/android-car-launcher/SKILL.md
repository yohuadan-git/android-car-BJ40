---
name: android-car-launcher
description: 开发或修复 BJ40 Android 9 原生 mobile Launcher 的 HOME 生命周期、双页切换、应用与快捷入口、媒体会话、仪表诊断和首帧性能。
---

# BJ40 桌面开发

阅读 AGENTS.md。mobile 源码路径为 mobile/src/main/java/com/example/car，实际包名为 com.yohuadan.bj40launcher。先定位触发事件、状态持有者和 UI 更新点。涉及 CarAppActivity 或 Screen 模板时转查 automotive 与 shared，保持 mobile 独立。

## 按故障路径追踪

- 启动与唤醒。对照清单、BootCompletedReceiver、MainActivity 的 onCreate、onStart、onStop、onDestroy。区分对象创建与实际连接。onStart 可能早于首帧，检查 connectToMediaSession、loadInstalledApps、loadWallpaperAsync 的内部调度。新增扫描、图标加载和连接延后到首帧之后，耗时工作离开主线程。停止后取消监听与定时任务，过期回调不得覆盖新状态。
- 页面。沿 SwipePageContainer → applyLayoutMode → resolveLayoutMode → LayoutModeStore 跟踪。经典页左滑进入音乐页，右滑返回；检查持久化、冷启动恢复、无效偏好和 ENABLE_MUSIC 关闭时的经典回退。保留 page_container，避免子控件吞掉手势。
- 导航与仪表。查 AmapMonitor、AmapGuide 和 MeterPanel，检查监听开关、引导过期、场景切换和停止采样。实车证据见 docs/DEVICE.md。
- 媒体。对照 MediaNotificationSelection、MediaLyrics、MediaProgress 与 MainActivity 的 MediaController 回调。验证切歌、暂停、会话销毁和通知访问缺失。检查 OutputMixVisualizer 释放及后台刷新，防止旧歌词与新曲目串联。
- 应用。LauncherAppRepository 负责可见性，收藏和固定项查 FavoritesStore、PinnedApps。原厂入口走 SystemShortcutManager，处理目标缺失并用字符串资源反馈。导航用本地 RoutePreviewView 和外部高德，保持轻量。

## 验证改动

从根目录运行 ./gradlew :mobile:testDebugUnitTest :mobile:assembleDebug。按分支补充确定性测试，如 LauncherAppVisibilityTest、AmapGuideTest 或 MediaProgressTest。真实交互扩展 mobile/src/androidTest 下 ExampleInstrumentedTest.kt 中的 LauncherUiTest。测试注入 SystemShortcutProvider.factory 时在 finally 重置，涉及布局偏好时隔离初始状态并恢复。按 AGENTS.md 补齐检查，清单改动核对合并后的 HOME 入口。
