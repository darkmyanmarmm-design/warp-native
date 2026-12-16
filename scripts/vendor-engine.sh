#!/usr/bin/env bash
# Copies the engine's Android module (Kotlin + resources) into vendor/usque and removes the
# Flutter-coupled files. Usage: scripts/vendor-engine.sh <path-to-usque-app-checkout>
set -euo pipefail

ENGINE="${1:?usage: vendor-engine.sh <usque-app checkout>}"
SRC="$ENGINE/apps/usque_gui/android/app/src/main"
DST="vendor/usque"
PKG="io/github/georgexie2333/usque"

[ -d "$SRC/kotlin/$PKG" ] || { echo "Engine Android sources not found at $SRC"; exit 1; }

rm -rf "$DST"
mkdir -p "$DST/kotlin" "$DST/res"
cp -r "$SRC/kotlin/." "$DST/kotlin/"
cp -r "$SRC/res/." "$DST/res/"
cp "$ENGINE/apps/usque_gui/android/app/proguard-rules.pro" "$DST/" 2>/dev/null || true
for f in "$ENGINE"/LICENSE*; do [ -f "$f" ] && cp "$f" "$DST/"; done

# Files that import Flutter (the module's own UI layer). Our shims replace what the rest needs.
for name in OnboardingPermissionCoordinator ProtonVerificationWindow TrackedPreferencesApi \
            UsqueFlutterFragment MainActivity AndroidEngineMethodHandler TrackedPreferencesPlugin \
            TvInputHost VpnPermissionRequestQueue VpnControlClient AndroidUiPluginRegistration; do
  rm -f "$DST/kotlin/$PKG/$name.kt"
done

if grep -rl 'io\.flutter' "$DST/kotlin"; then
  echo "Flutter references remain in the files listed above"; exit 1
fi
echo "Vendored $(find "$DST/kotlin" -name '*.kt' | wc -l) Kotlin files from $(git -C "$ENGINE" rev-parse --short HEAD 2>/dev/null || echo unknown)"
