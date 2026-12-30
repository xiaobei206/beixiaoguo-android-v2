# Android V2 engineering contract

## Scope
- This is a new repository. Reuse V1 only after reading the exact source and adapting it; playback, Core binding, persistence and state architecture are V2 implementations.
- The only Rust business/media core is `xiaobei206/beixiaoguo-core-rust-v2`, ABI v2.
- Compile and runtime evidence must be reported separately from real upstream playback and physical-device tests.

## Non-negotiable invariants
- Read the actual `BeixiaoguoClient.kt` and C header at the exact Core tag/source SHA recorded in `.build/CORE_V2_PROVENANCE.txt` before changing calls or signatures. Android CI defaults to the latest stable release but verifies its SHA-256 assets; signed release builds must reuse the Core tag/source SHA from the successful exact-source CI artifact.
- Never invent JNI methods. If Core lacks an operation, document it in `CORE_V2_GAPS.md`; do not reintroduce a V1 mutex/single-slot workaround.
- Do not add blocking `Thread.sleep` lock polling or JVM HTTP callbacks. Explicitly configured, bounded Kotlin RAM caching and clear-media-only disk caching are permitted through Playback Lab; protected CENC media and keys must never touch disk or logs.
- Do not persist/log CENC media, DRM keys, proxy capability URLs, cookies, signing values or sensitive headers.
- Playback progress and low-frequency playback UI state remain separate flows. The app root must not collect a 250 ms progress flow.
- Cache and disk operations must be bounded, asynchronous and cancellable. Tests may not be deleted or weakened to make CI green.
- Release builds enable R8/resource shrinking; keep JNI/Core binding rules.
- Loopback cleartext HTTP is allowed only for the local Core proxy; upstream media and artwork must use HTTPS, with artwork allowed to attempt an HTTPS upgrade first.
- Preserve third-party notices and license boundaries. Do not describe an APK that bundles Core V2 as MIT-only.

## Milestone workflow
M1: Core V2 acquisition/contract, catalog cache, async library persistence, playback coordination and CI.
M2: real mobile Active/Warmup player pool, feed ViewModels, pager texture ownership and transitions.
M3: TV parity, diagnostics, release artifacts and distribution audit.
