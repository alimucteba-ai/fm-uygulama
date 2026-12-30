#!/usr/bin/env bash
# Bağımsız QA ölçümü (yalnız qa/bagimsiz dalı)
set -u
CIKTI=arayuz-sonuc; mkdir -p "$CIKTI"
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb root > /dev/null; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure show_ime_with_hard_keyboard 1
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 0; done
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
calistir() { # gezinme boyut yoğunluk yazı ad dönüş
  local k=com.android.internal.systemui.navbar.threebutton
  [ "$1" = hareket ] && k=com.android.internal.systemui.navbar.gestural
  adb shell cmd overlay enable-exclusive --category "$k"
  adb shell wm size "$2"; adb shell wm density "$3"
  adb shell settings put system font_scale "$4"
  adb shell settings put system accelerometer_rotation 0
  adb shell settings put system user_rotation "$6"
  sleep 6
  local e="${KOD}_api${api}_$1_$5_yazi$4_$([ "$6" = 1 ] && echo yatay || echo dikey)"
  adb shell am instrument -w -e etiket "$e" tr.fmmesai.app.test/androidx.test.runner.AndroidJUnitRunner < /dev/null | tr -d '\r' > "$CIKTI/$e.txt"
  tail -3 "$CIKTI/$e.txt"
}
calistir 3tus 720x1280 320 1.0 360x640 0
calistir 3tus 720x1280 320 2.0 360x640 0
calistir 3tus 1080x2340 420 2.0 411x891 0
calistir 3tus 720x1280 320 1.0 360x640 1
calistir 3tus 1080x2340 420 1.0 411x891 1
calistir hareket 1080x2340 420 1.0 411x891 1
adb pull /sdcard/Android/data/tr.fmmesai.app/files/ekran "$CIKTI/" > /dev/null
exit 0
