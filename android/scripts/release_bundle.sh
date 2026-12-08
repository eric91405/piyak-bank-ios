#!/bin/sh
# Builds signed Play upload bundles for the phone and Wear OS apps.
# The keystore stays outside the repository and its password lives in the
# macOS keychain (service "piyakbank-upload"), so nothing secret is written
# to disk, logs or the shell history.
set -eu

cd "$(dirname "$0")/.."

PIYAK_KEYSTORE="${PIYAK_KEYSTORE:-$HOME/Keys/piyakbank-upload.jks}"
PIYAK_KEY_ALIAS="${PIYAK_KEY_ALIAS:-upload}"

if [ ! -f "$PIYAK_KEYSTORE" ]; then
  echo "keystore not found: $PIYAK_KEYSTORE" >&2
  exit 1
fi

if ! PIYAK_STORE_PASSWORD="$(security find-generic-password -s piyakbank-upload -w 2>/dev/null)"; then
  echo "keychain item 'piyakbank-upload' not found" >&2
  exit 1
fi

PIYAK_KEY_PASSWORD="$PIYAK_STORE_PASSWORD"
export PIYAK_KEYSTORE PIYAK_KEY_ALIAS PIYAK_STORE_PASSWORD PIYAK_KEY_PASSWORD

nice -n 15 ./gradlew --no-daemon --max-workers=1 \
  :app:lintRelease :wear:lintRelease \
  :app:bundleRelease :wear:bundleRelease

for aab in app/build/outputs/bundle/release/app-release.aab wear/build/outputs/bundle/release/wear-release.aab; do
  echo "== $aab"
  keytool -printcert -jarfile "$aab" | grep -E 'Owner|SHA256:' || true
done
