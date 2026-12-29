# Core V2 Android integration gaps

Checked against the published Core V2 `v1.0.2` ABI v2 Kotlin binding and Android V2 integration on 2026-12-30.

## Available and used
- `BeixiaoguoClient.ABI_VERSION == 2L`.
- Rust-owned HTTP transport is the production transport; there is no application HTTP exchange callback and no `native_http=true` switch to invent. `newClient` accepts real configuration keys `max_concurrent_operations`, `max_concurrent_requests`, `connect_timeout_ms`, `request_timeout_ms`, and `proxy_url`.
- Playback: `resolvePlayback(episodeID, optionsJSON)`.
- Concurrent media proxy: `registerMediaProxyStream(url, includePathTokenURL)`, `unregisterMediaProxyStream(streamID)`, `mediaProxyStatus()`, `startMediaProxy` and `stopMediaProxy`.
- `mediaProxyStatus()` returns per-stream diagnostic information, including `range_cache_bytes` and `range_cache_hits`; the status endpoint is diagnostic-only and must not be called on the playback hot path.
- Core V2 `v1.0.2` adds `setMediaProxyCacheLimitBytes(maxBytes)` / ABI operation `SetMediaProxyCacheLimit`: 0 MiB clears/disables native per-stream media Range caching; 1–8 MiB configures the cap, with 4 MiB as the default.
- Android V2 now persists this cap independently for Wi-Fi and mobile profiles, applies it through the real ABI when the active profile changes, and displays configured/runtime status in Playback Lab. It is separate from the Kotlin RAM byte cache and never enables disk caching for protected CENC streams.

## Missing finer-grained interfaces
1. **Per-request cancellation token/handle for arbitrary catalog/API operations:** the binding exposes `cancel()` and `cancelPlayback()`, but no opaque operation handle for canceling one catalog request while preserving other requests. `cancelPlayback()` must not be represented as per-request cancellation. `unregisterMediaProxyStream(streamID)` cancels the corresponding media stream and is the supported stream-level lifecycle API.
2. **Per-request cancellation handle for arbitrary catalog/API operations remains unavailable:** avoid pretending global `cancel()` or `cancelPlayback()` is isolated cancellation. Stream-level release via `unregisterMediaProxyStream(streamID)` remains available.

Do not compensate for these gaps with a global mutex, `Thread.sleep`, or by killing unrelated catalog work. Add a Core ABI change only as a separate, tested Core V2 task.

- Verified Core V2 v1.0.0 exposes `BeixiaoguoClient.seriesSeasons(seriesID)`; Android V2 now calls this real ABI operation and parses the returned season list for TV cross-season auto-play, rather than inventing `resolveNextSeason`.
- Core V2 v1.0.0 exposes `ensureActiveDevice()`, `profileJSON()`, and `replaceDeviceProfile()`. Android V2 now ensures activation and persists the opaque profile JSON in app-private preferences; profile content is not logged.
- Core V2 Android builds now default to the latest published stable Release (`CORE_RELEASE=latest`); the helper resolves the exact tag and source commit, requires GitHub SHA-256 asset digests, cross-checks `SHA256SUMS.txt`, validates required AAR entries, and writes `.build/CORE_V2_PROVENANCE.txt` with the resolved release, source SHA, AAR digest and manifest digest. Set `CORE_RELEASE=v1.0.2` to reproduce this exact release. Signed Android Releases consume the Core provenance from the successful CI run for that exact Android source SHA, then re-fetch and verify that exact Core tag to avoid build-time drift.
