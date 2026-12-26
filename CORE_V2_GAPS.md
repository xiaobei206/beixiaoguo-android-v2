# Core V2 Android integration gaps

Checked against Core V2 commit `8185e58c82f3ac9c073715667b7a333e1c97943e` on 2026-12-26 and its real Kotlin ABI v2 binding.

## Available and used
- `BeixiaoguoClient.ABI_VERSION == 2L`.
- Rust-owned HTTP transport is the production transport; there is no application HTTP exchange callback and no `native_http=true` switch to invent. `newClient` accepts real configuration keys `max_concurrent_operations`, `max_concurrent_requests`, `connect_timeout_ms`, `request_timeout_ms`, and `proxy_url`.
- Playback: `resolvePlayback(episodeID, optionsJSON)`.
- Concurrent media proxy: `registerMediaProxyStream(url, includePathTokenURL)`, `unregisterMediaProxyStream(streamID)`, `mediaProxyStatus()`, `startMediaProxy` and `stopMediaProxy`.
- `mediaProxyStatus()` returns per-stream diagnostic information, including `range_cache_bytes` and `range_cache_hits`; the status endpoint is diagnostic-only and must not be called on the playback hot path.
- Core V2 currently owns a fixed 4 MiB metadata Range cache. The capacity is not exposed as an Android configuration parameter.

## Missing finer-grained interfaces
1. **Per-request cancellation token/handle for arbitrary catalog/API operations:** the binding exposes `cancel()` and `cancelPlayback()`, but no opaque operation handle for canceling one catalog request while preserving other requests. `cancelPlayback()` must not be represented as per-request cancellation. `unregisterMediaProxyStream(streamID)` cancels the corresponding media stream and is the supported stream-level lifecycle API.
2. **Dynamic metadata Range-cache capacity control:** the 4 MiB limit is fixed in the native implementation and not configurable through `BeixiaoguoClient`.
3. **Cross-season next-series resolution:** no `resolveNextSeason` method exists in the inspected ABI v2 Kotlin binding. TV auto-play can advance within the currently loaded season; cross-season continuation must use a separately verified Core operation or a new ABI addition, not a fabricated JNI call.

Do not compensate for these gaps with a global mutex, `Thread.sleep`, or by killing unrelated catalog work. Add a Core ABI change only as a separate, tested Core V2 task.

- Verified Core V2 v1.0.0 exposes `BeixiaoguoClient.seriesSeasons(seriesID)`; cross-season continuation should call this ABI operation and parse the returned normalized seasons array, not invent `resolveNextSeason`.
- Core V2 v1.0.0 exposes `ensureActiveDevice()`, `profileJSON()`, and `replaceDeviceProfile()`. Android V2 now ensures activation and persists the opaque profile JSON in app-private preferences; profile content is not logged.
- Core V2 release AAR: `v1.0.0`, SHA-256 `f04f9c8ecf2eefb6d85dcba654122451a836c9fe805f10e1737bc40fac2a63d8`. The Android build helper now downloads this immutable release asset and validates the release sums manifest before packaging.
