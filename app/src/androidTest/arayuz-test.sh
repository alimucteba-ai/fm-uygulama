#!/usr/bin/env bash
# Ekran yerleşim testlerini açık emülatörde farklı ekran / yazı / gezinme ayarlarıyla çalıştırır.
# Önce: gradle :app:assembleDebug :app:assembleDebugAndroidTest
set -u
CIKTI="${CIKTI:-arayuz-sonuc}"
mkdir -p "$CIKTI"
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb root > /dev/null; adb wait-for-device # ekran görüntülerini çekebilmek için
adb shell settings put global hide_error_dialogs 1 # emülatörün kendi "yanıt vermiyor" pencereleri dokunuşları kapatmasın
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

hata=0
ozet="$CIKTI/ozet.md"
echo "| Android API | Gezinme | Ekran | Yazı | Sonuç |" > "$ozet"
echo "|---|---|---|---|---|" >> "$ozet"
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')

calistir() { # gezinme boyut yoğunluk yazı ad yatay(1/0)
  local kaplama=com.android.internal.systemui.navbar.threebutton
  [ "$1" = hareket ] && kaplama=com.android.internal.systemui.navbar.gestural
  adb shell cmd overlay enable-exclusive --category "$kaplama"
  adb shell wm size "$2"; adb shell wm density "$3"
  adb shell settings put system font_scale "$4"
  sleep 6
  local yon=dikey dosya; [ "$6" = 1 ] && yon=yatay
  local etiket="api${api}_$1_$5_yazi$4_$yon"
  dosya="$CIKTI/$etiket.txt"
  adb shell am instrument -w -e etiket "$etiket" -e yatay "$6" tr.fmmesai.app.test/androidx.test.runner.AndroidJUnitRunner < /dev/null | tr -d '\r' > "$dosya"
  if grep -q "^OK (" "$dosya"; then
    echo "| $api | $1 | $5 $yon | $4 | ✅ $(grep '^OK (' "$dosya") |" >> "$ozet"
  else
    hata=1
    echo "| $api | $1 | $5 $yon | $4 | ❌ $(grep -E '^[0-9]+\) ' "$dosya" | sed 's/([^)]*)//' | tr '\n' ' ') |" >> "$ozet"
    echo "== $etiket"; grep -E -A2 '^[0-9]+\) |^Tests run|crashed|Process' "$dosya"
  fi
}

for g in ${GEZINME:-3tus hareket}; do
  [ "$g" = hareket ] && [ "$api" -lt 29 ] && continue # hareketle gezinme Android 10 ile geldi
  calistir $g 720x1280 320 1.0 360x640 0
  calistir $g 720x1280 320 1.5 360x640 0
  calistir $g 1080x2340 420 1.0 411x891 0
  calistir $g 1080x2340 420 1.0 411x891 1
done

adb pull /sdcard/Android/data/tr.fmmesai.app/files/ekran "$CIKTI/" > /dev/null
cat "$ozet"
[ -n "${GITHUB_STEP_SUMMARY:-}" ] && cat "$ozet" >> "$GITHUB_STEP_SUMMARY"
exit $hata
