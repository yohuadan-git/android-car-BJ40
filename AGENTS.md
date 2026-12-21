# AGENTS.md

## 项目概览

本仓库是一个 Android 车载应用，包含三个 Gradle 模块：

- `mobile`：面向 Android 9 华阳车机的轻量 Launcher，使用 Android 原生 View。物理屏幕为 1920×720，左侧原厂 DockBar 占用 180px，应用实际内容区为 1740×720。
- `automotive`：Android Automotive OS 打包目标，通过 `CarAppActivity` 启动。
- `shared`：Android 库，包含共用的 Car App Library 服务、会话、页面和车载应用描述文件。

`mobile` 当前是独立的桌面应用，不依赖 `shared`；`automotive` 仍依赖 `shared`。Launcher 逻辑放在 `mobile`，Car App Library 模板逻辑放在 `shared`。

`mobile` 主内容区左滑从经典页进入音乐页，右滑返回。`LayoutModeStore` 兼容旧值 `DRIVING_DASHBOARD`，未知值和音乐页关闭时回退经典页。保留经典页及原厂返回入口。应用抽屉以第三方应用为主，当前显式允许 Android 设置，其他原厂能力使用已确认的专用快捷入口。

导航卡片使用本地路线装饰，点击打开外部高德，可被动显示有效引导广播。保留超时回退。除非用户明确改变轻量化方向，不加入地图 SDK、定位或联网依赖。仪表诊断仅观测，不把外部广播转发给车辆服务。

## 项目交接

- 接续开发先读 [项目交接](docs/HANDOFF.md) 的当前状态和优先事项，涉及实车时再查 [实车环境与接口](docs/DEVICE.md)。按需核对源码和工作区，旧截图、设计稿与历史日志仅作参考。
- 功能、验证结果或阻塞发生实质变化时，同步更新交接文档对应条目、日期和下一步。接口变更补充证据、固件范围和失败回退。区分代码已实现、设备已验证与待验证，记录脱敏结论。
- 长任务按 `token-saver` 在阶段切换时保存精简进度，压缩后从最近的未完成项继续。项目钩子按会话实际可用窗口的 70% 同步 `.codex/config.toml`。若钩子尚未获信任，长任务开始或切换模型后按技能说明运行 `context_limit.py --sync`，不沿用手算常数。

## 构建与验证

在仓库根目录中使用项目自带的 Gradle Wrapper 执行任务，不要假定系统已经全局安装了特定版本的 Gradle。

- 构建所有 Debug 变体：`./gradlew assembleDebug`
- 构建单个目标：`./gradlew :mobile:assembleDebug` 或 `./gradlew :automotive:assembleDebug`
- 运行本地单元测试：`./gradlew testDebugUnitTest`
- 运行单个模块的单元测试：`./gradlew :mobile:testDebugUnitTest` 或 `./gradlew :automotive:testDebugUnitTest`
- 运行静态检查：`./gradlew lintDebug`
- 仅在模拟器或设备可用时运行设备测试：`./gradlew connectedDebugAndroidTest`

对于范围较小的改动，先运行最相关、范围最窄的任务。在条件允许时，交付前再运行 `./gradlew assembleDebug testDebugUnitTest lintDebug`。如果因为缺少 SDK、模拟器、Automotive 宿主或其他本地依赖而无法执行检查，需要明确说明。

## 源码约定

- Kotlin 使用 `gradle.properties` 中配置的官方代码风格；采用四空格缩进和符合 Kotlin 惯例的命名方式。
- Java 和 Kotlin 当前以 Java 11 为编译目标。除非有意同步更新所有受影响模块，否则不要引入需要更高 JVM 版本的 API 或语言配置。
- `mobile` 以冷启动和低内存占用为优先，使用 Android 原生 View。不要在启动路径加入网络、数据库扫描、车辆私有服务绑定或重量级框架；应用扫描、图标加载和媒体连接应放到首帧之后执行。
- 保留原厂 DockBar，不尝试停止、遮挡或替换它；桌面布局必须适配系统分配的 1740×720 窗口，并保持对其他宽度的自适应能力。
- Car App Library 页面应放在 `shared` 中。在 `Screen.onGetTemplate()` 中构建模板；当页面状态变化且需要宿主重新获取模板时，调用 `invalidate()`。
- 新增面向用户的文本时，应使用字符串资源，不要新增硬编码文本。当前共用车载模板仍是基础结构；完善资源归属时应有意识地设计，避免在不同目标中重复字符串。
- Launcher `mobile` 使用正式包名 `com.yohuadan.bj40launcher`；Car App Library 共用代码继续保持在 `com.example.car.shared` 下。不要在未迁移所有受影响配置和签名时再次修改包名。
- 新增依赖和插件时，优先在 `gradle/libs.versions.toml` 中定义版本目录别名，并集中管理依赖版本。
- 保持各构建文件现有的脚本语言：根项目、`mobile` 和 `automotive` 使用 Kotlin DSL，`shared` 使用 Groovy DSL。

## Android 车载要求

- 将 `shared/src/main/AndroidManifest.xml` 视为 `automotive` 最终应用的一部分，其中的 `CarAppService` 声明和 Car API 元数据会合并到该应用中；不要将它重新合并到独立 Launcher `mobile` 中。
- 保留 `mobile` 清单中的 `MAIN + HOME + DEFAULT` 桌面入口，以及 `automotive` 清单中的 Automotive OS 特性、元数据和 `CarAppActivity` 入口。
- 修改声明的车载应用类别时，应同步更新服务的 intent filter，并确保应用模板、权限和应用商店声明符合该类别的要求。
- `HostValidator.ALLOW_ALL_HOSTS_VALIDATOR` 适合开发环境，但不是生产环境的安全信任策略。不要将其视为可安全用于生产；发布版本应使用宿主白名单。
- `automotive` 中的模板应用应遵守车载宿主的驾驶分心限制；`mobile` Launcher 的变更应重点实测倒车影像、空调弹窗、方向盘按键、休眠唤醒和系统 Home 回退行为。

## 测试要求

- 为业务逻辑和结果确定的模板行为新增或更新本地测试。
- 对 `mobile` 中有实际意义的桌面交互，在 `mobile/src/androidTest` 中添加 UI 测试，并优先在 1920×720、API 28 的实车或等效设备上验证。
- 当行为依赖 Android Framework 或车载宿主集成时，添加相应的设备测试覆盖。
- 按测试类和断言判断覆盖。`mobile` 的 ExampleUnitTest.kt 和 ExampleInstrumentedTest.kt 已包含 LayoutModeTest 和 LauncherUiTest，需保留实际行为覆盖。
- 不要为了让检查通过而弱化断言、广泛禁用 lint，或删除必要的清单声明。

## 变更规范

- 变更应保持聚焦，避免无关的格式调整或生成文件改动。
- 不要提交 `local.properties`、`.gradle`、构建产物、IDE 工作区状态、签名材料或密钥。
- 修改清单或会向清单贡献组件的依赖时，应检查最终合并后的清单。
- 如果 Android Auto 与 Android Automotive OS 的行为发生不同变化，应明确说明两者的差异。
- 保留工作区中已有的用户改动，不要使用破坏性的 Git 命令清理这些改动。
