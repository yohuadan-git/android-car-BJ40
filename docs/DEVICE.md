# BJ40 华阳车机 · 实车环境与接口

2026-12-21 核对本地历史采样与 mobile 1.9 源码。未连接当前车辆，历史样本未绑定可确认的固件版本。换车、升级或更换默认桌面后需复核。[返回交接](HANDOFF.md)

## 历史实车环境

- ADB 基线（本地 `adb_result.txt`） 记录 Adayo Salvator-X-r8a7795，Android 9 / API 28，ABI 为 arm64-v8a、armeabi-v7a、armeabi。系统报告总内存 5,387,612 K。
- 窗口记录（本地 `adb_result/DockBar/window_windows.txt`） 与 wm 输出对应物理屏 1920×720、160 dpi。DockBar 占左侧 180 px，应用矩形为 [180,0][1920,720]。应用内坐标从 0 开始，可用 1740×720，不重复预留左边距。
- 当时 HOME 解析结果为 `com.sfcar.launcher/.splash.SplashActivity`。轻行入口为 `com.yohuadan.bj40launcher/.MainActivity`。开机接收器尝试拉起轻行，不能据此判定系统默认 HOME。

## 已确认组件与启动策略

下表前三项在历史包清单中查到对应 Activity，版本名均为 1.0。调用和回退取自 [SystemShortcutManager.kt](../mobile/src/main/java/com/example/car/SystemShortcutManager.kt)。是否能在当前固件启动，仍需以实际前台组件为准。

| 操作 | 目标或动作 | 证据与失败处理 |
| --- | --- | --- |
| 返回原厂 | `com.adayo.app.launcher/.view.activity.MainActivity` | 原厂包（本地 `adb_result/adayo_launcher_package.txt`），失败尝试同包启动入口，仍失败则提示 |
| 收音机 | `com.adayo.app.radio/.ui.activity.RadioActivity` | 电台包（本地 `adb_result/radio_package.txt`），同包启动入口，仍失败则提示 |
| 车辆设置 | `com.adayo.app.carsetting/.view.MainActivity` | 设置包（本地 `adb_result/carsetting_package.txt`），回退 Settings.ACTION_SETTINGS，仍失败则提示 |
| 高德 | `com.autonavi.amapauto`，MAIN + LAUNCHER 限包 | 历史进程存在。未固定 Activity，启动失败提示 |
| 存储管理 | StorageManager.ACTION_MANAGE_STORAGE | 代码使用系统动作，回退 Settings.ACTION_INTERNAL_STORAGE_SETTINGS，仍失败则提示。待核对固件支持 |

## 数据接口与验证边界

- **高德广播**　[AmapMonitor](../mobile/src/main/java/com/example/car/AmapMonitor.kt) 动态监听 `AUTONAVI_STANDARD_BROADCAST_SEND`，可在导航诊断关闭。以下为代码识别的 KEY_TYPE，尚待核实车机高德版本实际发送内容。外部输入仅供显示与诊断。
  - `10001` 引导。TYPE 为 0 或 1，缺省为 0。需有 SEG_REMAIN_DIS 或 SEG_REMAIN_DIS_AUTO，且有正值 ICON / NEW_ICON 或 NEXT_ROAD_NAME。剩余总距离和路段距离同时为零时丢弃。有效期 12 秒，过期恢复静态导航卡。
  - `10019` 记录 EXTRA_STATE，`60021` 记录 curRoadName。单独收到两者不能证明已有有效引导。
- **媒体**　MediaNotificationListener 与 MediaSessionManager 提供通知和会话线索。核对通知访问、PlaybackState、曲目信息、进度与队列。无真实音频数据时，音乐岛的节奏动画不能作为采集成功的证据。
- **音乐岛应用筛选**　可选的 PACKAGE_USAGE_STATS 需在系统设置授权。IslandVisibility 仅在过滤模式且需要判断音乐岛可见性时调用 UsageStatsManager.queryEvents。首次查最近一小时，随后约每 750 毫秒增量查询，仅在内存保留前台包名。未授权或前台未知时隐藏。模拟器已验证计算器与桌面切换，华阳固件是否开放授权页、能否识别原厂界面仍待测。
- **原厂服务**　历史进程中存在 `com.adayo.service.meterservice` 和 `com.adayo.service.navi`。服务记录（本地 `adb_result/dumpsys/`） 只能辅助定位。第三方读取车况、向仪表写入媒体或导航的权限和协议均未确认。保持只读，不注入车辆信号。

## 仪表采集步骤

1. 驻车后用 `adb devices -l` 选定已授权设备。记录固件、应用与高德版本、通知授权和导航监听状态。以下命令使用已选序列号，不更改默认桌面。

   ```sh
   adb -s "$serial" shell getprop ro.build.display.id
   adb -s "$serial" shell wm size
   adb -s "$serial" shell wm density
   adb -s "$serial" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
   adb -s "$serial" shell dumpsys window windows | grep -E 'mCurrentFocus|DockBar|mFrame='
   adb -s "$serial" shell dumpsys package com.yohuadan.bj40launcher | grep -E 'versionName|versionCode'
   adb -s "$serial" shell dumpsys package com.autonavi.amapauto | grep -E 'versionName|versionCode'
   ```

2. 进入「仪表联动诊断」，分别选择蓝牙音乐、收音机、网易云音乐、高德导航。页签由操作人标记，需单独启动对应音源或导航。点击开始采集，手动停止或等 90 秒自动定格。
3. 对照媒体会话、音频输出、广播计数和仪表目视结果。每个场景只保留最近一次快照，重新采样或退出桌面进程前记录结果。无数据、无权限、未开启监听分别标记。
4. 回填日期、固件、APK、场景、操作、桌面结果、仪表结果、复现次数和脱敏证据。去除设备序列号、位置、路线、通知正文等信息。将未解决项写回交接表。
