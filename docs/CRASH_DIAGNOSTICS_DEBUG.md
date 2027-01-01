# V2 formal-release crash diagnostics

The signed production app records a bounded set of privacy-sanitized diagnostics locally so intermittent playback crashes can be investigated without ADB or a separate diagnostic APK.

## What is captured

- Java/Kotlin uncaught exception and a bounded set of thread stacks.
- On Android 11+ the previous process exit reason and available native-crash / ANR trace after the next app launch, including Android's reported PSS/RSS at exit.
- A bounded timeline of player-state/error changes, decoder initialization, first frame, surface attach/detach and lifecycle transitions.
- The last active/warmup player snapshot, playback buffer policy and recent playback position.
- About every 15 seconds during active playback: Java heap used/headroom/max, current process PSS from `Debug.getPss()`, Android available/total memory and the system low-memory signal. Low-memory callbacks trigger an extra sample.
- Device model, Android API and app version.

The recorder uses app-private storage and bounded rotating files. URLs, common authorization/cookie/token/signature values and the episode identifier in the user-requested snapshot are redacted before export. No diagnostic report is uploaded automatically.

## Export from the phone

1. After a random crash, reopen the same installed production app once. This lets Android's historical exit information be imported on Android 11+.
2. Open **我的 → 右上角更多 → 闪退专项检测 / 导出报告**.
3. Choose where to save **beixiaoguo-crash-diagnostics-v2.txt**, then attach that file in the conversation. ADB and a computer are not required.

The same action is also available inside **诊断与日志中心** as **导出闪退专项报告**. It combines the current player snapshot, last saved player/memory state, memory trend, recent event timeline and available crash/exit records.

## Memory safety changes (v1.0.22)

Each mobile ExoPlayer has a 32 MiB allocator target in dual-player mode (64 MiB combined), with a 60-second maximum forward-buffer duration. The back buffer is now 2 seconds and does not extend to the previous keyframe, leaving more of the target available for forward playback at higher playback speeds. This is a target managed by Media3 LoadControl, not a strict process-wide heap cap; codec, UI, image, and other allocations still need separate controls.

Entering full-screen playback now discards the home-feed warmup slot and releases other prepared home-feed streams while preserving the currently active feed stream until the full-screen stream binds. Home-feed detail metadata is capped at 64 entries. Coil's mobile bitmap memory cache is fixed at 24 MiB. The mobile manifest also opts into Android's large heap as additional headroom, but the actual heap limit is device-dependent and this does not replace leak/buffer controls. Low-memory and trim-memory callbacks now request a forced memory snapshot.

## Interpretation limits

A **LOW_MEMORY** process-exit reason is strong evidence of system memory pressure. **NATIVE_CRASH** plus a trace points toward native code or a codec; a Java/Kotlin exception is shown in the crash report. An **OutOfMemoryError** on `MediaCodec.getOutputBuffer()` means the app Java heap was exhausted at that allocation site; it does not automatically mean Android-wide memory was exhausted or that the codec itself is the original allocator. On Android versions below 11 or devices that expose limited exit traces, some system evidence may be unavailable.
