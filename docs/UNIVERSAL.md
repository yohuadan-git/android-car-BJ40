# 轻行桌面通用版 · 横屏预览

面向允许安装 APK 的 Android 9 及以上横屏设备。某些固件不允许更换主屏、使用悬浮窗或读取媒体通知。请先从应用列表启动，保留原厂桌面与系统 DockBar。驻车验证原厂返回、倒车影像、空调弹窗、音源切换和唤醒后，再决定是否设置默认桌面。

## 两个版本

| 项目 | BJ40 专版 | 公版 |
| --- | --- | --- |
| 构建变体 | bj40Debug | universalDebug |
| 应用 ID | `com.yohuadan.bj40launcher` | `com.yohuadan.carlauncher` |
| 车库 | BJ40 五个车模角度 | 五种通用侧面示意图，可选本地照片 |
| 原厂功能 | 保留华阳组件入口及后台清理 | 自行指定应用，不申请后台清理权限 |
| 音乐岛 | 物理宽度 1920 时保留左侧 180 px | 按系统可用宽度定位，不假设侧栏位置 |
| 桌面 | BJ40 原有三栏 | 自动适配紧凑、标准或宽屏 |
| 配置 | 兼容 BJ40 原备份 | 独立数据及备份格式，不导入 BJ40 备份 |

## 安装与首次配置

使用本分支代码，按[构建说明](../README.md#安装)准备 SDK，再在仓库根执行下列命令。ADB 命令假定仅连接一台已授权的测试设备。

```sh
./gradlew :mobile:assembleUniversalDebug
adb install -r mobile/build/outputs/apk/universal/debug/mobile-universal-debug.apk
adb shell am start -n com.yohuadan.carlauncher/com.yohuadan.bj40launcher.MainActivity
```

两个包共用 Kotlin 命名空间，手动指定 Activity 时请使用上面的完整类名。更新旧 BJ40 版本须使用同签名的专版。公版有独立的通知使用权、悬浮窗和音频授权。

1. 打开齿轮 → 首次使用与兼容性，在「通用 → 车机应用管理」里配置导航、原厂桌面、系统设置、蓝牙音乐、收音机、手机互联。原厂桌面只允许选其他 HOME 候选项。未配置时提供系统主屏设置入口，未配置的媒体快捷入口隐藏。
2. 默认尝试高德车机版。未安装时点导航卡片选择其他应用。其他地图只提供启动功能，不显示高德的路线。音乐来源从「音乐」独立选择。
3. 在车机应用管理中可隐藏应用。Android 9 保留「开机尝试启动桌面」开关，默认关闭。Android 10 起由系统启动默认桌面，旧的开机开关不再生效。点「默认桌面」后由系统确认选择，取消即可保持原设置。若已是默认桌面，可从同一入口切回原厂桌面。部分固件可能限制修改。
4. 「桌面 → 选择车辆照片」将缩小后的图片保存在本机。点车模恢复内置显示，再点可切换车型。车身样式、颜色和灯光用于内置车模。切换车型或颜色会退出照片模式。
5. 「通用 → 屏幕布局」可手动指定布局。可用宽度小于 1120 dp 或高度小于 620 dp 时使用紧凑布局，宽度不足 1420 dp 时不强行显示三栏。Android 15 起按窗口扣除系统栏和屏幕缺口，早期系统使用已分配的内容区。高密度小屏或低密度大屏只调整本应用显示比例，不修改车机系统 DPI。

应用映射、隐藏列表、开机开关、屏幕布局偏好及车辆照片只保存在本机。公版不包含华阳仪表服务适配，不承诺蓝牙、收音机的曲名和控制能力。安卓系统能打开应用不代表允许设置为 Home。

## 开发约定

公共桌面、媒体、音乐岛和设置放在 `mobile/src/main`。两个发行版分别从 `mobile/src/bj40` 和 `mobile/src/universal` 取得应用入口策略、车模渲染、名称规则和清单差异。保持同一套业务逻辑，不为不同车型复制整套桌面。

```sh
./gradlew :mobile:testDebugUnitTest :mobile:lintDebug
./gradlew :mobile:assembleBj40Debug :mobile:assembleUniversalDebug
./gradlew :mobile:assembleBj40DebugAndroidTest :mobile:assembleUniversalDebugAndroidTest
```

设备测试使用对应的 `connectedBj40DebugAndroidTest` 或 `connectedUniversalDebugAndroidTest`。原厂操作需实车复测。当前预览阶段不提供竖屏布局、在线更新、收费或自动安装。
