#!/bin/bash
# Restores the files a signed release build needs, from the cloud environment's variables:
#   FLURAI_KEYSTORE_B64         base64 of flurai-release.jks
#   FLURAI_KEYSTORE_PASSWORD    store and key password (they are the same)
#   FLURAI_GOOGLE_SERVICES_B64  base64 of app/google-services.json
# Each part is skipped when its variables are not set. Runs in Claude Code cloud sessions only:
# on the owner's PC the real files already exist and must not be touched.
# Never print a value: hook output is shown in the session.
set -euo pipefail

if [ "${CLAUDE_CODE_REMOTE:-}" != "true" ]; then
  exit 0
fi

cd "${CLAUDE_PROJECT_DIR:-.}"

# decode <base64 value> <target file>: writes the file only if the value decodes.
decode() {
  if printf '%s' "$1" | tr -d ' \n\r' | base64 -d > "$2.tmp" 2>/dev/null && [ -s "$2.tmp" ]; then
    mv "$2.tmp" "$2"
  else
    rm -f "$2.tmp"
    return 1
  fi
}

if [ -n "${FLURAI_KEYSTORE_B64:-}" ] && [ -n "${FLURAI_KEYSTORE_PASSWORD:-}" ]; then
  dir="$HOME/.flurai-signing"
  umask 077
  mkdir -p "$dir"
  if decode "$FLURAI_KEYSTORE_B64" "$dir/flurai-release.jks"; then
    {
      printf 'storeFile=%s\n' "$dir/flurai-release.jks"
      printf 'storePassword=%s\n' "$FLURAI_KEYSTORE_PASSWORD"
      printf 'keyAlias=flurai\n'
      printf 'keyPassword=%s\n' "$FLURAI_KEYSTORE_PASSWORD"
    } > "$dir/keystore.properties"
    echo "FluRai: release signing key restored to ~/.flurai-signing"
  else
    echo "FluRai: FLURAI_KEYSTORE_B64 is not valid base64; signing key not restored"
  fi
fi

if [ -n "${FLURAI_GOOGLE_SERVICES_B64:-}" ]; then
  if decode "$FLURAI_GOOGLE_SERVICES_B64" app/google-services.json; then
    echo "FluRai: app/google-services.json restored"
  else
    echo "FluRai: FLURAI_GOOGLE_SERVICES_B64 is not valid base64; google-services.json not restored"
  fi
fi
