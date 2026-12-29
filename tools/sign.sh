#!/usr/bin/env bash
# Run from the root of a tested checkout. Credentials stay outside the repository.
set -euo pipefail
signer="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0/apksigner"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
"$signer" sign --ks "${KANSO_KEYSTORE:?Path to Kanso PKCS12 file}" \
    --ks-key-alias kanso --ks-pass "file:${KANSO_PASSWORD_FILE:?Path to store password file}" \
    --out "$tmp/kanso.apk" app/build/outputs/apk/release/app-release-unsigned.apk
tools/check-apk.sh "$tmp/kanso.apk"
mkdir -p dist
mv "$tmp/kanso.apk" dist/kanso.apk
