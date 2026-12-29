#!/usr/bin/env bash
set -euo pipefail
apk="${1:-dist/kanso.apk}"
sdk="${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}/build-tools/35.0.0"
fingerprint=fb9438886533c041970311b0cb0674aa03e645e091a7a2432e1dd194e7ade398

"$sdk/zipalign" -c -p 4 "$apk"
certs="$("$sdk/apksigner" verify --print-certs "$apk")"
[[ "$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<<"$certs")" == "$fingerprint" ]] || {
    echo "Unexpected signing certificate" >&2
    exit 1
}
info="$("$sdk/aapt" dump badging "$apk")"
grep -q "^package: name='dev.kanso.tv' " <<<"$info"
grep -q "leanback-launchable-activity: name='dev.kanso.tv.HomeActivity'" <<<"$info"
version="$(sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" <<<"$info")"
code="$(sed -n "s/^package: .*versionCode='\([0-9]*\)'.*/\1/p" <<<"$info")"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$code" =~ ^[1-9][0-9]*$ ]]
grep -Fxq "        versionName '$version'" app/build.gradle
grep -Fxq "        versionCode $code" app/build.gradle
echo "Verified Kanso $version ($code)"
sha256sum "$apk"
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
    echo "version=$version" >> "$GITHUB_OUTPUT"
    echo "code=$code" >> "$GITHUB_OUTPUT"
fi
