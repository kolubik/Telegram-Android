#!/usr/bin/env bash
# Turns the afat debug build into the APK that goes on the phone: arm64 only,
# aligned and signed. With KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS and
# KEY_PASSWORD set (GitHub secrets, see docs/SIGNING.md) it signs with your own
# key; without them it signs with the public dev key and says so.
set -euo pipefail

APK="${1:-TMessagesProj_App/build/outputs/apk/afat/debug/app.apk}"
OUT="${2:-out}"
BUILD_TOOLS="${BUILD_TOOLS:-$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)}"
VERSION="$(grep '^APP_VERSION_NAME=' gradle.properties | cut -d= -f2)"

mkdir -p "$OUT"
rm -f "$OUT"/*.apk "$OUT"/*.idsig
cp "$APK" "$OUT/full.apk"
# The phone is arm64: the other ABIs only add size.
for abi in armeabi-v7a x86 x86_64; do
  zip -q -d "$OUT/full.apk" "lib/$abi/*" || true
done
"$BUILD_TOOLS/zipalign" -p -f 4 "$OUT/full.apk" "$OUT/aligned.apk"

if [ -n "${KEYSTORE_BASE64:-}" ]; then
  keystore="$(mktemp)"
  trap 'rm -f "$keystore"' EXIT
  printf '%s' "$KEYSTORE_BASE64" | base64 -d > "$keystore"
  target="$OUT/kolubik-ayugram-$VERSION-arm64.apk"
  "$BUILD_TOOLS/apksigner" sign --ks "$keystore" --ks-pass env:KEYSTORE_PASSWORD \
    --ks-key-alias "$KEY_ALIAS" --key-pass env:KEY_PASSWORD --out "$target" "$OUT/aligned.apk"
else
  echo "::warning::No KEYSTORE_BASE64 secret: signed with the public dev key, not for keeping."
  target="$OUT/kolubik-ayugram-$VERSION-arm64-dev.apk"
  "$BUILD_TOOLS/apksigner" sign --ks TMessagesProj/config/dev.jks --ks-pass pass:devpassword \
    --ks-key-alias dev --key-pass pass:devpassword --out "$target" "$OUT/aligned.apk"
fi
rm -f "$OUT/full.apk" "$OUT/aligned.apk" "$OUT"/*.idsig
"$BUILD_TOOLS/apksigner" verify --print-certs "$target" | grep -E "SHA-256|SHA-1"
echo "APK: $target"
