# 项目状态与完成度

检查日期：2026-12-30。当前 `main` 已集成 Core V2 正式 Release `v1.0.3`；手机与 TV 开发版本升至 `2.0.0-alpha.28` / versionCode `28`。Core v1.0.3 为无请求体的 GET/HEAD 提供一次有界的新 HTTP/1.1 连接恢复，并区分发送/重试/响应体错误阶段；Android 端不再叠加通用重试，改为切网和手动重试前重置 Core 网络池，首页展示脱敏后的细分失败原因，自检热搜可作为详情检查的备用样本。播放器修复包括双槽交接的 READY/首帧门槛可选化、`System.nanoTime()` 切槽耗时、180 秒前缓冲/60 秒回看缓冲、下一集预取索引修复、DirectByteBuffer 预算上限调整及预取 8s/15s 超时、活跃槽黑底和统一选集控件、Stats 高频扫频与按引擎精简状态。播放实验室现在按移动数据/Wi-Fi 分别持久化两种互斥缓存引擎：Rust 核心直驱使用 0–8 MiB/流原生 Range 缓存并关闭 Kotlin RAM/视频闪存；DirectRAM 自动关闭 Core Range，使用 64–8192 MiB 目标的堆外内存配置，旗舰预设为 6144 MiB、双核接力、正文 0 写盘、预取 20 集与首页明文片头。源码、CI、真机结果仍分开记录：最新主线的 [Android V2 CI](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/workflows/android-ci.yml) 必须精确匹配待验收 SHA；设备播放、切网、内存压力、TV 遥控器焦点和签名 Release 尚未因这些提交自动获得 PASS。

## 历史审计快照（2026-12-29；以下 alpha.9/alpha.7 记录不代表当前 HEAD）

检查日期：2026-12-29。当前搜索请求修复代码基线：`e800d4c6585a8ba09ffce8b3b42b53a42deca08d`，手机与 TV 默认版本同步升至 `2.0.0-alpha.9` / versionCode `9`。alpha.8 UI/行为修复已由 [Android V2 CI Run #138](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52485080507) 全绿。alpha.9 修复了 SearchCatalogWithOptions 参数命名不匹配：搜索页面改走 ABI 已能正确接收 query/cursor 的 SearchCatalog 操作；错误提示增加 URL 与凭据脱敏。alpha.9 的 CI 在该历史审计快照中待核验，手机/TV 真机回归仍须单独执行。

## 本轮修复范围（待 CI / 真机验证）

- 热搜解析不再按原始数组长度选榜单，而是先解析每个候选数组；补充旧版嵌套响应、空壳 tab 与结构摘要测试。
- 热搜空榜时输出脱敏结构摘要，并优先使用 ShortRank 的真实排行作为可见降级；不再把空前缀搜索建议当成热搜排行。
- 播放实验室新增 Wi-Fi/移动网络自动配置切换、草稿编辑与“应用参数”、双槽首帧预解码开关、无缝队列开关和提前量、中文代理/内存状态面板，维护操作从「我的」与播放器两个入口接通。
- 首页进入正片优先复用原 Feed TextureView，竖屏不创建第二纹理；返回首页尝试原流回交。屏幕旋转、换剧、切集等路径需要在真实手机做专项回归。

## 当前结论

V2 的工程结构、Core V2 接入、单测和 APK 自动构建已有可用基础；手机及 TV 代码都覆盖了相当多的页面和播放功能。但不能根据文件数量、成功编译或先前的里程碑百分比，就断言功能与 UI 已全部交付。当前仍缺少系统化的 V1 UI 差异验收记录、手机/TV 真实设备测试报告，以及签名 Release 证据。

## 状态口径

| 状态 | 定义 |
|---|---|
| 源码已实现 | 当前代码能找到对应逻辑；可能仍有边界缺陷 |
| CI 已通过 | 最新成功 run 的 head SHA 必须等于被审查的 commit SHA |
| 待验收 | 缺少足够自动化或实体设备证据 |
| 未完成 | 存在明确的实现、接线、设备或发布闭环缺口 |
| 已交付 | 实现、CI、目标设备验收、打包/分发证明均有可追踪证据 |

不要把“95%”“90%”等没有逐项可复核依据的百分比作为本文件中的当前完成率。本仓库此前 README 的 M2 94%、M3 90% 是旧一轮收口前的审计估算，不是这次全仓复审结果。

## 里程碑状态

| 领域 | 当前判断 | 有证据的内容 | 仍需完成 |
|---|---|---|---|
| M1：Core/基础架构 | 基础建设已完成，持续回归验证 | ABI v2 接入、固定 AAR 获取与校验、目录/本地库/播放协调、CI | 更改 Core 合约时补契约测试与版本锁定 |
| M2：手机体验 | 实现中，待功能与 UI 验收 | 手机 Feed、目录/搜索/榜单/新剧、详情、播放控件、诊断与更新等文件存在；单测及 APK 构建通过 | V1 独立 UI 和菜单逐项比对；播放、导航、生命周期、性能和实机体验验收 |
| M3：TV/接力 | 实现中，待目标设备验收 | 独立 TV Activity/Screen/ViewModel、播放控件和诊断/接力代码存在；TV Debug APK 可构建 | 遥控器焦点、自动隐藏、选集/清晰度/速度、TV 播放、双向局域网接力实机验收 |
| 正式发布 | 未闭环 | release workflow 已定义签名校验、APK、provenance、license 和 SHA256SUMS 生成步骤 | 验证 secrets、真实成功的签名 release、安装/升级、应用内更新 |
| 文档与交接 | 本次补齐基础框架 | 文档导航、交接、状态、UI 矩阵、设备清单、下一阶段计划新增 | 每次真实验收后填入结果、SHA、日志链接，保持同步 |

## 历史自动化证据（不代替当前 HEAD CI）

[Android V2 CI Run #133](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52471991996) 的 `head_sha` 精确匹配历史 alpha.7 源码 `291dbc8cc5b548ee5670b45602775715d2852edb`。它只证明该历史提交的自动化结果，不得作为 alpha.17 / Core v1.0.2 当前构建的 CI 证据：

- 获取并校验当时固定的 Core V2 AAR 与 provenance；
- 执行单元测试；
- 构建手机 Debug/Release（Release 产物不代表已签名）和 TV Debug APK；
- 暂存构建证据并上传 APK/Core provenance。

更早的 `fa0b5027...` / Run #100 已不是当前基线，不应拿来替代最新代码的 CI 结论。CI 成功只证明自动化构建/测试通过，不证明实体手机/TV 的画面、焦点、播放接力或生命周期已验收。

## 本轮审计修复摘要（源码已提交；不等于实机 PASS）

- **Feed/全屏播放器所有权（P0）**：全屏打开或 Feed 不可见时，Feed 的纹理更新、分页切集、预制媒体应用和 `ensureWindow()` 不再抢回活跃播放器；关闭全屏只在 Feed 仍可见时恢复推荐流准备。快速连点详情会取消旧加载任务；Feed 分页过滤“不感兴趣”条目。
- **seek 预览资源与手势（P0）**：Feed 和全屏预览避免同步回收 Compose 正在绘制的 Bitmap；`pointerInput` 通过 `rememberUpdatedState` 读取最新纹理、进度与回调，竖屏/横屏按 144×256 / 192×108 抓帧；Feed 仅在拖动时抓帧并在退场复位 scrub。全屏 seek 与接力失败恢复使用显式 resume。第三轮新增暂停态 seek 立即发布位置、切集立即发布新集时间，避免进度圆点/时钟弹回旧值。
- **接力与诊断生命周期（P0/P1）**：播放器和“我的”页临时 NSD 发现服务由 `DisposableEffect` 兜底关闭；诊断接收使用稳定 deviceId key，诊断服务跳过无意义的 `device_info` TCP 探测，并在 service label 中加入手机型号。第三轮新增公共 `DiagnosticsSanitizerV2`，双端导出/复制/局域网发送前递归清除 URL、token、Cookie、授权 Header、签名字段等，并加入单测。
- **诊断状态和播放实验室（P1）**：播放实验室打开时自动读取诊断；诊断报告中增加双播放器池状态字段；TV 诊断发送回执与播放接力消息分离。
- **TV 播放与交互（P0/P1）**：picker/seek 期间保护控制栏自动隐藏；自动连播/上下一集跳过不可播分集；自动播放详情失败有播放错误。第三轮让暂停态 seek 走绝对目标位置、切集即时刷新时间；第四轮将诊断弹窗改为独立 `Dialog` Window、控制栏可见时请求播放/暂停按钮焦点、首页选集进入全屏，并为无可播放分集提供明确错误；TV 按主页键时先同步静音。
- **分页/偏好/界面恢复（P1/P2）**：Feed 仅在频道或首条卡片变化时恢复 pager，分页增量不会强行拉回上一页；播放器实验室的短清晰度标签按 quality/definition/label 匹配并传入 Core 选项；详情页展示起播失败，退出全屏恢复原屏幕亮度；准备好的下一条优先提升 warmup slot。
- **推荐流切页声音串集（P0）**：切页未命中 warmup 且当前 activeKey 不等于新卡片时，立即停止旧 active slot；`PlayerViewModel.stopActiveIfBound()` 同步清空 position 与播放态，避免回滑、快甩和弱网下旧声音/进度覆盖新卡片。缓冲期 UI 区分实际暂停与 BUFFERING。
- **播放器状态、画质和重试稳定性（P1）**：DualPlayerPool 监听 `onIsPlayingChanged` / `onPlayWhenReadyChanged`，快照暴露实际播放状态；自动连播与 Feed 预加载透传当前画质，短标签命中时不重复切编码；榜单/新剧重试由 `reloadKey` 驱动正常加载 effect，详情换作品清空旧起播错误并提供重试；Stats for nerds 复用诊断脱敏并仅显示数组计数。最后一项收口将全屏 `keepScreenOn` 绑定到真实 `isPlaying`，暂停、ENDED、FAILED 时释放常亮标记。
- **历史版本和验证**：以下是 alpha.9 阶段的源码修复摘要，仅用于追溯此前变更；它不表示当前 Core 版本、应用版本或当前 CI 状态。手机/TV 真机验收仍需另行记录。

自动化通过后仍须按 [DEVICE_VALIDATION.md](DEVICE_VALIDATION.md) 在真实手机和 TV 上验证正片所有权、长时间拖动 seek、快速切集、局域网发现/发送和遥控器焦点；不得把 CI PASS 写成设备 PASS。

## 当前源码功能覆盖（不是实机通过声明）

| 功能区域 | 当前代码可见内容 | 验收判断 |
|---|---|---|
| 手机主壳/路由 | MobileShellV2、RouterV2 | 待导航与返回行为验收 |
| 推荐/Feed | FeedScreen、FeedViewModel | 待快速上下滑、纹理生命周期、状态和性能验收 |
| 榜单/新剧/搜索/历史 | CatalogScreens | 待空结果/网络失败/分页/搜索状态验收 |
| 详情/分集 | SeriesScreenV2 | 待逐项比对 V1 详情与分集行为 |
| 播放器/选集/seek/统计 | PlayerScreenV2、PlayerVisualComponentsV2、PlayerViewModel | 待媒体样本、连续播放、切集和控件交互验收 |
| 弹窗/诊断/接力 | About、CastHandoff、DiagnosticsCenter/Inbox、PlaybackLab 等 V2 组件 | 待所有菜单入口、按钮副作用和失败路径验收 |
| TV 页面/播放 | TvScreen、TvViewModel、TvActivity | 待遥控器与目标 TV 实机验收 |
| 本地数据/更新 | LibraryStoreV2、AppUpdater 及更新接收器 | 更新单测并不等于真实下载、安装和版本升级已通过 |

## 当前主要风险

1. **UI 移植风险**：V2 同名或相近页面与 V1 的源码长度/结构有明显差异；这种差异可能是有意重构，也可能遗漏行为。需要 UI 对照表与视觉验收，不能仅凭代码量下结论。
2. **实机未知**：目前没有在 V2 文档内保存手机/TV 目标设备的可追踪测试记录。
3. **Android 签名发布仍需证据**：Core v1.0.2 已有正式 Core Release；Android V2 的签名 APK release、signing secrets、安装/覆盖升级和应用内更新是否成功，仍必须以对应 Android Release 工作流及设备实测确认。
4. **交接风险**：缺少统一的“当前状态→下一步→验收证据”登记。此目录提供起点，但每次设备验收之后仍要维护。
5. **Core 能力边界**：取消单个任意目录请求、动态调整 metadata Range cache 等接口缺口，以 [CORE_V2_GAPS.md](../CORE_V2_GAPS.md) 为准，不要用 V1 hack 掩盖。

## 验收完成的最低定义

某功能只有在以下证据齐全后，才可标记“已验收”：

- 对应源码 commit SHA；
- 与该 SHA 精确匹配的成功 CI（如适用）；
- 测试步骤、预期与实际结果；
- 手机/TV 型号、系统版本和 ABI（涉及实机时）；
- 失败时的脱敏日志与复现步骤；
- 未覆盖的边界和后续动作。


## 14. alpha.28 审计收口（2026-12-30）

- [ ] 当前源码包含 Feed 断点续播保护、DirectRAM 已缓存剧集跳过、未知长度预取上限、切槽诊断字段、实际 Core Range 上限、全屏双槽遮罩、网络句柄切换重置及统一目录错误脱敏。
- [ ] 播放实验室引擎选择固定在网络模式选择之后，设置区独立滚动，反馈/恢复默认/应用栏固定；DirectRAM 档位采用 15 个离散值，切集策略按需展开。
- [ ] 新增 RamByteCache 整集覆盖、CatalogErrorSummary 脱敏及 DirectRAM 离散档位映射单测；必须以最终 commit 对应的 Android V2 CI 结果确认测试与 debug/release/TV 构建。
- [ ] alpha.28 的手机/TV 真机画面、连续切集、Feed 断点、无 Content-Length 预取、切网、内存压力和运行时诊断仍需设备验收；CI 通过不等于真机 PASS。

## 2026-12-31 full closure implementation
The v1.0.8 source pass adds mobile PiP, safe MediaSession forwarding, screen-off fullscreen continuity, Core-ABI-backed follow-up scanning, validated beixiaoguo deep links, session restoration, and regression fixes for prefetch, season navigation, long-series segment sync and not-interested audio stopping. It does not change Rust Core or fabricate JNI calls. Test/build/release results must be recorded against exact commit SHAs; physical-device acceptance remains separate.
## 2026-12-31 v1.0.8 release result
正式版 `v1.0.8` 已发布，源代码 SHA `b43c86ce5843645534773634de90749c659c0d4b`。精确 SHA 的 [Android CI](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52896342871) 与 [签名 Release 工作流](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52897192959) 均成功。手机/TV APK 已完成签名校验并上传；下载链接和 SHA-256 在 `docs/HANDOFF.md`、`docs/IMPLEMENTATION_HANDOFF_2026-12-31.md` 与 [Release 页面](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/tag/v1.0.8)。本次只证明自动测试、构建与签名；PiP、真实熄屏接力、进程死亡恢复等设备专项仍需按 `docs/DEVICE_VALIDATION.md` 实测。

## Current closure: v1.0.9

当前修复工作以 v1.0.8 正式版为基线，逐项收口 MediaSession 能力 URL 泄漏、冷启/深链接/后台播放竞态、旋转与弹幕 UI、PiP/TV 生命周期和持久化容错。具体状态见 [实施交接](IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md)。
