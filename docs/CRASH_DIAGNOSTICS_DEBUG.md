# V2 formal-release crash diagnostics

The signed production app records a bounded set of privacy-sanitized diagnostics locally so intermittent playback crashes can be investigated without ADB or a separate diagnostic APK.

## What is captured

- Java/Kotlin uncaught exception and a bounded set of thread stacks.
- On Android 11+ the previous process exit reason and available native-crash / ANR trace after the next app launch, including Android's reported PSS/RSS at exit.
- A bounded timeline of player-state/error changes, decoder initialization, first frame, surface attach/detach and lifecycle transitions.
- The last active/warmup player snapshot and recent playback position.
- About every 15 seconds during active playback: Java heap used/allocated/max, process PSS, Android available/total memory and the system low-memory signal. Low-memory callbacks trigger an extra sample.
- Device model, Android API and app version.

The recorder uses app-private storage and bounded rotating files. URLs, common authorization/cookie/token/signature values and the episode identifier in the user-requested snapshot are redacted before export. No diagnostic report is uploaded automatically.

## Export from the phone

1. After a random crash, reopen the same installed production app once. This lets Android's historical exit information be imported on Android 11+.
2. Open **我的 → 右上角更多 → 闪退专项检测 / 导出报告**.
3. Choose where to save **beixiaoguo-crash-diagnostics-v2.txt**, then attach that file in the conversation. ADB and a computer are not required.

The same action is also available inside **诊断与日志中心** as **导出闪退专项报告**. It combines the current player snapshot, last saved player/memory state, memory trend, recent event timeline and available crash/exit records.

## Interpretation limits

A **LOW_MEMORY** process-exit reason is strong evidence of system memory pressure. **NATIVE_CRASH** plus a trace points toward native code or a codec; a Java/Kotlin exception is shown in the crash report. If no crash or process-exit evidence exists, the report still contains the best available recent snapshots, but a stale **IDLE** state alone cannot prove the root cause. On Android versions below 11 or devices that expose limited exit traces, some system evidence may be unavailable.
