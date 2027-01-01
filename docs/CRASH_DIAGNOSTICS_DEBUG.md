# V2 formal-release crash diagnostics

The signed production app provides an opt-in local crash and memory recorder. It is OFF by default to avoid background sampling and diagnostic disk I/O during normal viewing, and can be enabled from Diagnostics Center without restarting the process.

## What is captured

- Java/Kotlin uncaught exception and a bounded set of thread stacks.
- On Android 11+ the previous process exit reason and available native-crash / ANR trace after the next app launch, including Android's reported PSS/RSS at exit.
- A bounded timeline of player-state/error changes, decoder initialization, first frame, surface attach/detach and lifecycle transitions.
- The last active/warmup player snapshot, playback buffer policy and recent playback position.
- About every 15 seconds during active playback: Java heap used/headroom/max, current process PSS from `Debug.getPss()`, Android available/total memory and the system low-memory signal. Low-memory callbacks trigger an extra sample.
- Device model, Android API and app version.

The recorder uses app-private storage and bounded rotating files. URLs, common authorization/cookie/token/signature values and the episode identifier in the user-requested snapshot are redacted before export. No diagnostic report is uploaded automatically.

## Export from the phone

1. Open **我的 → 右上角更多 → 诊断与日志中心** and enable **闪退与内存专项检测** before reproducing the issue.
2. After a crash, reopen the installed app once so Android 11+ historical exit information can be imported.
3. In **诊断与日志中心**, select **导出专项报告** and save **beixiaoguo-crash-diagnostics-v2.txt**. When troubleshooting is complete, turn the switch off and select **清空记录**.

While recording is disabled, the live memory field explicitly reports that diagnostics are disabled. Existing records are preserved when switching the recorder off; clearing is a separate user action. Expensive player snapshot formatting is skipped while recording is off.

## Diagnostics controls and memory safety changes (v1.0.23)

Crash and memory recording is opt-in and defaults to OFF. Runtime disable unregisters lifecycle/component callbacks and stops the lazy diagnostic I/O worker; it does not automatically erase records. **清空记录** removes saved crash/memory records while preserving the Android exit-history import marker so old exits are not re-imported.

Trim-memory sampling excludes TRIM_MEMORY_UI_HIDDEN to avoid treating normal backgrounding as memory pressure. Diagnostics Center groups runtime overview, recorder controls, health tools, export/share actions, the LAN receiver list, and concise/detailed logs into separate sections.

## Memory safety changes (v1.0.22)

Each mobile ExoPlayer has a 32 MiB allocator target in dual-player mode (64 MiB combined), with a 60-second maximum forward-buffer duration. The back buffer is now 2 seconds and does not extend to the previous keyframe, leaving more of the target available for forward playback at higher playback speeds. This is a target managed by Media3 LoadControl, not a strict process-wide heap cap; codec, UI, image, and other allocations still need separate controls.

Entering full-screen playback now discards the home-feed warmup slot and releases other prepared home-feed streams while preserving the currently active feed stream until the full-screen stream binds. Home-feed detail metadata is capped at 64 entries. Coil's mobile bitmap memory cache is fixed at 24 MiB. The mobile manifest also opts into Android's large heap as additional headroom, but the actual heap limit is device-dependent and this does not replace leak/buffer controls. Low-memory and trim-memory callbacks now request a forced memory snapshot.

## Interpretation limits

A **LOW_MEMORY** process-exit reason is strong evidence of system memory pressure. **NATIVE_CRASH** plus a trace points toward native code or a codec; a Java/Kotlin exception is shown in the crash report. An **OutOfMemoryError** on `MediaCodec.getOutputBuffer()` means the app Java heap was exhausted at that allocation site; it does not automatically mean Android-wide memory was exhausted or that the codec itself is the original allocator. On Android versions below 11 or devices that expose limited exit traces, some system evidence may be unavailable.
