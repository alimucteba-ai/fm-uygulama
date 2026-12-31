#!/usr/bin/env bash
# Her eski sürüm → en yeni sürüm: bekleyen kayıt dosyası ve ayarlar bayt bayt aynı kalmalı, uygulama açılmalı.
set -u
P=tr.fmmesai.app
D=/data/data/$P
adb root > /dev/null; sleep 3; adb wait-for-device
cat > kuyruk.json <<'J'
{"ogeler":[{"islem":"ekle","kayit":{"id":"deneme-1","yerleske":"M2","sicil":"90011","ad":"DENEME KİŞİ","tarih":"2026-12-30","baslangic":"16:30","bitis":"20:30","ertesi_gun":false,"sure_dk":240,"telafi_turu":"Ücret","aciklama":"uydurma","giren":"90002","giren_ad":"DENEME AMİR","giris_zamani":"2026-12-30T21:00:00+03:00","guncelleme_zamani":"2026-12-30T21:00:00+03:00","guncelleyen":"90002","silindi":false},"yapan":"90002"}]}
J
printf '%s\n' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" '<map><string name="son_kullanici">90002</string></map>' > fm_ayarlar.xml
s() { adb shell "$@" < /dev/null | tr -d '\r'; }
ozet() { s "md5sum $D/files/fm/kuyruk.json" | cut -c1-32; }
kullanici() { s "cat $D/shared_prefs/fm_ayarlar.xml" | grep -c '>90002<'; }
surum() { s "dumpsys package $P" | grep -m1 versionCode | sed 's/.*versionCode=\([0-9]*\).*/\1/'; }
ac() { s "am start -W -n $P/.MainActivity" > /dev/null; sleep 6; s "pidof $P" | grep -c .; }
yeni=$(ls v*.apk | sort -V | tail -1); hata=0
echo "yeni sürüm: $yeni"
for eski in $(ls v*.apk | sort -V | head -n -1); do
  adb uninstall $P > /dev/null 2>&1
  adb install "$eski" > /dev/null || { echo "$eski kurulamadı"; hata=1; continue; }
  ac > /dev/null; s "am force-stop $P"
  adb push kuyruk.json /data/local/tmp/k.json > /dev/null; adb push fm_ayarlar.xml /data/local/tmp/a.xml > /dev/null
  s "mkdir -p $D/files/fm $D/shared_prefs; cp /data/local/tmp/k.json $D/files/fm/kuyruk.json; cp /data/local/tmp/a.xml $D/shared_prefs/fm_ayarlar.xml; chown -R \$(stat -c %u:%g $D) $D/files $D/shared_prefs; restorecon -R $D"
  once=$(ozet); v1=$(surum); a1=$(ac); m1=$(ozet); s "am force-stop $P"
  s "logcat -c"
  adb install -r "$yeni" > kur.txt 2>&1 || { cat kur.txt; hata=1; }
  v2=$(surum); m2=$(ozet); a2=$(ac); m3=$(ozet); k=$(kullanici)
  cokme=$(s "logcat -d -b crash" | grep -c "$P")
  if [ -n "$once" ] && [ "$once" = "$m1" ] && [ "$once" = "$m2" ] && [ "$once" = "$m3" ] && [ "$k" = 1 ] && [ "$a1" = 1 ] && [ "$a2" = 1 ] && [ "$cokme" = 0 ] && [ "$v2" -gt "$v1" ]; then
    echo "TAMAM $v1 -> $v2: bekleyen kayıt aynı, son kullanıcı duruyor, uygulama açıldı"
  else
    hata=1; echo "HATA $v1 -> $v2: once=$once eski=$m1 kurulum=$m2 acilis=$m3 kullanici=$k acik=$a1/$a2 cokme=$cokme"
  fi
done
exit $hata
