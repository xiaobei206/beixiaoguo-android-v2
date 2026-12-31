# V2 crash-diagnostics Debug build

This build captures evidence for playback crashes that cannot be diagnosed from a normal post-reset player snapshot.

## What is recorded

- Java/Kotlin uncaught exception: exception/cause stack, crashing thread and a bounded snapshot of other thread stacks.
- Android 11+ historical process exit details on the next launch, including native crash / ANR trace when Android exposes one.
- A bounded timeline of Activity lifecycle, player state/error changes, decoder initialization, first frame and TextureView attach/detach.
- The last persisted active/warmup player snapshot, including codec, dimensions, state and MediaCodec error code.
- Current playback position/buffer/duration in memory, with a disk checkpoint updated every five seconds for native crashes.
- Device model, Android API and app version.

Recording is enabled only in the app-mobile Debug build. URLs, proxy capability URLs, authorization/cookie fields, common token/signature/password fields and bearer values are redacted before writing. Logs stay in the app's private storage; they are not uploaded automatically.

## Build artifact

The Android V2 CI artifact includes **beixiaoguo-mobile-v2-debug.apk**. The diagnostic build uses application ID **com.beixiaoguo.mobile.v2.debug**, version suffix **-crashdebug**, and a distinct launcher label, so it can be installed next to the signed production app.

## Reproduce and collect

1. Install the diagnostic Debug APK.
2. Open the same type of title/episode that previously crashed, and let it play past the failure point.
3. After a crash, reopen the diagnostic app once. On Android 11+, this startup imports the previous process exit reason and available native/ANR trace.
4. Connect the phone over ADB and collect the entire private log folder:

~~~bash
adb exec-out run-as com.beixiaoguo.mobile.v2.debug sh -c 'cd files/crash-diagnostics-v2 && tar -cf - .' > beixiaoguo-crash-diagnostics.tar
~~~

If tar is unavailable on the device, collect the most important files separately:

~~~bash
adb exec-out run-as com.beixiaoguo.mobile.v2.debug cat files/crash-diagnostics-v2/crash-latest.txt > crash-latest.txt
adb exec-out run-as com.beixiaoguo.mobile.v2.debug cat files/crash-diagnostics-v2/system-exits.log > system-exits.log
adb exec-out run-as com.beixiaoguo.mobile.v2.debug cat files/crash-diagnostics-v2/events.log > events.log
adb exec-out run-as com.beixiaoguo.mobile.v2.debug cat files/crash-diagnostics-v2/player-last-state.txt > player-last-state.txt
adb exec-out run-as com.beixiaoguo.mobile.v2.debug cat files/crash-diagnostics-v2/playback-progress.txt > playback-progress.txt
~~~

The crash-latest.txt file contains Java/Kotlin uncaught exceptions. If the process died in native code, inspect system-exits.log and events.log; Android typically reports the native exit on the next startup rather than through Java's uncaught-exception handler.

The files are bounded/rotated and can contain local playback timing and device diagnostics. Review them before sharing. The recorder intentionally avoids logging media URLs, stream IDs, episode/work IDs, DRM keys, cookies or raw request headers.
