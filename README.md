# beixiaoguo-android-v2

独立重构版本：Android UI/播放层以 `xiaobei206/beixiaoguo-core-rust-v2` 的真实 ABI v2 Kotlin 绑定为唯一 Rust Core 入口；V1 仅作为外围功能与可复用 UI 参考，不复用 V1 的单槽代理/全局播放锁实现。

## 文档入口

新接手者请从 [docs/README.md](docs/README.md) 开始，依次查看交接说明、项目状态、V1→V2 UI 移植对照、手机/TV 真机验收清单及下一阶段计划。

## 当前阶段

- [x] M1 基础建设：Core V2 ABI v2 接入、目录/本地库、播放协调与 CI 基础构建已落地。
- [ ] M2 手机体验：页面与播放功能代码已有较广覆盖；V1 UI/菜单逐项对照、播放稳定性和真机验收仍未整体通过。
- [ ] M3 TV/接力：TV 页面、播放控制、诊断和接力实现已存在；遥控器焦点、真实播放、双向接力等设备验收尚未形成完整记录。
- [ ] 发布闭环：确认正式签名 secrets，构建并验证手机/TV 签名 Release，执行安装升级和应用内更新实测。

当前不使用未逐项复核的百分比代表完成率。源码存在、CI 成功、真实设备通过和正式发布是不同状态，必须分别记录。2026-12-30 已将 Core v1.0.3 原生 HTTP 读请求恢复与诊断改进接入播放实验室与 Wi-Fi/移动网络独立配置；手机/TV 开发版本同步升至 `2.0.0-alpha.28` / code `28`。播放手势按 V1/Kaixinguo 实际实现恢复：上/下滑在距离或速度达到阈值时切换分集；上半屏左右滑调亮度、下半屏左右滑调进度；长按临时 2×，按住下滑锁定 2×，锁定后长按上滑解除并恢复原倍速。最新源码及其 CI 结论以与 main HEAD SHA 完全一致的 [Android V2 CI](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/workflows/android-ci.yml) 运行为准。Core 默认动态解析最新稳定正式 Release，验证 GitHub SHA-256 并保留精确 tag/source SHA provenance；正式签名发布从成功 CI artifact 取用精确 Core tag/source SHA，防止构建期间 `latest` 漂移。主动自检现已区分 INFO/WARN/PASS；目录发现失败时会尝试从热搜榜取样验证详情，仍没有样本才跳过依赖该目录的检查。网络切换会重置 Core 连接池，手动重试显示脱敏后的原生 HTTP 阶段；Android 不再叠加另一层通用传输重试。双槽接力、下一集预取、DirectRAM 内存预算及引擎专属设置已更新，但真实设备播放、内存压力与切网行为仍须实测。手机/TV 真机视觉、播放/遥控器/接力验收与签名发布闭环仍需独立确认。当前状态与验收证据见 [docs/README.md](docs/README.md)、[docs/PROJECT_STATUS.md](docs/PROJECT_STATUS.md)、[docs/V1_TO_V2_UI_MIGRATION.md](docs/V1_TO_V2_UI_MIGRATION.md) 和 [docs/DEVICE_VALIDATION.md](docs/DEVICE_VALIDATION.md)。

## Core V2 契约

Core V2 当前绑定的 ABI 是 `BeixiaoguoClient.ABI_VERSION = 2L`。Android 调用使用 `newClient`、`resolvePlayback`、`registerMediaProxyStream`、`unregisterMediaProxyStream`、`mediaProxyStatus`、`cancelPlayback` 和 `resetNetworkPool` 等已存在方法；不猜测或伪造 JNI 方法名。Rust 原生 HTTP 默认负责 API 与媒体网络访问，无需 V1 的 JVM HTTP 回调。

Core AAR 不提交到 Git。运行 `bash scripts/fetch-core-v2-aar.sh` 默认解析 Core V2 最新稳定正式 Release（GitHub Releases API `releases/latest`），验证 GitHub API 公布的 AAR/许可证/校验清单 SHA-256，交叉核验 `SHA256SUMS.txt`，并把解析出的 tag、Core source SHA 与 digest 写入 `.build/CORE_V2_PROVENANCE.txt`。需复现历史构建时可显式设置 `CORE_RELEASE=v1.0.3`（或其他正式版本 tag）；不要直接从浮动分支下载未经校验的产物。需要 JDK 17、Android SDK API 35 和 Gradle 8.9。

## 架构红线

- 不引入 `proxyMutex`、阻塞式 `Thread.sleep` 轮询或 V1 的单代理槽互斥。
- 250 ms 播放进度不得由 `MainActivity` 根部订阅；进度流和低频 UI 状态必须分开。
- Core V2 代理流不再套一层重复的 Kotlin 字节缓存；CENC 媒体与密钥不得落盘、持久化或写入日志。
- Loopback HTTP 只用于本地代理；外部明文 HTTP 默认禁止，封面若是 HTTP 先尝试 HTTPS。
- 默认正常路径不做同步整响应 SHA-256、重复 JSON 全量解析或逐条写盘。
- 只有真实 API 合约支持的能力才可启用。当前未暴露的细粒度接口列在 [CORE_V2_GAPS.md](CORE_V2_GAPS.md)，不得用 V1 hack 代替。
- Release 默认 R8 与资源压缩。发布/分发前须核验依赖许可证与资产。

## 构建

```bash
bash scripts/fetch-core-v2-aar.sh
./gradlew --no-daemon testDebugUnitTest :app-mobile:assembleDebug :app-mobile:assembleRelease :app-tv:assembleDebug
```

CI 会动态解析最新稳定 Core Release、核验 AAR digest 与 manifest 后再打入 APK，并上传 provenance。正式签名发布从当前精确 Android SHA 的成功 CI artifact 读取 Core tag/source SHA，再下载同一 Core tag 并复核其 SHA，以避免 `latest` 在两次构建之间变化。

## 许可证说明

本仓库自有 Android 源码按 MIT License 提供；Core V2 仓库当前标注 GPL-3.0-only，其 AAR 是单独的第三方依赖。组合 APK 的分发必须另外满足该依赖适用的 GPL 义务，不能把包含该 AAR 的组合产物描述为“仅 MIT 许可”。详见 [DEPENDENCY-LICENSES.md](DEPENDENCY-LICENSES.md)。


## 2026-12-30 alpha.28 审计修复

本轮针对 alpha.27 的播放/预取、切槽诊断、目录错误脱敏、网络重连与播放实验室交互完成源码修复，并新增 RAM 整集覆盖、脱敏与 DirectRAM 15 档映射单测。该分支仍需匹配其最终 SHA 的 Android V2 CI 通过；双槽画面、断点续播、真实网络恢复、堆外内存压力与触屏/TV 设备体验必须继续单独实测，不将源码变更视为真机验收。

## 2026-12-31 — Android V2 v1.0.8 已发布
- Release： [v1.0.8](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/tag/v1.0.8)
- 精确源码 SHA：`b43c86ce5843645534773634de90749c659c0d4b`；[CI](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52896342871) 与 [签名 Release](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52897192959) 均成功。
- 下载：[手机 APK](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-mobile-v1.0.8.apk)、[TV APK](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-TV-v1.0.8.apk)、[SHA256SUMS.txt](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/SHA256SUMS.txt)。
- 设备验收尚未宣称完成；新对话接手请先读 `docs/IMPLEMENTATION_HANDOFF_2026-12-31.md` 和 `docs/DEVICE_VALIDATION.md`。

## v1.0.9 fixes and validation

v1.0.9 修复范围和真机必测项见 [`docs/IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md`](docs/IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md)。候选版本只有通过精确 SHA CI 和签名发布才可称为正式版；真机结果单独记录。
