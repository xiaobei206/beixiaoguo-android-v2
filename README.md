# beixiaoguo-android-v2

独立重构版本：Android UI/播放层以 `xiaobei206/beixiaoguo-core-rust-v2` 的真实 ABI v2 Kotlin 绑定为唯一 Rust Core 入口；V1 仅作为外围功能与可复用 UI 参考，不复用 V1 的单槽代理/全局播放锁实现。

## 当前阶段

- [x] Milestone 1（审计基线 100%）：Core V2 ABI v2 接入、目录与本地库持久化、播放协调器、CI 基础构建
- [ ] Milestone 2（审计基线 88%）：手机端 Active/Warmup 双播放器池、分层 Compose 状态、全屏正片、连续播放与观看进度保存
- [ ] Milestone 3（审计基线 82%）：TV 播放、诊断、排行榜/选集界面、局域网双向接力
- [ ] 发布闭环：手机/TV 真机验收、首个签名 Release、应用内更新验证

88% / 82% 为本轮全仓审计给出的 M2/M3 基线。本轮已修复其中列出的 P0/P1 缺陷，但尚未对所有里程碑重新量化，因此不把 M2/M3 标记为完成。
CI 覆盖 Core AAR 校验、单元测试、手机 Debug/Release 构建及 TV Debug 构建；CI 通过不等于真实上游播放或实体设备验收通过。

## Core V2 契约

Core V2 当前绑定的 ABI 是 `BeixiaoguoClient.ABI_VERSION = 2L`。Android 调用使用 `newClient`、`resolvePlayback`、`registerMediaProxyStream`、`unregisterMediaProxyStream`、`mediaProxyStatus`、`cancelPlayback` 和 `resetNetworkPool` 等已存在方法；不猜测或伪造 JNI 方法名。Rust 原生 HTTP 默认负责 API 与媒体网络访问，无需 V1 的 JVM HTTP 回调。

Core AAR 不提交到 Git。运行 `bash scripts/fetch-core-v2-aar.sh` 会下载 Core V2 `v1.0.0` 的不可变 Release AAR，校验 Release sums 清单和 SHA-256，并生成构建 provenance；不从浮动分支或未经核验的产物取依赖。需要 JDK 17、Android SDK API 35、NDK 27.2.12479018、CMake 3.22.1 和 Gradle 8.9。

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
