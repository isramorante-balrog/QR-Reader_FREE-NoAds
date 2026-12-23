#!/usr/bin/env bash
# Pruebas en un dispositivo o emulador conectado por adb. Deja capturas en build/device.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=build/device
mkdir -p "$OUT"

status=0
./gradlew connectedDebugAndroidTest || status=$?
adb pull /sdcard/Pictures/qr-reader "$OUT/" || true
exit "$status"
