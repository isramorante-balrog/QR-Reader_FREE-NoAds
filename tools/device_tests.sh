#!/usr/bin/env bash
# Pruebas en un dispositivo o emulador conectado por adb. Deja capturas en build/device.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=build/device
mkdir -p "$OUT"

# "Arrancó" no significa listo: el almacenamiento y el launcher tardan más.
adb shell settings put global hide_error_dialogs 1
for _ in $(seq 60); do
  adb shell 'mkdir -p /sdcard/Pictures && dumpsys window | grep -q "mCurrentFocus=.*[Ll]auncher"' && break
  sleep 3
done
sleep 20
adb shell dumpsys window | grep mCurrentFocus || true

status=0
./gradlew connectedDebugAndroidTest || status=$?
adb pull /sdcard/Pictures/qr-reader "$OUT/" || true
[ "$status" = 0 ] || adb shell dumpsys window | grep mCurrentFocus || true
exit "$status"
