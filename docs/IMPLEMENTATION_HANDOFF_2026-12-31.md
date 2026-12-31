# Implementation handoff — 2026-12-31

## Source baseline and intent
- Repository: xiaobei206/beixiaoguo-android-v2
- Starting source: acc5a5797626ffdea1a51ff28de31e475efc17f2 (Android V2 v1.0.7).
- Source defaults for this pass: versionName 1.0.8; default versionCode 100010.
- Scope: Android V2 only. Do not alter Rust Core, invent JNI methods, reintroduce V1's global proxy mutex, or persist protected media, keys or local proxy capability URLs.
- Main implementation source: the user-provided complete Gemini closure report gemini(1).md; its file-level diffs/new files are applied and integrated here.

## Implementation areas
1. PiP for fullscreen episode playback only, with no shared Feed surface in PiP.
2. Media3 MediaSession service and dual-slot forwarding bridge. Exposed MediaItems/Timeline windows must drop localConfiguration/requestMetadata; tests assert local proxy URLs cannot escape.
3. Screen-off fullscreen playback, metadata and previous/next navigation commands. Swiping the app away from Recents remains a stop-playback policy.
4. Follow-up store/scanner using existing Core ABI v2 APIs, API 24-safe dates, safe initial baseline, failure backoff, accurate notice count, complete manual scan and imported LibraryStore synchronization.
5. Strict beixiaoguo:// parsing using plain URI strings, positive episode numbers, bounded input, and rejection of unexpected parameters.
6. Mobile session persistence and monotonic restore gate for cold start vs deep links; persist UI identity and position, never playback URLs or credentials.
7. Regressions: Feed-to-fullscreen body prefetch, immediate audio stop for not-interested, replace season route, async long-series segment restoration without overriding manual selection, and external search injection.
8. Tests for MediaSession timeline/item redaction + dual-slot navigation, follow-up false positives/retries/baseline, deep links, session-save gate/position selection and series segment sync.

## Required automated verification
Run against the exact commit considered for release:

    bash scripts/fetch-core-v2-aar.sh
    ./gradlew --no-daemon testDebugUnitTest
    ./gradlew --no-daemon :app-mobile:assembleDebug :app-mobile:assembleRelease :app-tv:assembleDebug

The workflow .github/workflows/android-ci.yml performs these checks and uploads Core provenance plus APK artifacts. The signed release workflow .github/workflows/release.yml waits for CI success for the exact SHA and verifies signed mobile/TV APKs.

## Mandatory physical-device checks
- Fullscreen episode → automatic and manual PiP → verify full-bleed video, return from PiP, closing PiP stops playback, Feed preview never enters PiP.
- Lock screen/device screen off → episode completes → dual-slot transition to next episode; metadata updates, pause hits active slot, next/previous boundaries are correct.
- Check currentMediaItem/currentTimeline never expose a 127.0.0.1 capability URL or secret URL fragment.
- Cold launch after process death on weak network restores episode/position with correct play/pause state.
- During restore, invoke beixiaoguo://search?q=... or a play-series link; link must supersede old restore without stale fullscreen playback taking control.
- Import a backup containing six or more followed works; manual full scan checks all works and generic popularity/placeholders do not create announcement notices.
- Feed-to-fullscreen: check body prefetch counters; not-interested mutes immediately; multi-season detail exits in one Back; episode 125 opens segment 101–200, but a manual return to 1–100 is not overridden.

## Release and continuation rules
- Do not tag/publish until exact-SHA CI is green. Create release/v1.0.8 from the verified commit; repository release workflow accepts that branch prefix and publishes v1.0.8 after verification.
- After release, update docs/HANDOFF.md, docs/PROJECT_STATUS.md and this file with exact source SHA, CI run URL/ID, signed release workflow URL/ID, release page, both APK asset URLs/SHA-256 and any manual checks that remain.
- A future assistant must fetch current main HEAD, workflow jobs and exact-SHA Core provenance before claiming success. A previous report or message is not evidence of current state.
- CI/release status is not claimed until pushed code has an actual GitHub Actions result.

## Actual CI / signed release result — 2026-12-31

Release is **published**, not pending: [v1.0.8](https://github.com/xiaobei206/beixiaoguo-android-v2/releases/tag/v1.0.8). Release source SHA: `b43c86ce5843645534773634de90749c659c0d4b`.

- Exact-source Android CI succeeded: [run 52896342871](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52896342871). Tests, mobile Debug/Release and TV Debug build, Core provenance verification and CI artifact upload passed.
- Signed Release succeeded: [run 52897192959](https://github.com/xiaobei206/beixiaoguo-android-v2/actions/runs/52897192959). Release unit tests, exact Core provenance, signing-keystore validation, mobile/TV Release builds and `apksigner verify` passed.
- versionName `1.0.8`, signed versionCode `100010`.
- Mobile APK: `https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-mobile-v1.0.8.apk`; SHA-256 `fd9033e8ac8df014078ea0946e18034e932e32bc5edeb29a0bc6746c36914df8`.
- TV APK: `https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-TV-v1.0.8.apk`; SHA-256 `18302a7aa6ee43b9e2a8d08127e670b105501fec8e07f9443bf49557d6418c8f`.
- SHA-256 manifest: `https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/SHA256SUMS.txt`; update manifest: `https://github.com/xiaobei206/beixiaoguo-android-v2/releases/download/v1.0.8/beixiaoguo-android-v1.0.8-update.json`. Use the Release's `CORE_V2_PROVENANCE.txt` for the exact Core tag and source SHA.
- Earlier run `52895961215` on the pre-fix commit failed only at the failure-path fixture in `MobileSessionStoreV2Test`; the fixture was corrected and final exact-SHA CI plus signed Release are green.

**Not yet verified:** physical-device PiP and shared texture handoff, screen-off/lockscreen dual-slot continuation, player metadata and headset controls, process-death restore/position, deep-link supersession races, follow-up scan behavior under real catalog data, Feed prefetch counters and the five functional regressions. Follow `docs/DEVICE_VALIDATION.md`; do not claim them as passed until recorded on real devices.

**Source-of-truth for continuation:** fetch current `main` and the matching CI run live. Binary/source provenance for the published v1.0.8 remains the release tag's exact commit above; a later docs-only commit on `main` does not change the APK source SHA.

## v1.0.9 follow-up

后续修复与设备验收清单已新增于 [IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md](IMPLEMENTATION_HANDOFF_2026-12-31_V1.0.9.md)。该文件会记录精确 SHA、CI 与真机验收，未完成项目必须保留 Pending。
