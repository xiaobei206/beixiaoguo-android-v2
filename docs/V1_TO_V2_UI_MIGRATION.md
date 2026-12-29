# V1 → V2 UI 与菜单移植对照

目的：把“V1 的独立 UI 文件是否真正被读取、适配和迁移”变成可以逐项验收的工作，不再只检查 V2 是否存在一个名称相似的页面。

对照基线：V1 的 main 与 V2 的 main（源码审查快照 2026-12-29）。本表反映代码结构检查，不是像素级截图对比结果。**“有对应文件”不等于“V1 全部布局、菜单、交互和状态已移植”。**

## 手机端页面对照

| V1 文件 | V2 对应文件 | 当前源码观察 | 状态/下一步 |
|---|---|---|---|
| app-mobile/.../ui/CommonUi.kt | app-mobile/.../v2/ui/CommonUi.kt | 规范化源码内容高度接近 | 已复用大部分通用组件；仍需确认卡片/字体/间距视觉 |
| app-mobile/.../ui/Router.kt | app-mobile/.../v2/ui/RouterV2.kt | 路由模型结构高度接近 | 对照底部导航、重复点击、返回栈、开详情/返回 |
| app-mobile/.../ui/Theme.kt | app-mobile/.../v2/ui/ThemeV2.kt | Theme 实现已有适配和结构变化 | 对照明暗主题、播放器主题、颜色/圆角/状态栏 |
| app-mobile/.../ui/CatalogScreens.kt | app-mobile/.../v2/ui/CatalogScreens.kt | V1 约 984 行，V2 约 577 行；逻辑与页面结构差异明显 | 重点验收排行榜、新剧、搜索、过滤、热搜/联想、历史卡片及空/错状态 |
| app-mobile/.../ui/FeedScreen.kt | app-mobile/.../v2/FeedScreen.kt + FeedViewModel.kt | V2 文件更长，采用 V2 状态/播放接线；本轮已修复频道条浅色模式可读性并为 seek 加节流/拖动起点基准 | 待截图/实机验证竖向翻页、右侧操作栏、进度条、标题/标签、纹理、加载状态和 seek 手感 |
| app-mobile/.../ui/PlayerScreen.kt | app-mobile/.../v2/ui/PlayerScreenV2.kt | V1 约 1228 行，V2 约 1105 行；结构不同；已增加紧凑顶栏、视频区外选集条、菜单 pin、快捷倍速、watched 标记和 seek 预览/切集动画；近期修复 Feed 所有权、seek 最新状态/竖横屏真帧、暂停态 seek 即时发布进度、Media3 播放/暂停/ENDED/FAILED 同步、缓冲 UI 状态，以及仅真实播放时保持屏幕常亮 | Run #133 / alpha.7 仅是历史自动化证据，不能当作当前 HEAD 的验收。仍需使用最新与 HEAD SHA 匹配的 CI APK 在手机实测暂停 seek、长拖动、快甩/回滑无声音串集、音频焦点及暂停/播完后的屏幕状态 |
| app-mobile/.../ui/PlayerVisualComponents.kt | app-mobile/.../v2/ui/PlayerVisualComponentsV2.kt | V1 约 705 行，V2 约 225 行，组件覆盖方式有较大差异 | 对照播放统计图、网络/缓冲指标、弹幕和 seek 预览；确认没有因为简化而丢失目标能力 |
| app-mobile/.../ui/SeriesScreen.kt | app-mobile/.../v2/ui/SeriesScreenV2.kt | V1 约 467 行，V2 约 208 行，页面组织不同 | 对照详情资料、简介展开、动作按钮、分季、分集分页/网格、不可播状态、返回播放器 |
| app-mobile/.../ui/AboutDialog.kt | app-mobile/.../v2/ui/AboutDialogV2.kt | 已增加分层应用图标和信息行布局 | 仍需对照 V1 样式、许可证入口与小屏显示 |
| app-mobile/.../ui/CastHandoffDialog.kt | app-mobile/.../v2/ui/CastHandoffDialogV2.kt | 找到对应 V2 弹窗 | 检查发现设备、发送/接收、确认和错误/超时提示 |
| app-mobile/.../ui/DiagnosticsCenterDialog.kt | app-mobile/.../v2/ui/DiagnosticsCenterDialogV2.kt | 操作按钮改为分组布局，增加手机诊断收件箱发送入口 | 对照自检、诊断输出、失败重试、发送回执和隐私脱敏 |
| app-mobile/.../ui/DiagnosticsInboxDialog.kt | app-mobile/.../v2/ui/DiagnosticsInboxDialogV2.kt | 找到对应 V2 弹窗 | 对照收件箱项目、查看/复制/处理动作、空/错状态 |
| app-mobile/.../ui/PlaybackLabDialog.kt | app-mobile/.../v2/ui/PlaybackLabDialogV2.kt + PlaybackLabAdvancedControlsV2.kt | 已包含 Wi-Fi/移动数据独立偏好、草稿/应用、预热/双槽首帧、队列提前量、倍速/清晰度、RAM 与非受保护媒体闪存策略、媒体正文预取、首页预热/冷启动快照、实时统计和清理入口；Core v1.0.2 原生 per-stream Range cache 上限也已接入真实 ABI，并纳入独立网络配置/诊断。 | 源码覆盖面已存在；仍需以当前 CI 核验新增 Core Range 设置的持久化/构建，再对照 V1 控件入口、默认值和错误提示进行视觉/交互实测；不能因为 UI 源码存在就标记真机 PASS |
| app-mobile/.../ui/SearchInPlayerDialog.kt | app-mobile/.../v2/ui/SearchInPlayerDialogV2.kt | 找到对应 V2 弹窗 | 对照播放内搜索、结果/选择、返回播放器和状态隔离 |

注：以上路径为便于读者定位而省略中间包目录；完整路径以仓库实际源码为准。

## TV 端审计收口更新

V2 已修复控制栏方向键劫持、TV 搜索游标续页、诊断发送与不可播分集跳过；诊断覆盖层使用独立 Dialog Window、控制栏显示时请求播放/暂停按钮焦点、首页选集进入全屏并提示无可播放分集；全屏常亮绑定真实播放态。Run #133 / alpha.7 仅是历史证据；当前 TV 构建需以与 main HEAD SHA 完全一致的 CI run 为准。仍需真实 TV/接收手机测试诊断焦点/返回、选集和不可播状态、快速 seek、加载中退出、设备发现与发送成功/失败。

## TV 端对照

V1 当前主要入口包括 app-tv/.../BeixiaoguoTvApp.kt、TvActivity.kt；V2 采用更独立的 TV v2 结构，包括：

- app-tv/.../v2/BeixiaoguoTvApp.kt
- app-tv/.../v2/TvActivity.kt
- app-tv/.../v2/TvScreen.kt
- app-tv/.../v2/TvViewModel.kt
- app-tv/.../v2/TvDanmakuLayer.kt

这是结构性重构，不能按文件名一一对应来判定迁移完成。必须对照实际功能检查：主页/精选、搜索、排行榜、新剧、作品/分集、播放 OSD、播放列表、控制栏自动隐藏、方向键与确认/返回、焦点恢复、弹窗焦点、播放速度/清晰度/诊断、接力行为。

## 每个页面必须检查的内容

对每个上表中的页面执行同一套流程：

1. 在 V1 中记录所有控件、菜单项、默认值、进入条件、回调和返回路径。
2. 在 V2 中对照同样的条件，确认不是只有静态控件而没有实际动作。
3. 记录有意变更：只有当 V2 架构、安全或平台差异确实要求变化时，才把不一致列为“设计差异”；必须写明原因。
4. 手机在同一分辨率/系统字体比例/明暗主题下截取同状态截图；TV 在相同分辨率与遥控器操作步骤下录制屏幕或逐项记录。
5. 对交互控件做正向和错误路径测试：加载中、空数据、API 错误、重复触发、返回、旋转/生命周期恢复。
6. 填写验收记录：V1 行为、V2 实际行为、差异、是否接受、证据链接、关联 commit SHA。

## 不可直接判定通过的情况

- 只因为 V2 有同名文件、Composable 或菜单按钮；
- 只因为 Android CI 通过；
- 只对比源代码行数；
- 只通过静态截图，但没有确认菜单入口和回调；
- 用 V2 的新设计覆盖了 V1 功能，却没有明确记录这是有意变更；
- 未测试返回、失败、加载、空状态及播放器状态保留。

## 验收记录模板

| 页面/组件 | V1 参考 | V2 检查点 | 结果（PASS/FAIL/BLOCKED） | 证据/commit SHA | 差异与后续 |
|---|---|---|---|---|---|
| 示例：播放器选集 | 文件与控件名 | 分段、当前集、选择后状态、返回 | 未测试 | — | 待执行 |

本文件中的“当前源码观察”不代表上述各项已经 PASS。完成后逐行更新结果，不能一次性把整个页面标记通过而不保留差异记录。
