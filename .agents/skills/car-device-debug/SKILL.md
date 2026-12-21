---
name: car-device-debug
description: 用 ADB、logcat、截图和性能数据排查 BJ40 桌面在华阳实车或 API 28 模拟器上的异常，验证 Home、休眠、原厂弹窗与按键兼容性。
---

# BJ40 车机调试

先确认是分析已有材料、模拟器复现还是实车验证。按需查看仓库 adb_result/ 和 adb_result.txt 的时间与版本，历史记录不能证明当次运行结果。实车操作仅在安全驻车时进行，保留原厂桌面、DockBar 和现有默认 HOME。仅诊断时不清数据、不改权限或默认桌面、不注入车辆信号。

## 建立可复现基线

运行 adb devices -l，选择已授权且与任务匹配的目标。多设备无法区分时询问。设置 serial 为选定序列号，再按需执行以下只读命令。

```sh
pkg=com.yohuadan.bj40launcher
adb -s "$serial" shell getprop ro.build.version.sdk
adb -s "$serial" shell wm size
adb -s "$serial" shell wm density
adb -s "$serial" shell dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp|bj40launcher|mFrame='
adb -s "$serial" shell dumpsys package "$pkg" | grep -E 'versionName|versionCode'
```

核对实际窗口和前台包。需要部署且已获授权时从根目录运行 ./gradlew :mobile:assembleDebug，确认 APK 的包与签名兼容后使用 adb -s "$serial" install -r 指定 APK。签名冲突时保留原应用。显式启动组件为 com.yohuadan.bj40launcher/.MainActivity。singleTask 可能复用进程，am start -W 返回值需结合启动前 PID 和日志解释，不能直接标作冷启动。

## 按问题取证

- 交互复现可结合 $android-emulator-qa。用 UI 树定位 page_container 和 navigation_card，检查左滑、右滑、点击高德、失败反馈和重新进入。LauncherUiTest 使用替身验证调用，外部高德是否真正打开需另查前台包。仅在选定的测试设备运行设备测试，注意测试安装可能影响桌面状态。
- 性能可结合 $android-performance。固定同一设备、版本、壁纸和动作，分别采集启动、切页或唤醒。用 adb -s "$serial" shell dumpsys gfxinfo "$pkg" framestats 和 adb -s "$serial" shell dumpsys meminfo "$pkg" 比较帧耗时与 PSS。记录采样窗口，排除旧帧。API 28 先确认追踪能力，不支持时报告缺口。
- 异常记录复现时间、前后台切换和进程变化。按需用 logcat -d -t 300 截取近期日志，筛选崩溃、ANR、ActivityManager 与目标包。截图用 adb -s "$serial" exec-out screencap -p 重定向到本次临时目录。分享前遮蔽通知、定位、设备标识与车辆信息。
- 实车回归由现场人员在安全条件下操作。核对系统 Home、原厂返回入口、空调弹窗和倒车影像的优先显示及退出恢复、方向盘媒体键是否重复响应、休眠唤醒后页面和媒体会话及导航监听是否恢复。模拟器无法确认原厂行为。

按问题列出设备环境、复现步骤、预期、实际、证据与未验证项。没有设备时可分析已有日志和测试，明确哪些结论仅为推断。
