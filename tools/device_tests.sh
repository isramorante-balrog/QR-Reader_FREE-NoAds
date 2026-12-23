#!/usr/bin/env bash
# Pruebas en un dispositivo o emulador conectado por adb. Deja capturas en build/device.
set -euo pipefail
cd "$(dirname "$0")/.."
APP=io.github.isramorantebalrog.qrreader
OUT=build/device
mkdir -p "$OUT"

status=0
./gradlew connectedDebugAndroidTest || status=$?
adb pull /sdcard/Pictures/qr-reader "$OUT/" || true
[ "$status" = 0 ] || exit "$status"

# El APK que se publica pasa por R8, así que también se abre: firmado con la llave de depuración.
./gradlew assembleRelease
apk=$(ls app/build/outputs/apk/release/*.apk | head -1)
tools_dir=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
"$tools_dir/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out "$OUT/release-debugkey.apk" "$apk"
adb uninstall "$APP" >/dev/null 2>&1 || true
adb install "$OUT/release-debugkey.apk"
adb shell pm grant "$APP" android.permission.CAMERA
adb logcat -c
adb shell am start -W -n "$APP/.MainActivity" | tee "$OUT/arranque.txt"
sleep 5
adb shell am force-stop "$APP"
adb shell am start -W -n "$APP/.MainActivity" | tee -a "$OUT/arranque.txt"
sleep 5
adb exec-out screencap -p > "$OUT/release.png"
adb logcat -d > "$OUT/logcat.txt"
if grep -A20 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "$APP"; then
  echo "La versión release se cerró sola"; exit 1
fi
adb shell pidof "$APP"
