#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_REPO="https://github.com/xiaobei206/beixiaoguo-core-rust-v2"
CORE_RELEASE="v1.0.0"
CORE_AAR_URL="$CORE_REPO/releases/download/$CORE_RELEASE/beixiaoguo-core-android.aar"
CORE_LICENSE_URL="$CORE_REPO/releases/download/$CORE_RELEASE/LICENSE"
CORE_SUMS_URL="$CORE_REPO/releases/download/$CORE_RELEASE/SHA256SUMS.txt"

# Release asset digests published by GitHub's Release API. The downloaded sums
# file is itself pinned, then used to validate both the AAR and license asset.
EXPECTED_SUMS_SHA256="e676da8a04465fa20bd671b04b148db851ed1ffd1aed2fc48678625ac742eac7"
EXPECTED_AAR_SHA256="f04f9c8ecf2eefb6d85dcba654122451a836c9fe805f10e1737bc40fac2a63d8"
EXPECTED_LICENSE_SHA256="fb981668c18a279e285fc4d83fba1e836cc84dd4daa73c9697d3cfd2d8aca6e0"

for command in curl sha256sum jar grep awk; do
    command -v "$command" >/dev/null || { echo "Required command not found: $command" >&2; exit 2; }
done

WORK="$(mktemp -d "${TMPDIR:-/tmp}/bxg-core-v2-release.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
curl -fLsS --retry 3 --connect-timeout 15 --max-time 180 "$CORE_SUMS_URL" -o "$WORK/SHA256SUMS.txt"
printf '%s  %s\n' "$EXPECTED_SUMS_SHA256" "$WORK/SHA256SUMS.txt" | sha256sum -c -

# Verify that the published manifest contains the exact pinned checksums.
grep -Eq "^$EXPECTED_AAR_SHA256[[:space:]]+beixiaoguo-core-android\.aar$" "$WORK/SHA256SUMS.txt"
grep -Eq "^$EXPECTED_LICENSE_SHA256[[:space:]]+LICENSE$" "$WORK/SHA256SUMS.txt"

curl -fLsS --retry 3 --connect-timeout 15 --max-time 180 "$CORE_AAR_URL" -o "$WORK/beixiaoguo-core-android.aar"
curl -fLsS --retry 3 --connect-timeout 15 --max-time 60 "$CORE_LICENSE_URL" -o "$WORK/LICENSE"
printf '%s  %s\n' "$EXPECTED_AAR_SHA256" "$WORK/beixiaoguo-core-android.aar" | sha256sum -c -
printf '%s  %s\n' "$EXPECTED_LICENSE_SHA256" "$WORK/LICENSE" | sha256sum -c -

for entry in \
    classes.jar \
    jni/arm64-v8a/libcore_ffi.so \
    jni/arm64-v8a/libbxg_jni.so \
    jni/x86_64/libcore_ffi.so \
    jni/x86_64/libbxg_jni.so; do
    jar tf "$WORK/beixiaoguo-core-android.aar" | grep -Fxq "$entry" || {
        echo "Core V2 $CORE_RELEASE AAR is missing required entry: $entry" >&2
        exit 1
    }
done

DEST="$ROOT/core-ffi/libs/beixiaoguo-core-v2.aar"
mkdir -p "$(dirname "$DEST")" "$ROOT/.build"
cp "$WORK/beixiaoguo-core-android.aar" "$DEST"
printf '%s  %s\n' "$EXPECTED_AAR_SHA256" "core-ffi/libs/beixiaoguo-core-v2.aar" > "$ROOT/.build/CORE_V2_AAR.sha256"
cat > "$ROOT/.build/CORE_V2_PROVENANCE.txt" <<EOF
core_repository=$CORE_REPO
core_release=$CORE_RELEASE
core_release_target=942bd00976d7b4a98d037ae27272a301d9c1e424
abi_version=2
core_license=GPL-3.0-only
aar_path=core-ffi/libs/beixiaoguo-core-v2.aar
aar_sha256=$EXPECTED_AAR_SHA256
sha256sums_sha256=$EXPECTED_SUMS_SHA256
EOF
cp "$WORK/LICENSE" "$ROOT/.build/CORE_V2_LICENSE.txt"

# Include the upstream GPL license in both distributed APKs' assets, not just CI artifacts.
for app in app-mobile app-tv; do
    mkdir -p "$ROOT/$app/src/main/assets/licenses"
    cp "$WORK/LICENSE" "$ROOT/$app/src/main/assets/licenses/CORE-GPL-3.0.txt"
done

(
    cd "$ROOT"
    sha256sum -c .build/CORE_V2_AAR.sha256
)
echo "Core V2 $CORE_RELEASE AAR ready: $DEST"
echo "AAR SHA-256: $EXPECTED_AAR_SHA256"
