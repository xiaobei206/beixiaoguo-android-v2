#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_REPO="https://github.com/xiaobei206/beixiaoguo-core-rust-v2.git"
# Pin a real commit SHA; do not resolve a moving branch or an unverified Release asset.
CORE_REF="${BXG_CORE_V2_REF:-8185e58c82f3ac9c073715667b7a333e1c97943e}"

if [[ ! "$CORE_REF" =~ ^[0-9a-f]{40}$ ]]; then
    echo "BXG_CORE_V2_REF must be an exact 40-character commit SHA." >&2
    exit 2
fi

for command in git cargo rustup gradle sha256sum jar; do
    command -v "$command" >/dev/null || {
        echo "Required command not found: $command" >&2
        exit 2
    }
done

WORK="$(mktemp -d "${TMPDIR:-/tmp}/bxg-core-v2.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
CORE_DIR="$WORK/core"

git init -q "$CORE_DIR"
git -C "$CORE_DIR" remote add origin "$CORE_REPO"
git -C "$CORE_DIR" fetch --depth=1 origin "$CORE_REF"
git -C "$CORE_DIR" checkout --quiet --detach FETCH_HEAD
ACTUAL_SHA="$(git -C "$CORE_DIR" rev-parse HEAD)"
if [[ "$ACTUAL_SHA" != "$CORE_REF" ]]; then
    echo "Core checkout mismatch: expected $CORE_REF, got $ACTUAL_SHA" >&2
    exit 1
fi

BINDING="$CORE_DIR/bindings/android/beixiaoguo-core/src/main/java/com/beixiaoguo/core/BeixiaoguoClient.kt"
HEADER="$CORE_DIR/bindings/include/beixiaoguo_core.h"
test -s "$BINDING"
test -s "$HEADER"
grep -Fq 'const val ABI_VERSION: Long = 2L' "$BINDING"
grep -Fq 'fun resolvePlayback(episodeID: String, optionsJSON: String): String =' "$BINDING"
grep -Fq 'fun registerMediaProxyStream(url: String, includePathTokenURL: Boolean = false): String =' "$BINDING"
grep -Fq 'fun unregisterMediaProxyStream(streamID: String): String =' "$BINDING"
grep -Fq 'fun mediaProxyStatus(): String = call("GetMediaProxyStatus")' "$BINDING"
grep -Fq 'fun cancelPlayback()' "$BINDING"
grep -Fq 'fun resetNetworkPool()' "$BINDING"
grep -Fq 'uint32_t bxg_abi_version(void);' "$HEADER"

echo "Verified actual Core V2 ABI v2 binding at $ACTUAL_SHA"
cd "$CORE_DIR"
bash bindings/android/build-aar.sh

AAR="$CORE_DIR/bindings/android/beixiaoguo-core/build/outputs/aar/beixiaoguo-core-release.aar"
test -s "$AAR"
for entry in \
    classes.jar \
    jni/arm64-v8a/libcore_ffi.so \
    jni/arm64-v8a/libbxg_jni.so \
    jni/x86_64/libcore_ffi.so \
    jni/x86_64/libbxg_jni.so; do
    jar tf "$AAR" | grep -Fxq "$entry" || {
        echo "Core V2 AAR is missing required entry: $entry" >&2
        exit 1
    }
done

DEST="$ROOT/core-ffi/libs/beixiaoguo-core-v2.aar"
mkdir -p "$(dirname "$DEST")" "$ROOT/.build"
cp "$AAR" "$DEST"
AAR_SHA="$(sha256sum "$DEST" | awk '{print $1}')"
printf '%s  %s\n' "$AAR_SHA" "core-ffi/libs/beixiaoguo-core-v2.aar" > "$ROOT/.build/CORE_V2_AAR.sha256"
cat > "$ROOT/.build/CORE_V2_PROVENANCE.txt" <<EOF
core_repository=$CORE_REPO
core_commit=$ACTUAL_SHA
abi_version=2
core_license=GPL-3.0-only
aar_path=core-ffi/libs/beixiaoguo-core-v2.aar
aar_sha256=$AAR_SHA
EOF
cp "$CORE_DIR/LICENSE" "$ROOT/.build/CORE_V2_LICENSE.txt"

(
    cd "$ROOT"
    sha256sum -c .build/CORE_V2_AAR.sha256
)
echo "Core V2 AAR ready: $DEST"
echo "Core commit: $ACTUAL_SHA"
echo "AAR SHA-256: $AAR_SHA"
