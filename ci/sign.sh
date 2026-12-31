#!/usr/bin/env bash
# Signs the APK Gradle built with Podwave's private key. Android 9+ checks that key and the record
# that it took over from the old public one, so installed copies update in place; Android 8 only
# knows the old key, so that signature stays too. Before the key is made, just copies the APK.
# Usage: sign.sh <built apk> <signed apk>
set -euo pipefail
if [ ! -e signing/release.p12 ]; then
  echo "::warning::No private signing key yet, so this build is signed with the old public key. See README, Signing."
  cp "$1" "$2"
  exit 0
fi
[ -n "${RELEASE_KEY_PASSWORD:-}" ] || { echo "::error::The RELEASE_KEY_PASSWORD secret is missing, so the APK can't be signed."; exit 1; }
apksigner="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/apksigner"
"$apksigner" sign --in "$1" --out "$2" --v4-signing-enabled false \
  --ks signing/sideload.keystore --ks-key-alias kural --ks-pass pass:kuralpod \
  --next-signer --ks signing/release.p12 --ks-key-alias kural --ks-pass env:RELEASE_KEY_PASSWORD \
  --lineage signing/rotation.lineage --rotation-min-sdk-version 28
"$apksigner" verify "$2"
history=$("$apksigner" lineage --in "$2" --print-certs)
echo "$history"
[ "$(grep -c 'certificate DN' <<< "$history")" = 2 ] || { echo "::error::The APK doesn't record the move from the old key to the new one"; exit 1; }
