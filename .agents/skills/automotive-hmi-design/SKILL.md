---
name: automotive-hmi-design
description: 设计或评审 BJ40 华阳车机 mobile 桌面的视觉层级、截图、卡片、壁纸、触控与超宽屏适配。用于原生 View 和 Canvas 的 HMI 设计，不用于 AAOS 模板。
---

# BJ40 车机界面设计

先确认用户要方案、截图评审还是实现。仅评审时标出问题位置、影响和建议，不改代码。以仓库 AGENTS.md 和当前源码为准，docs/bj40-*-current.png 与 mockup 只作历史参考。

## 从窗口推算可用空间

- 区分物理全屏 1920×720 与应用窗口 1740×720。只有确认截图含左侧 180px 原厂 DockBar 时，才从图上横坐标减去 180 转成窗口坐标。布局从窗口原点开始，避免二次留白。其他设备根据实际窗口和密度计算。
- 在 mobile/src/main/java/com/example/car/MainActivity.kt 的 createHomeView 核对前景边距和页头。当前内容宽约为窗口宽减左右各 36dp，高为窗口高减 20dp、88dp 和 24dp，先换算为 px。用剩余空间分配权重，检查较窄窗口、字体放大和长中文歌名，优先压缩装饰与间隔。
- 点击区按可点击父 View 核算，检查相邻按钮、边缘误触和按压反馈。滑动测试覆盖卡片与空白区，水平翻页、轻触和纵向滚动应互不干扰。

## 按页面定位

- 经典页从 createClassicContent 进入。导航整卡保留 navigation_card 和高德点击行为。路线装饰、车图和极光背景查 DashboardVisualViews.kt。按尺寸缓存绘制对象，避免逐帧创建路径或解码壁纸。
- 音乐页查 MusicPage、MusicTheme 和 PlayerWaveform。对照长歌名、缺封面、无歌词、播放队列和主题选择状态，验证拖动进度与左右翻页互不冲突。
- 分别检查亮暗壁纸下的数字、次要标签与图标对比，静态截图不能证明日照可读性。需要实测时列出驻车检查项。

交付时说明所用窗口、密度和页面状态。实现改动后按 AGENTS.md 验证，交互用 LauncherUiTest 覆盖，比较同一状态的前后截图，区分推算与实测。
