# 公版第八阶段 · 横屏回归

2026-12-25 ｜ [公版使用说明](UNIVERSAL.md) · [项目交接](HANDOFF.md)

测试对象为公版 1.0.0 Debug（versionCode 1，`com.yohuadan.carlauncher`）。第八阶段增加回归用例，应用 APK 与第七阶段一致。SHA-256 为 `da2f551647ac238f708f3be92fcc34a24ab0980d370095b9cd513ecad910961a`。

## 最终结果

9 个系统版本、6 种分辨率、19 组，最终通过 116 项次，未跳过。按每个组合最后一轮完整执行统计，同一用例跨设备重复计数。Android 9 使用已有只读 Google APIs x86 模拟器，其余使用 Google 官方 Android x86_64 临时镜像，已核对官方清单的大小和校验值。尺寸为模拟器设置，实际内容区会随系统栏而变化。

| 系统 | API | 分辨率 / DPI | 基础组 | 布局组 | 悬浮窗组 | 通过项次 |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| Android 9 | 28 | 1920×720 / 160 | 10 | — | — | 10 |
| Android 9 | 28 | 800×480 / 160 | — | 4 | — | 4 |
| Android 10 | 29 | 1280×720 / 160 | 10 | — | — | 10 |
| Android 11 | 30 | 1740×720 / 160 | 10 | — | 2 | 12 |
| Android 12 | 31 | 1024×600 / 160 | 10 | — | 2 | 12 |
| Android 12L | 32 | 1024×600 / 160 | 10 | — | 2 | 12 |
| Android 13 | 33 | 1280×720 / 160 | 10 | — | 2 | 12 |
| Android 14 | 34 | 1280×720 / 160 | 10 | — | 2 | 12 |
| Android 15 | 35 | 1280×720 / 240 | 10 | — | 2 | 12 |
| Android 15 | 35 | 800×480 / 160 | — | 4 | — | 4 |
| Android 16 | 36 | 1920×720 / 160 | 10 | — | 2 | 12 |
| Android 16 | 36 | 2560×720 / 160 | — | 4 | — | 4 |

Android 14 首轮系统界面无响应，焦点停在 com.android.systemui 弹窗，出现 RootViewWithoutFocusException。停止失焦的测试进程后该轮显示中断。重启模拟器后重跑基础组和悬浮窗组，12 项通过。首轮未计入上表。

## 系统交互抽查

以下在 Android 16、1280×720 / 160 dpi 上另行检查，不计入自动化项次。

- 从引导打开系统 HOME 角色申请窗口。系统返回键未关闭该窗口，点击系统取消按钮后回到轻行，默认桌面仍为 Quickstep。未验证确认更换默认桌面后的持久化。
- 从权限管理请求录音权限，第一次拒绝后可再次申请，第二次拒绝后显示「前往应用详情」。点击成功打开系统应用设置。录音权限保持未授权。
- 临时对测试包设置悬浮窗 AppOps，进入实际系统设置页再返回时显示「已授权」。在系统设置前台恢复原来的 default 后返回，显示「去授权」。仅在最近任务界面通过外部命令改授权时，返回后曾显示旧值，重新进入系统设置再返回可刷新。
- 厂商缺失授权页仅验证了模拟异常回退。实车仍需驻车核对主屏替换和恢复、异形屏、倒车影像、空调弹窗、跨应用穿透、音源及休眠唤醒。未对真实车辆进行设置或写入。

## 测试范围

- **基础组，10 项**。首次设置、跳过与重进、HOME 启动不提示、保存留白后回到未完成的引导、权限页回退、系统栏和缺口边界、左右留白与卡片尺寸、应用管理、音乐页滑动返回。权限页回退用 ContextWrapper 分别模拟 ActivityNotFoundException 和 SecurityException，验证下一次启动指向本应用详情。
- **布局组，4 项**。从基础组抽取引导中保存留白、窗口边界、右侧留白影响设置和音乐页、卡片完整显示及重置。用于同一系统的额外分辨率。
- **悬浮窗组，2 项**。API 30 起检查边缘展开收起和窗口移除，另测不可触摸标志及 API 31 起的不透明度上限。仅此组临时开放测试应用的悬浮窗权限。断言只检查窗口参数和边界，不能替代真实跨应用点击测试。

## 复现步骤

使用隔离、已启动的横屏模拟器。以下命令会安装调试包并改变测试模拟器的分辨率、密度和应用数据。实际车机不要执行。示例使用 bash，先通过 `adb devices` 核对序列号。

```bash
./gradlew :mobile:assembleUniversalDebug :mobile:assembleUniversalDebugAndroidTest
export ANDROID_SERIAL=emulator-5554
adb shell getprop ro.build.version.sdk
adb install -r -t mobile/build/outputs/apk/universal/debug/mobile-universal-debug.apk
adb install -r -t mobile/build/outputs/apk/androidTest/universal/debug/mobile-universal-debug-androidTest.apk
adb shell wm density 160
adb shell wm size 1280x720
adb shell wm density
adb shell wm size

ns=com.yohuadan.bj40launcher
app=com.yohuadan.carlauncher
runner=$app.test/androidx.test.runner.AndroidJUnitRunner
base="$ns.LauncherSetupUiTest,$ns.UniversalLauncherTest,$ns.LauncherUiTest#musicPage_canSwipeBackToClassicPage"
layout="$ns.LauncherSetupUiTest#savingClearanceReopensUnfinishedGuide,$ns.UniversalLauncherTest#contentFitsSystemBarsAndCutouts,$ns.UniversalLauncherTest#savedRightClearanceShiftsDialogAndMusicPage,$ns.UniversalLauncherTest#cardsFitAndManualClearanceCanBeReset"
adb shell am instrument -w -e class "$base" "$runner"
```

额外尺寸用相同命令调整密度和分辨率后，将 `"$base"` 换成 `"$layout"`。API 30 及以上的悬浮窗组需先在模拟器的系统设置里为公版开放「显示在其他应用上层」，运行后还原原有状态。

```bash
adb shell am instrument -w -e class "$ns.OverlayWindowTest" "$runner"
```

逐组核对输出末尾的 `OK (N tests)`、用例数及每类的完成标记。忽略、失败、中断和权限前提未满足都不能计入通过。若有异常，检查 TestRunner 日志、实际系统版本、当前窗口及系统弹窗。模拟器首次启动应等到系统界面可交互再测。
