# beixiaoguo-android-v2

独立重构版本：Android UI/播放层以 `xiaobei206/beixiaoguo-core-rust-v2` 的真实 ABI v2 Kotlin 绑定为唯一 Rust Core 入口；V1 仅作为外围功能与可复用 UI 参考，不复用 V1 的单槽代理/全局播放锁实现。

## 文档入口

新接手者请从 [docs/README.md](docs/README.md) 开始，依次查看交接说明、项目状态、V1→V2 UI 移植对照、手机/TV 真机验收清单及下一阶段计划。

## 当前阶段

- [x] M1 基础建设：Core V2 ABI v2 接入、目录/本地库、播放协调与 CI 基础构建已落地。
- [ ] M2 手机体验：页面与播放功能代码已有较广覆盖；V1 UI/菜单逐项对照、播放稳定性和真机验收仍未整体通过。
- [ ] M3 TV/接力：TV 页面、播放控制、诊断和接力实现已存在；遥控器焦点、真实播放、双向接力等设备验收尚未形成完整记录。
- [ ] 发布闭环：确认正式签名 secrets，构建并验证手机/TV 签名 Release，执行安装升级和应用内更新实测。

当前不使用未逐项复核的百分比代表完成率。源码存在、CI 成功、真实设备通过和正式发布是不同状态，必须分别记录。最新源码修复提交 `291dbc8cc5b548ee5670b45602775715d2852edb`（默认版本 `2.0.0-alpha.7` / code `7`）对应 [Android V2 CI Run #133](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52471991996) 已全绿；本轮收口推荐流切页旧播放器继续发声/旧进度、Media3 实际播放态同步、无缝连播画质偏好、TV 诊断焦点隔离、榜单/新剧重试异常，以及暂停/播完/失败时释放屏幕常亮。手机/TV 真机验收与签名 Release 仍待完成。当前状态与验收证据见 [docs/README.md](docs/README.md)、[docs/PROJECT_STATUS.md](docs/PROJECT_STATUS.md)、[docs/V1_TO_V2_UI_MIGRATION.md](docs/V1_TO_V2_UI_MIGRATION.md) 和 [docs/DEVICE_VALIDATION.md](docs/DEVICE_VALIDATION.md)。

## Core V2 契约

Core V2 当前绑定的 ABI 是 `BeixiaoguoClient.ABI_VERSION = 2L`。Android 调用使用 `newClient`、`resolvePlayback`、`registerMediaProxyStream`、`unregisterMediaProxyStream`、`mediaProxyStatus`、`cancelPlayback` 和 `resetNetworkPool` 等已存在方法；不猜测或伪造 JNI 方法名。Rust 原生 HTTP 默认负责 API 与媒体网络访问，无需 V1 的 JVM HTTP 回调。

Core AAR 不提交到 Git。运行 `bash scripts/fetch-core-v2-aar.sh` 会下载 Core V2 `v1.0.0` 的不可变 Release AAR，校验 Release sums 清单和 SHA-256，并生成构建 provenance；不从浮动分支或未经核验的产物取依赖。需要 JDK 17、Android SDK API 35 和 Gradle 8.9。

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

CI 会下载并核验 Core V2 `v1.0.0` Release AAR 与 sums 清单，再打入 Android APK。

## 许可证说明

本仓库自有 Android 源码按 MIT License 提供；Core V2 仓库当前标注 GPL-3.0-only，其 AAR 是单独的第三方依赖。组合 APK 的分发必须另外满足该依赖适用的 GPL 义务，不能把包含该 AAR 的组合产物描述为“仅 MIT 许可”。详见 [DEPENDENCY-LICENSES.md](DEPENDENCY-LICENSES.md)。
