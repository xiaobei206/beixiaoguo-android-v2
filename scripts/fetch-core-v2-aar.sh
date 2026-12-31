#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_REPO="https://github.com/xiaobei206/beixiaoguo-core-rust-v2"
CORE_API="https://api.github.com/repos/xiaobei206/beixiaoguo-core-rust-v2"

# Default to the latest published stable Core Release. Set CORE_RELEASE=vX.Y.Z
# to reproduce an older build; the resolved tag and release asset digests are
# always captured in build provenance.
CORE_RELEASE_REQUEST="${CORE_RELEASE:-latest}"

for command in curl sha256sum jar grep python3; do
    command -v "$command" >/dev/null || { echo "Required command not found: $command" >&2; exit 2; }
done

WORK="$(mktemp -d "${TMPDIR:-/tmp}/bxg-core-v2-release.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT

# Use the workflow-scoped read-only token for GitHub API requests. Public
# anonymous API limits can be exhausted by CI traffic, which otherwise makes
# the build fail before tests or compilation run.
API_AUTH_ARGS=()
if [[ -n "${CORE_GITHUB_TOKEN:-}" ]]; then
    API_AUTH_ARGS=(-H "Authorization: Bearer ${CORE_GITHUB_TOKEN}")
fi

if [[ "$CORE_RELEASE_REQUEST" == "latest" ]]; then
    RELEASE_API_URL="$CORE_API/releases/latest"
else
    [[ "$CORE_RELEASE_REQUEST" =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]] || {
        echo "CORE_RELEASE must be 'latest' or an explicit Core tag such as v1.0.3." >&2
        exit 2
    }
    RELEASE_API_URL="$CORE_API/releases/tags/$CORE_RELEASE_REQUEST"
fi

curl -fLsS --retry 3 --connect-timeout 15 --max-time 60 \
    -H "Accept: application/vnd.github+json" \
    -H "User-Agent: beixiaoguo-android-v2-core-fetch" \
    "${API_AUTH_ARGS[@]}" \
    "$RELEASE_API_URL" -o "$WORK/release.json"

# Require a published (not draft / prerelease) release and GitHub's immutable
# SHA-256 digests for all assets consumed by Android. This resolves "latest"
# dynamically without building against an unchecked floating artifact.
python3 - "$WORK/release.json" "$WORK/release-info.tsv" <<'PY'
import json
import re
import sys

source, destination = sys.argv[1:]
with open(source, encoding="utf-8") as stream:
    release = json.load(stream)
if release.get("draft") or release.get("prerelease"):
    raise SystemExit("Refusing to build from a draft or prerelease Core release.")
tag = release.get("tag_name", "")
if not re.fullmatch(r"v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?", tag):
    raise SystemExit(f"Invalid Core release tag: {tag!r}")
assets = {item.get("name"): item for item in release.get("assets", [])}
required = ("beixiaoguo-core-android.aar", "LICENSE", "SHA256SUMS.txt")
values = [tag]
for name in required:
    asset = assets.get(name)
    asset_id = (asset or {}).get("id")
    if not isinstance(asset_id, int):
        raise SystemExit(f"Core release asset {name!r} has no valid API asset ID.")
    digest = (asset or {}).get("digest") or ""
    if not re.fullmatch(r"sha256:[0-9a-fA-F]{64}", digest):
        raise SystemExit(f"Core release asset {name!r} has no trusted SHA-256 digest.")
    values.extend((str(asset_id), digest.removeprefix("sha256:").lower()))
with open(destination, "w", encoding="utf-8") as stream:
    stream.write("\n".join(values) + "\n")
PY
mapfile -t RELEASE_INFO < "$WORK/release-info.tsv"
[[ "${#RELEASE_INFO[@]}" -eq 7 ]] || { echo "Malformed Core release metadata." >&2; exit 1; }
CORE_RELEASE_TAG="${RELEASE_INFO[0]}"
CORE_AAR_ASSET_ID="${RELEASE_INFO[1]}"
EXPECTED_AAR_SHA256="${RELEASE_INFO[2]}"
CORE_LICENSE_ASSET_ID="${RELEASE_INFO[3]}"
EXPECTED_LICENSE_SHA256="${RELEASE_INFO[4]}"
CORE_SUMS_ASSET_ID="${RELEASE_INFO[5]}"
EXPECTED_SUMS_SHA256="${RELEASE_INFO[6]}"

# Download through the authenticated GitHub Release Asset API instead of the
# anonymous browser URL. Direct release-download URLs can return HTTP 403 in CI.
download_release_asset() {
    local asset_id="$1"
    local destination="$2"
    curl -fLsS --retry 3 --connect-timeout 15 --max-time 180 \
        -H "Accept: application/octet-stream" \
        -H "User-Agent: beixiaoguo-android-v2-core-fetch" \
        "${API_AUTH_ARGS[@]}" \
        "$CORE_API/releases/assets/$asset_id" -o "$destination"
}

download_release_asset "$CORE_SUMS_ASSET_ID" "$WORK/SHA256SUMS.txt"
download_release_asset "$CORE_AAR_ASSET_ID" "$WORK/beixiaoguo-core-android.aar"
download_release_asset "$CORE_LICENSE_ASSET_ID" "$WORK/LICENSE"

# Verify downloaded assets against GitHub's API digest, then cross-check the
# release manifest so both verification channels agree.
printf '%s  %s\n' "$EXPECTED_SUMS_SHA256" "$WORK/SHA256SUMS.txt" | sha256sum -c -
printf '%s  %s\n' "$EXPECTED_AAR_SHA256" "$WORK/beixiaoguo-core-android.aar" | sha256sum -c -
printf '%s  %s\n' "$EXPECTED_LICENSE_SHA256" "$WORK/LICENSE" | sha256sum -c -
grep -Eq "^$EXPECTED_AAR_SHA256[[:space:]]+beixiaoguo-core-android\\.aar$" "$WORK/SHA256SUMS.txt"
grep -Eq "^$EXPECTED_LICENSE_SHA256[[:space:]]+LICENSE$" "$WORK/SHA256SUMS.txt"

for entry in \
    classes.jar \
    jni/arm64-v8a/libcore_ffi.so \
    jni/arm64-v8a/libbxg_jni.so \
    jni/x86_64/libcore_ffi.so \
    jni/x86_64/libbxg_jni.so; do
    jar tf "$WORK/beixiaoguo-core-android.aar" | grep -Fxq "$entry" || {
        echo "Core V2 $CORE_RELEASE_TAG AAR is missing required entry: $entry" >&2
        exit 1
    }
done

CORE_TARGET_SHA="$(curl -fLsS --retry 3 --connect-timeout 15 --max-time 60 \
    -H "Accept: application/vnd.github+json" \
    -H "User-Agent: beixiaoguo-android-v2-core-fetch" \
    "${API_AUTH_ARGS[@]}" \
    "$CORE_API/commits/$CORE_RELEASE_TAG" | python3 -c 'import json,sys; print(json.load(sys.stdin)["sha"])')"
[[ "$CORE_TARGET_SHA" =~ ^[0-9a-f]{40}$ ]] || { echo "Could not resolve the exact Core release commit SHA." >&2; exit 1; }

DEST="$ROOT/core-ffi/libs/beixiaoguo-core-v2.aar"
mkdir -p "$(dirname "$DEST")" "$ROOT/.build"
cp "$WORK/beixiaoguo-core-android.aar" "$DEST"
printf '%s  %s\n' "$EXPECTED_AAR_SHA256" "core-ffi/libs/beixiaoguo-core-v2.aar" > "$ROOT/.build/CORE_V2_AAR.sha256"
cat > "$ROOT/.build/CORE_V2_PROVENANCE.txt" <<EOF
core_repository=$CORE_REPO
core_release_request=$CORE_RELEASE_REQUEST
core_release=$CORE_RELEASE_TAG
core_release_target=$CORE_TARGET_SHA
abi_version=2
core_license=GPL-3.0-only
aar_path=core-ffi/libs/beixiaoguo-core-v2.aar
aar_sha256=$EXPECTED_AAR_SHA256
sha256sums_sha256=$EXPECTED_SUMS_SHA256
EOF
cp "$WORK/LICENSE" "$ROOT/.build/CORE_V2_LICENSE.txt"

# Include the upstream GPL license in both distributed APKs' assets.
for app in app-mobile app-tv; do
    mkdir -p "$ROOT/$app/src/main/assets/licenses"
    cp "$WORK/LICENSE" "$ROOT/$app/src/main/assets/licenses/CORE-GPL-3.0.txt"
done

(
    cd "$ROOT"
    sha256sum -c .build/CORE_V2_AAR.sha256
)
echo "Core V2 release resolved: $CORE_RELEASE_TAG (request: $CORE_RELEASE_REQUEST)"
echo "Core target commit: $CORE_TARGET_SHA"
echo "AAR SHA-256: $EXPECTED_AAR_SHA256"
echo "Core V2 AAR ready: $DEST"
