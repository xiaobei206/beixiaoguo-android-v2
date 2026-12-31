# Android V2 开发交接说明

更新基线：2026-12-30。当前 main 已接入 Core v1.0.2，并补回若干 V1 行为缺口；此文档记录工程入口、自动化状态和仍需要目标设备证据的项目。

## 1. 项目目标与边界

- 仓库：xiaobei206/beixiaoguo-android-v2。
- 目标：独立的 Android 手机与 TV 客户端；Android 播放/业务 Core 的唯一 Rust 入口是 beixiaoguo-core-rust-v2 的真实 ABI v2 Kotlin 绑定。
- V1 是外围功能和 UI 行为的参考；不能把 V1 的单代理槽、全局播放锁或旧 HTTP callback 架构搬回 V2。
- 本轮当前功能基线：手机与 TV 默认开发版本同步升至 `2.0.0-alpha.17` / versionCode `17`。Core AAR 获取脚本默认解析最新稳定正式 Release，验证 GitHub SHA-256 digest 与 `SHA256SUMS.txt`，并记录精确 Core tag/source SHA/AAR digest；当前最新稳定 Core 为 `v1.0.2`，已把原生 Range 缓存容量控制接入播放实验室、Wi-Fi/移动数据配置和运行状态诊断。近期还补回详情简介展开/空分集分段提示、目录续页重试与过期回包隔离、最近设备接力结果持久化与 Stats for nerds 缓存/预取指标。
- CI 证据必须使用与 main HEAD SHA 完全匹配的 [Android V2 CI](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/workflows/android-ci.yml) run。CI 成功表示单测/编译/产物流水线通过，不替代真实手机/TV 画面、播放、遥控器、接力验收。不要再把旧 Run #133 / alpha.7 当作当前基线。
- Android V2 的正式签名 Release workflow 已改为从成功 CI artifact 读取 Core provenance，再下载并核验同一个 Core tag/source SHA，避免 `latest` 更新造成正式包与 CI 依赖漂移。Release signing secrets、签名包安装/覆盖升级与应用内更新仍以实际工作流和目标设备结果为准。

## 2. 新接手者的第一步

1. 阅读 [项目现状](PROJECT_STATUS.md)、[V1→V2 UI 对照表](V1_TO_V2_UI_MIGRATION.md) 和 [下一阶段计划](NEXT_STEPS.md)。
2. 检查当前 main HEAD 与 Actions：必须选择 head SHA 完全一致的成功 run。
3. 若准备修 UI，先逐项确认 V1 页面布局、菜单、交互和状态变化，再改 V2；不要凭描述另画一套“类似版”。
4. 若涉及 Core 调用，先看 [CORE_V2_GAPS.md](../CORE_V2_GAPS.md)，并核对当前构建 provenance 指明的正式 Core tag 与真实 Kotlin ABI；默认是最新稳定正式 Release，复现实验可通过 `CORE_RELEASE=v1.0.2` 固定版本，不要猜测 JNI 方法。
5. 修改后运行本文构建命令，检查单测、APK 输出及完整 SHA；涉及播放、焦点、画面或接力时，补真实设备记录。

## 3. 目录与关键入口

| 模块 | 主要位置 | 职责/接手提示 |
|---|---|---|
| 手机应用入口 | app-mobile/.../v2/MainActivity.kt、BeixiaoguoMobileApp.kt | Activity 生命周期、根 UI 和导航入口；不要把 250 ms 播放进度流放到根节点订阅 |
| 手机页面壳与路由 | app-mobile/.../v2/MobileShellV2.kt、ui/RouterV2.kt | 页面容器、底部导航和路由状态 |
| 推荐流 | app-mobile/.../v2/FeedScreen.kt、FeedViewModel.kt | 竖向 Feed、视频/纹理显示、进度交互和 Feed 状态 |
| 播放器状态 | app-mobile/.../v2/PlayerViewModel.kt | 播放状态、协调器与 UI 间的状态桥接 |
| 播放器 UI | app-mobile/.../v2/ui/PlayerScreenV2.kt、PlayerVisualComponentsV2.kt | 全屏控件、选集、速度、seek 预览、播放统计与图表 |
| 目录/搜索/榜单 | app-mobile/.../v2/ui/CatalogScreens.kt | 排行榜、新剧、搜索、历史卡片等界面 |
| 详情 | app-mobile/.../v2/ui/SeriesScreenV2.kt | 作品详情与选集展示；需要对照 V1 清单逐项验收 |
| 诊断/接力弹窗 | app-mobile/.../v2/ui/Diagnostics*V2.kt、CastHandoffDialogV2.kt、PlaybackLabDialogV2.kt | 诊断中心、收件箱、局域网接力和播放实验工具 |
| TV 应用 | app-tv/.../v2/TvActivity.kt、TvScreen.kt、TvViewModel.kt | 遥控器交互、页面、播放控制、焦点及 TV 状态 |
| Core FFI | core-ffi/.../CoreV2Gateway.kt、CoreV2ClientProvider.kt | ABI v2 入口和真实方法封装 |
| 播放协调 | core-player/.../PlaybackOrchestrator.kt、DualPlayerPool.kt、SeamlessEpisodeQueueController.kt | 播放协调、双播放器池和连续播放 |
| 局域网接力 | core-player/.../HandoffProtocolV2.kt、LanHandoffNetworkV2.kt | 接力协议和网络层 |
| 数据与本地库 | core-domain/.../LibraryStoreV2.kt、CoreCatalogV2.kt | 本地状态持久化、目录模型与解析 |

以上路径中的 `...` 是省略的 Java/Kotlin 包目录，检索时请使用仓库内实际完整路径。

## 4. 固定 Core 与安全红线

- Core AAR 由 `bash scripts/fetch-core-v2-aar.sh` 下载；默认通过 GitHub Releases API 解析最新稳定正式版，核验 GitHub SHA-256 asset digest、`SHA256SUMS.txt` 与 AAR 必需 JNI 条目，并记录精确 tag/source SHA 到构建 provenance。
- 可用 `CORE_RELEASE=v1.0.2` 固定重现指定版本；CI artifact 保存本次解析结果，正式签名发布必须沿用精确源码 SHA 的 CI provenance，不能独立重新解析浮动 `latest`。Core ABI 能力与唯一未提供的细粒度操作见 [CORE_V2_GAPS.md](../CORE_V2_GAPS.md)。
- 不引入 `proxyMutex`、阻塞式 `Thread.sleep` 轮询、JVM HTTP 回调或围绕 Core proxy stream 的第二层 Kotlin 字节缓存。
- 不把 CENC 媒体、DRM key、代理能力 URL、Cookie、签名参数或敏感 Header 持久化、打印到日志。
- HTTP 明文只允许本地 loopback 代理；上游媒体和封面应使用 HTTPS，封面可先尝试 HTTPS 升级。
- 250 ms 进度流与低频 UI 状态分离；缓存/IO 有界、异步、可取消；不要删弱测试来换 CI 通过。
- Release 开启 R8/resource shrinking，并遵守 Core V2 GPL-3.0-only 依赖义务；组合 APK 不得声称“仅 MIT”。

## 5. 构建和验证命令

环境要求：JDK 17、Android SDK API 35、Gradle 8.9（由 workflow 或 Gradle wrapper/设置步骤提供）。

```bash
bash scripts/fetch-core-v2-aar.sh
./gradlew --no-daemon testDebugUnitTest
./gradlew --no-daemon :app-mobile:assembleDebug :app-mobile:assembleRelease :app-tv:assembleDebug
```

CI 构建的 Release APK 是 unsigned；TV Release 需要通过正式签名发布 workflow 验证，不要把 TV Debug APK 当正式包。手动构建后应确认产物路径、版本号、Core provenance 和依赖许可证文件。

## 6. 分支、提交与发布注意事项

- 主线工作默认以 main 为基准，先检查并比较其他分支，不要因为名字像“P0/P1 closeout”就假设该分支已合并或优于 main。
- 仅文档变化不应人为伪造应用功能已完成；源码版本/版本号变更应与实际应用源代码变更保持一致。
- 正式发布 workflow 需要 Release signing secrets，并要求 release tag 对应的源 SHA 存在成功的精确 SHA CI。
- 发布前检查许可证、签名验证、SHA256SUMS、Core provenance、应用内更新 manifest 和真实安装升级流程。
- 开发完成结论必须同时写明：commit SHA、匹配 CI URL/结论、设备型号与 Android API、测试项、日志/证据位置和未通过项。

## 7. 本轮审计收口（源码修复，不代表实机验收）

审计批次基线：用户提供的 2026-12-29 审计文本。前三轮收口了 Feed/全屏所有权、seek 位图与状态、暂停 seek、诊断脱敏、分页、质量偏好、详情错误、亮度恢复、warmup 和图标安全区。第四轮补上推荐流切页立即静音/清空旧进度、Media3 实际播放态、队列画质、TV 诊断独立窗口/焦点、无可播分集反馈和榜单/新剧 reloadKey 重试。最后一次回归把全屏 `keepScreenOn` 绑定到实际 `isPlaying`，解决暂停/播完/失败后残留常亮。版本升至 alpha.7。

这些描述代表源码改动已提交；UI 视觉一致性、局域网设备发现/发送、播放行为和焦点稳定性仍需按 [DEVICE_VALIDATION.md](DEVICE_VALIDATION.md) 在真实设备验收。不能只依据 CI 通过就把它们标成实机 PASS。

## 8. 尚未解决的关键交接点

请勿宣称以下项目已验收，除非补上实际证据：

1. V1→V2 每个独立 UI/菜单的完整视觉与行为对照。
2. 手机播放核心路径、快速滑动/切集/切清晰度、双播放器池、连续播放和进度恢复的真实设备测试。
3. TV 遥控器焦点、控制栏自动隐藏、选集/清晰度/速度弹窗、连续播放和真实 HDMI/Surface 输出验收。
4. 手机与 TV 局域网双向接力的网络/生命周期失败路径。
5. 真实设备性能与内存、快速滑动、20 集连播等目标测试。
6. 签名 Release、安装/升级和应用内更新的端到端闭环。

旧的源码修复与自动化基线 `291dbc8cc5b548ee5670b45602775715d2852edb` / Run #133 只作为历史记录。当前安装包必须从与 main HEAD SHA 完全匹配的 [Android V2 CI](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/workflows/android-ci.yml) run 获取；最新源码含 alpha.17 默认版本和 Core v1.0.2 的原生 Range 缓存设置。随后将真机结果追加到 [DEVICE_VALIDATION.md](DEVICE_VALIDATION.md)；不得以 CI 通过代替目标设备验收。

逐项验收模板见 [DEVICE_VALIDATION.md](DEVICE_VALIDATION.md)。

## 2026-12-31 — Full closure pass (source baseline v1.0.7)

Scope: Android V2 only; no Rust Core/JNI changes. This source pass applies the uploaded full Gemini closure report and carries its tests into the repository, correcting integration boundaries where needed.

### Changes included
- Mobile PiP lifecycle and explicit PiP menu entry, limited to fullscreen episode playback; PiP must not reuse the home Feed surface.
- Media3 MediaSession service and forwarding bridge that follows DualPlayerPool active-slot promotion, refreshes previous/next commands, and strips local proxy playback URIs from exposed MediaItems and Timelines.
- Screen-off fullscreen continuation, media metadata and bounded local artwork; swiping the task away from Recents retains the documented stop-playback policy.
- Core ABI v2 follow-up persistence/scanning, API 24-safe dates, baseline initialization, retry timestamps, notice deduplication/filtering, backup sync and manual full scan.
- Validated beixiaoguo:// deep links; session persistence for tab, series stack, episode, position and play/pause state; monotonic restore ownership gate.
- Fixes for Feed-to-fullscreen prefetch, not-interested audio stop, season route replacement, long-series segment restoration and external search injection.
- Regression tests for MediaSession URL redaction/slot navigation, follow-up scanning, deep links, session restore/position and episode segment sync.

### Version and validation contract
- Source defaults: versionName 1.0.8 and versionCode 100010. Signed Release computes a monotonic versionCode from its workflow run number.
- Validate the exact final commit SHA with scripts/fetch-core-v2-aar.sh, ./gradlew --no-daemon testDebugUnitTest, and ./gradlew --no-daemon :app-mobile:assembleDebug :app-mobile:assembleRelease :app-tv:assembleDebug.
- Do not publish v1.0.8 until Android V2 CI succeeds for the exact source SHA and signed Release verifies both APK signatures.
- CI success is not physical-device proof. See docs/DEVICE_VALIDATION.md for PiP, lockscreen/screen-off, dual-slot transition and session-restore checks.

### New-conversation handoff steps
1. Read this section, docs/IMPLEMENTATION_HANDOFF_2026-12-31.md, AGENTS.md and docs/DEVICE_VALIDATION.md.
2. Fetch current main HEAD and matching Android V2 CI run. Never infer success from an older SHA.
3. If CI is red, inspect failing job steps/logs, fix source without weakening tests, push a fix and validate the new SHA.
4. After exact-SHA CI is green, trigger signed release using a release/v1.0.8 branch at that exact SHA; record release URL, APK assets and checksums.
5. Never persist or expose playback capability URLs, CENC keys, protected media payloads or secret headers. Keep 250ms playback progress out of the app root.
## 2026-12-31 — v1.0.8 已正式发布（精确 SHA 验证完成）

- **Release：** [v1.0.8](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/tag/v1.0.8)。正式源码 SHA：`b43c86ce5843645534773634de90749c659c0d4b`。
- **Android V2 CI：** [run 52896342871](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52896342871)，该 SHA 的单元测试、手机 Debug/Release 与 TV Debug 构建、产物归档均成功。
- **签名 Release：** [run 52897192959](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52897192959)，该 SHA 的 Release 单测、Core provenance 复核、签名配置、手机/TV APK 构建、`apksigner verify` 与 GitHub Release 上传均成功。
- **版本：** versionName `1.0.8`；本次签名 APK versionCode `100010`。
- **手机 APK：** [beixiaoguo-android-mobile-v1.0.8.apk](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-mobile-v1.0.8.apk) — SHA-256 `fd9033e8ac8df014078ea0946e18034e932e32bc5edeb29a0bc6746c36914df8`。
- **TV APK：** [beixiaoguo-android-TV-v1.0.8.apk](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-TV-v1.0.8.apk) — SHA-256 `18302a7aa6ee43b9e2a8d08127e670b105501fec8e07f9443bf49557d6418c8f`。
- **校验与更新资产：** [SHA256SUMS.txt](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/SHA256SUMS.txt)；[update.json](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-v1.0.8-update.json)。Core tag/source SHA/digest 以随 Release 附带的 `CORE_V2_PROVENANCE.txt` 为准。
- 第一轮 CI 在较早提交 `faede67c...` 上只因写入失败单测的 Linux 文件系统夹具不够确定而失败；测试已修正为“父路径是普通文件”的稳定场景。上述最终源码 SHA 的 CI 和签名 Release 均已通过。
- **仍未声称真机验收完成。** 请按 `docs/DEVICE_VALIDATION.md` 验证 PiP、熄屏/锁屏续播、双槽接力与通知控件、进程死亡恢复、深链接抢占、追更导入/全量扫描以及 Feed 预取/切季/长剧分段/不感兴趣停播。

### 新对话快速接续
先读取本节与 `docs/IMPLEMENTATION_HANDOFF_2026-12-31.md`，然后实时获取 `main` HEAD 和对应 CI。`v1.0.8` 的正式二进制固定在上面记录的 `b43c86ce...`；之后若 `main` 因文档更新产生新 SHA，不要把那个文档提交误当作 APK 的构建源码。真机未通过前，只能报告“CI/签名发布通过，设备验收待做”。

## v1.0.9 closure in progress (2026-12-31)

本轮修复范围、测试命令和真机待验证项见 [v1.0.9 实施交接](IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md)。正式版发布与设备验证状态以对应精确 SHA Actions 和发布资产为准。
