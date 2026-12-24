# BJ40 华阳车机 · 实车环境与接口

2026-12-22 更新。证据包括本地历史采样与 1.9 实车照片。1.9.1 诊断工具待实车验证，历史样本未绑定可确认的固件版本。换车、升级或更换默认桌面后需复核。[返回交接](HANDOFF.md)

## 历史实车环境

- ADB 基线（本地 `adb_result.txt`） 记录 Adayo Salvator-X-r8a7795，Android 9 / API 28，ABI 为 arm64-v8a、armeabi-v7a、armeabi。系统报告总内存 5,387,612 K。
- 窗口记录（本地 `adb_result/DockBar/window_windows.txt`） 与 wm 输出对应物理屏 1920×720、160 dpi。DockBar 占左侧 180 px，应用矩形为 [180,0][1920,720]。应用内坐标从 0 开始，可用 1740×720，不重复预留左边距。
- 当时 HOME 解析结果为 `com.sfcar.launcher/.splash.SplashActivity`。轻行入口为 `com.yohuadan.bj40launcher/.MainActivity`。开机接收器尝试拉起轻行，不能据此判定系统默认 HOME。

## 已确认组件与启动策略

下表前三项在历史包清单中查到对应 Activity，版本名均为 1.0。调用和回退取自 [SystemShortcutManager.kt](../mobile/src/bj40/java/com/example/car/SystemShortcutManager.kt)。是否能在当前固件启动，仍需以实际前台组件为准。

| 操作 | 目标或动作 | 证据与失败处理 |
| --- | --- | --- |
| 返回原厂 | `com.adayo.app.launcher/.view.activity.MainActivity` | 原厂包（本地 `adb_result/adayo_launcher_package.txt`），失败尝试同包启动入口，仍失败则提示 |
| 收音机 | `com.adayo.app.radio/.ui.activity.RadioActivity` | 电台包（本地 `adb_result/radio_package.txt`），同包启动入口，仍失败则提示 |
| 车辆设置 | `com.adayo.app.carsetting/.view.MainActivity` | 设置包（本地 `adb_result/carsetting_package.txt`），回退 Settings.ACTION_SETTINGS，仍失败则提示 |
| 高德 | `com.autonavi.amapauto`，MAIN + LAUNCHER 限包 | 历史进程存在。未固定 Activity，启动失败提示 |
| 存储管理 | StorageManager.ACTION_MANAGE_STORAGE | 代码使用系统动作，回退 Settings.ACTION_INTERNAL_STORAGE_SETTINGS，仍失败则提示。待核对固件支持 |

## 数据接口与验证边界

- **高德广播**　[AmapMonitor](../mobile/src/main/java/com/example/car/AmapMonitor.kt) 动态监听 `AUTONAVI_STANDARD_BROADCAST_SEND`，可在导航诊断关闭。以下为代码识别的 KEY_TYPE。实车照片已确认 10001、10019，60021 待验证。外部输入仅供显示与诊断。
  - `10001` 引导。TYPE 为 0 或 1，缺省为 0。需有 SEG_REMAIN_DIS 或 SEG_REMAIN_DIS_AUTO，且有正值 ICON / NEW_ICON 或 NEXT_ROAD_NAME。剩余总距离和路段距离同时为零时丢弃。有效期 12 秒，过期恢复静态导航卡。
  - `10019` 记录 EXTRA_STATE，`60021` 记录 curRoadName。单独收到两者不能证明已有有效引导。
- **媒体**　MediaNotificationListener 与 MediaSessionManager 提供通知和会话线索。核对通知访问、PlaybackState、曲目信息、进度与队列。无真实音频数据时，音乐岛的节奏动画不能作为采集成功的证据。
- **音乐岛应用筛选**　可选的 PACKAGE_USAGE_STATS 需在系统设置授权。IslandVisibility 仅在过滤模式且需要判断音乐岛可见性时调用 UsageStatsManager.queryEvents。首次查最近一小时，随后约每 750 毫秒增量查询，仅在内存保留前台包名。未授权或前台未知时隐藏。模拟器已验证计算器与桌面切换，华阳固件是否开放授权页、能否识别原厂界面仍待测。
- **原厂服务**　历史进程中存在 `com.adayo.service.meterservice` 和 `com.adayo.service.navi`。服务记录（本地 `adb_result/dumpsys/`） 只能辅助定位。第三方读取车况、向仪表写入媒体或导航的权限和协议均未确认。保持只读，不注入车辆信号。

## 2026-12-22 实车照片核对

依据用户提供的 4 张中控诊断照片、2 张仪表照片及现场反馈，按 mobile 1.9 的 MeterPanel 逻辑解读。未核实固件和实际安装包版本。场景由用户手选，1.9 左栏只展示评分最高的一条会话，计数为所有可见会话数。以下为照片所示时刻的观测，不保留路线和车辆信息。

| 场景 | 观测 | 仍需确认 |
| --- | --- | --- |
| 高德车机版 9.5.0.600013 | 定格时长 28 秒，15 次面板采样，10001 计数 88，10019 计数 5。TYPE 0、ICON 3、STATE 40，可读道路、转向、距离、时间及预计到达信息 | 状态码语义、结束后卡片清除及高德前台时的仪表表现 |
| 网易云音乐 | `com.netease.cloudmusic.iot` 播放中，歌名和歌手可读，操作码 0，系统检测到播放 | 据车主回忆，先测收音机，切到车机网易云后仪表仍显示电台信息。待复测顺序和切歌响应 |
| 收音机 | `com.adayo.app.radio` 播放中，操作码 0，当前字段未读到频率，系统未检测到媒体播放 | 仪表可显示 FM 频率，来源待确认 |
| 蓝牙音乐 | `com.nforetek.bt.customer.service` 播放中，操作码 2359934，当前字段未读到歌名和歌手 | 车主确认仪表曲名对应手机蓝牙播放。待查其他会话是否也提供曲名 |

车主确认原厂腾讯导航曾可同步到仪表，应用现已卸载。车主回忆名称可能是“腾讯随行”，历史采样不足以确认名称、包名和版本。高德车机版 9.5.0.600013 为后装。尚未确认卸载是否影响联动。历史 `adb_result/DockBar/activity_services.txt` 显示高德运行包位于 `/data/app/`，华阳 `NaviMidwareService` 有 `com.adayo.service.daemonservice` 绑定记录。另有华阳导航服务绑定腾讯 TTS 服务的记录，仅能证明语音服务关联，不能据此认定仪表引导协议。

车主确认拍摄仪表时高德正在真实路线导航，两张仪表照片均显示“导航未开启”。此时高德是否处于前台仍未确认。现有证据无法定位原因或证明第三方仪表写入能力。蓝牙检测只枚举输出设备，不能判断手机向车机传输音乐的连接状态。操作码 0 代表未声明标准操作，实际控制需单独实测。

## 仪表采集步骤

1. 在安全驻车状态，打开「设置中心 → 关于 → 仪表联动诊断」。也可长按导航卡片进入。无需 ADB。确认已授予通知使用权，导航诊断中已开启监听。
2. 点「检测原厂组件」查看系统可见的腾讯、华阳、媒体与导航组件。保留记录仅说明当前用户未安装，无法据此断定可恢复、可调用或正在运行。未发现腾讯随行也不能确定它的历史包名。
3. 依次选择收音机、网易云音乐、蓝牙音乐、高德导航。页签仅标记场景，不切换实际音源。每次点「开始采集」，切到目标应用操作再返回，建议每项约 30 秒。每约 2 秒记录一次媒体快照，高德广播单独计数。切换场景、离开诊断面板或满 90 秒定格，回到桌面后台时采集可继续至超时。
4. 点「全部会话」查看媒体属性、声明操作、元数据和扩展字段结构。「仪表标记」记录刚才目视的前台和仪表结果，可多次点选。手动标记以点击时的采集相对时间为准，定格后使用定格时间。先观察后标记，不代表车机自动读取了仪表。
5. 点「导出全部 ZIP」会定格当前页，选择车机本地目录或系统文件选择器可见的 U 盘。每个场景保留最近一轮，重新采集会覆盖该场景；数据只在当前桌面 Activity 内存中保留，重启或重新采集前请先导出。取消导出后可重试。

本次交付的 1.9.1 实测包将每个场景末次采样的全部可见会话写入报告，时间线记录音源和状态变化。请在目标音源播放时定格。12 月 23 日的源码构建已包含媒体变化快照，尚待设备回归。

报告含 summary.txt、device.json、packages.json、components.json、media_sessions.json、bluetooth.json、radio.json、netease.json、navigation.json、timeline.json 和 observations.json。含固件、应用包名和字段结构，无曲名、道路、目的地、原始广播值全集、通知正文或设备序列号。请勿公开原始报告。按场景最多记录 160 条状态变化、48 次媒体变化和 48 条人工标记。

## 可选 ADB 补查

如车机未提供文件选择器，先记录页面结果。若有已授权 ADB，使用 `adb devices -l` 选择目标设备。以下命令只读，不更改默认桌面。

   ```sh
   adb -s "$serial" shell getprop ro.build.display.id
   adb -s "$serial" shell wm size
   adb -s "$serial" shell wm density
   adb -s "$serial" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
   adb -s "$serial" shell dumpsys window windows | grep -E 'mCurrentFocus|DockBar|mFrame='
   adb -s "$serial" shell dumpsys package com.yohuadan.bj40launcher | grep -E 'versionName|versionCode'
   adb -s "$serial" shell dumpsys package com.autonavi.amapauto | grep -E 'versionName|versionCode'
   adb -s "$serial" shell pm list packages -u | grep -Ei "tencent|wecar|suixing|navi|map|tai"
   ```
