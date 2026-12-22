# 轻行桌面 · 项目交接

更新于 2026-12-22 ｜ [开发规范](../AGENTS.md) · [实车环境与接口](DEVICE.md)

## 接手先看

GitHub 的 main 分支保存源码、测试与开发文档。ADB 原始记录、用户功能指南及设计素材仅保存在本地。先看 `git status --short`，仅看 diff 会漏掉新文件。移交到其他机器前核对清单，排除签名、个人配置、构建缓存、原始设备日志和未脱敏截图。

主线是 **mobile 1.9（versionCode 4）**，minSdk 28、targetSdk 35、compileSdk 37。经典页和音乐页已实现，下一步优先在华阳车机验证系统界面优先级、媒体和高德引导。旧驾驶面板设计图及六主题压缩包只能用作历史参考。当前没有可交付的车速、胎压或挡位订阅功能。

## 待跟进与验收

以下顺序按影响范围建议，均待验证或处理。实车操作由现场人员在安全驻车条件下执行。

| 优先级 | 下一步 | 完成依据 |
| --- | --- | --- |
| P0 | 记录固件、APK 版本、默认 HOME 和实际窗口。分别测试开机、Home、返回原厂、休眠唤醒 | 启动和返回路径符合预期，经典页可恢复，DockBar 可操作，无重复桌面或黑屏 |
| P0 | 音乐岛开关各测一次系统弹窗、空调和倒车影像 | 原厂界面优先显示且触控正常，退出后页面恢复，悬浮窗不挡操作 |
| P1 | 按[仪表采集步骤](DEVICE.md#仪表采集步骤)对比四个场景，验证方向盘键、音源切换和权限撤销 | 每次按键只响应一次，无旧歌名、歌词或过期导航残留。分别记录桌面、仪表与实际音源 |
| P1 | 在专用 API 28 设备跑 `./gradlew :mobile:connectedDebugAndroidTest`，补测真实高德跳转 | 记录设备型号、窗口、失败用例和复现步骤。替身调用与实际前台包分别核实 |
| P2 | 固定设备和壁纸对比冷启动、切页、唤醒的帧耗时与 PSS，排查 DashboardVisualViews.kt 绘制分配 | 留存相同操作的前后数据，逐项处理 lint 与 Gradle 弃用警告 |
| 发布前 | AAOS 核对宿主白名单、模板类别与合并清单，在目标宿主验证 | 开发期放行策略已替换，宿主可加载并按预期拒绝未授权连接 |

## 功能与代码入口

以下为源码核对结果。mobile 的 [Kotlin 目录](../mobile/src/main/java/com/example/car/) 沿用旧路径，实际包名为 `com.yohuadan.bj40launcher`。

| 功能 | 当前实现 | 入口 |
| --- | --- | --- |
| 设置中心 | 右上角齿轮进入桌面、音乐、音乐岛、通用、关于。场景按钮独立。通用页提供权限、默认桌面、原厂设置与备份 | MainActivity.showSettingsCenter、SettingsCenter、SettingsPresets、DesktopControls |
| 桌面 | 左滑进音乐页、右滑回经典页，保存选择。旧 DRIVING_DASHBOARD 迁移至 MUSIC，未知值或开关关闭回经典页 | MainActivity、SwipePageContainer、LayoutModeStore |
| 布局与应用 | 三栏顺序、日夜与壁纸、配置导入导出、收藏最多 6 项、固定应用、第三方抽屉及 Android 设置例外 | DesktopProfile、WallpaperStore、FavoritesStore、PinnedApps、LauncherAppRepository |
| 音乐 | 音源选择、播放控制、进度、歌词、队列、波形和 7 个可选主题。可用数据受播放器会话和权限影响 | MusicPage、MusicTheme、MusicRouting、SessionLyrics、MediaProgress、PlayerWaveform |
| 音乐岛 | 收起和展开时支持长歌词滚动，可按前台应用显示或隐藏，可分别保存昼夜皮肤。保留拖动、缩放、锁定、吸附和触摸穿透 | MusicIsland、IslandWindow、IslandSettings、IslandVisibility、OutputMixVisualizer |
| 导航与诊断 | 点击打开外部高德，被动解析引导，失效时恢复静态卡片。仪表诊断只保存本次会话观测 | SystemShortcutManager、AmapMonitor、AmapGuide、MeterPanel |
| AAOS | automotive 经 CarAppActivity 加载 shared 的基础 MessageTemplate。mobile 独立运行 | MyCarAppService → MyCarAppSession → MyCarAppScreen |

## 音乐岛使用与回归

从设置中心进入「音乐岛」，选择小巧、标准或大号，关闭时也可预览。跨应用显示仍需悬浮窗和通知使用权。

- **更多设置 → 交互设置**　长歌词默认自动滚动，短句静止。关闭后超长部分以省略号显示。暂停时停止滚动。
- **应用显示**　默认「全部显示」，无需使用情况访问权限。选择「仅在选中应用显示」或「在选中应用隐藏」后，按提示在系统中授权并勾选前台应用。两种模式共用同一份选择。「仅在选中应用显示」列表为空时不会显示。
- **皮肤选择**　默认保留已有固定皮肤。点击白天或夜间即启用定时切换，分别选择皮肤。定时皮肤跟随全局昼夜模式，自动模式按车机本地时间 07:00 进入白天、19:00 进入夜间。点固定皮肤退出定时模式，保留昼夜选择。
- **实车待测**　用高德和音乐应用交替切换，检查筛选、撤权、熄屏唤醒及跨时段恢复。观察切歌、频繁展开和收起时真实音轨是否正常。前台识别有延迟，原厂弹窗可能不产生应用切换事件，必须另测倒车影像和空调弹窗。

## 设置迁移与回归

- 沿用本地偏好键，旧版隐藏延时与自动隐藏开关冲突时优先看开关。新用户默认简约动效。预设只修改对应参数，其他自定义值保持不变。
- DesktopBackup 写入格式 2，兼容格式 1。新增 IslandBackup、应用筛选列表、性能模式和导航监听。未授予悬浮窗及通知权限时不自动开启音乐岛，图片与系统权限仍在目标设备单独配置。
- 实车优先检查全局日夜切换、权限页返回、输入法遮挡、低内存恢复、原厂设置入口与旧版配置迁移。查看版本更新仅打开外部浏览器，无后台联网或自动安装。

## 验证记录

2026-12-22 设置中心整合后，`./gradlew assembleDebug testDebugUnitTest lintDebug :mobile:assembleDebugAndroidTest` 离线通过。mobile 56 项单测通过，lint 0 错误、30 条警告。automotive 和 shared 各 1 条警告。API 28 模拟器以 1740×720 的模拟分辨率运行完整 mobile 设备测试，31 项通过、0 失败、0 跳过，覆盖即时保存、预设、恢复取消、旧备份兼容、音乐岛和导航。补充检查 1280×720、1920×720 下设置中心的排版，系统栏可能占用部分高度。未改版本号、签名或系统权限声明，未进行实车验证。

2026-12-21 运行 `./gradlew assembleDebug testDebugUnitTest lintDebug :mobile:assembleDebugAndroidTest`。构建成功，mobile 52 项单测通过，automotive 1 项为最新，shared 无单测源。lint 报告均为 0 错误，mobile 38 条警告，automotive 和 shared 各 1 条。已核对 mobile 合并清单中的使用情况权限、HOME 和通知监听服务。

BJ40 只读模拟器副本（API 28、1920×720）通过 6 项音乐岛测试和 2 项播放器波形测试，0 失败、0 跳过。为避免默认 HOME 自动重启干扰 ActivityScenario 关闭，仅在副本内使用系统桌面作为默认 HOME。首次测试在 Android 9 Visualizer 原生采样线程出现崩溃，改为后台串行读取和释放后，开启录音权限复测通过。未执行实车和 AAOS 宿主验证。

每次接手后只更新变化的条目。记录日期、版本或工作区、复现条件、实际结果、证据及下一步。解决的问题从待办移入对应功能或验证记录，避免积累重复流水账。
