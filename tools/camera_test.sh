#!/usr/bin/env bash
# Instala el APK release y comprueba que lee con la cámara. El emulador debe arrancar con
#   -camera-back imagefile:<ruta>/tools/camera_scene.jpg
set -euo pipefail
cd "$(dirname "$0")/.."
APP=io.github.isramorantebalrog.qrreader
OUT=build/device
mkdir -p "$OUT"

apk=$(ls app/build/outputs/apk/release/*.apk | head -1)
signer=$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
[ -f "$OUT/debug.jks" ] || keytool -genkeypair -keystore "$OUT/debug.jks" -alias debug -keyalg RSA -validity 30 \
  -dname CN=debug -storepass android -keypass android
"$signer" sign --ks "$OUT/debug.jks" --ks-pass pass:android --out "$OUT/release-debugkey.apk" "$apk"
rm "$OUT/debug.jks"

# "Arrancó" no significa listo: el almacenamiento y el launcher tardan más.
adb shell settings put global hide_error_dialogs 1
for _ in $(seq 60); do
  adb shell 'mkdir -p /sdcard/Pictures && dumpsys window | grep -q "mCurrentFocus=.*[Ll]auncher"' && break
  sleep 3
done
sleep 20
adb shell dumpsys window | grep mCurrentFocus || true

adb uninstall "$APP" >/dev/null 2>&1 || true
adb install "$OUT/release-debugkey.apk"
adb shell pm grant "$APP" android.permission.CAMERA
adb logcat -c
adb shell am start -W -n "$APP/.MainActivity" | tee "$OUT/arranque.txt"

found=no
for _ in $(seq 20); do
  sleep 2
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  if adb shell cat /sdcard/ui.xml | grep -q 'text="github.com"'; then found=yes; break; fi
done
adb exec-out screencap -p > "$OUT/6-camara-lee-release.png"
adb shell input keyevent BACK
sleep 3
adb exec-out screencap -p > "$OUT/7-despues-de-cerrar.png"
adb shell am force-stop "$APP"
adb shell am start -W -n "$APP/.MainActivity" | tee -a "$OUT/arranque.txt"
adb logcat -d > "$OUT/logcat.txt"
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && grep -A3 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "$APP"; then
  echo "La app se cerró sola"; exit 1
fi
if [ "$found" != yes ]; then
  echo "La cámara no leyó el código"
  adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' || true
  grep -iE "camera|zxing|$APP" "$OUT/logcat.txt" | tail -80
  exit 1
fi
echo "La cámara leyó el código"
