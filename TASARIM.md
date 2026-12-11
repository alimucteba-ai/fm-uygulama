# FM Mesai — Android uygulaması tasarım belgesi (v1)

> Sahibi: "Fazla mesai Android uygulaması" oturumu (proje yöneticisi). Bu belge tüm alt oturumlar için **tek doğru kaynaktır**.
> Değişiklik gerekiyorsa kendi başına değiştirme; proje yöneticisi oturuma bildir.
> Tarih: 2026-12-11

## 1. Amaç
Ekip liderleri / şefler / yetkilendirilen personel, telefonlarındaki Android uygulamasıyla M2 ve M7 yerleşkelerindeki personelin fazla mesaisini (FM) girer. Veriler GitHub'daki **özel (private)** bir depoda saklanır; kullanıcı bu bilgisayardan verileri çeker ve HR-03 (FM çapraz kontrol) sürecinde kullanır.

KVKK: Kullanıcı 2026-12-11'de personel adı + sicil + FM bilgisinin GitHub **özel** depoda tutulmasını onayladı. Herkese açık depoda **hiçbir kişisel veri** (isim, sicil, kayıt) bulunmaz.

## 2. Bileşenler ve klasörler

| Bileşen | Yer | Görünürlük | İçerik |
|---|---|---|---|
| Uygulama deposu `fm-uygulama` | GitHub `<sahip>/fm-uygulama`, yerelde `F:\SAP Kontrol\fm-uygulama\` | **Herkese açık** (APK indirme linki giriş gerektirmesin diye) | Android kaynak kodu, GitHub Actions, Releases (APK), `config/kullanicilar.json`, `config/erisim.enc` (şifreli) |
| Veri deposu `fm-veri` | GitHub `<sahip>/fm-veri`, yerelde `F:\SAP Kontrol\veri\fm-veri\` | **Özel** | `personel.json`, `ayarlar/telafi-turleri.json`, `kayitlar/YYYY-MM/<kullanici>.json` |
| PC script'leri | `F:\SAP Kontrol\scriptler\fm-app\` | yerel | kullanıcı ekleme/silme, personel yükleme, FM çekme (CSV) |
| Gizli dosyalar | `F:\SAP Kontrol\fm-gizli\` | yerel, hiçbir depoya girmez | APK imza anahtarı (keystore), kullanıcı türetilmiş anahtarları |

APK indirme linki (her sürümde aynı): `https://github.com/<sahip>/fm-uygulama/releases/latest/download/fm-mesai.apk`

## 3. Kimlik doğrulama ve erişim (sunucusuz)
GitHub'da sunucu yok; uygulama veri deposuna bir **fine-grained PAT** ile erişir (yalnızca `fm-veri`, Contents: Read and write). Bu token APK'nın içine **gömülmez**; kullanıcının şifresiyle çözülen şifreli dosyalarda durur. Şifreyi bilmeyen biri APK'yı açsa da veriye ulaşamaz.

### 3.1 Dosyalar (herkese açık depoda, `config/`)
`config/kullanicilar.json`
```json
{
  "surum": 1,
  "kullanicilar": [
    { "h": "<hex sha256('fm:' + kullanici_adi.trim().lowercase(Locale.ROOT))>",
      "salt": "<base64 16 bayt>", "iter": 210000,
      "iv": "<base64 12 bayt>", "ct": "<base64 AES-GCM şifreli metin + 16 bayt etiket>" }
  ]
}
```
`ct` çözülünce (UTF-8 JSON):
```json
{ "kullanici": "ali.veli", "ad": "Ali Veli", "rol": "yonetici", "K": "<base64 32 bayt ana anahtar>" }
```
`rol`: `"yonetici"` (şef / ekip lideri: FM girer + aylık rapor + herkesin kaydını düzenler) veya `"personel"` (FM girer, yalnızca kendi kayıtlarını görür/düzenler).

`config/erisim.enc`
```json
{ "surum": 1, "iv": "<base64 12 bayt>", "ct": "<base64>" }
```
`ct` = AES-256-GCM(anahtar = K, düz metin = `{"token":"github_pat_...","veri_repo":"<sahip>/fm-veri"}`).

### 3.2 Kripto (Android ve Python birebir aynı)
- Kullanıcı anahtarı: `PBKDF2WithHmacSHA256(sifre UTF-8, salt, iter=210000, 256 bit)`
- Şifreleme: `AES/GCM/NoPadding`, 12 bayt IV, 128 bit etiket, AAD yok. `ct` = şifreli metin‖etiket (Java/`cryptography` AESGCM varsayılanı).
- Base64: standart, dolgulu (`=`), satır sonu yok (Android: `Base64.NO_WRAP`).
- Kullanıcı adı karşılaştırması: `trim()` + `lowercase(Locale.ROOT)`; Türkçe İ/ı sorunu olmasın diye kullanıcı adları yalnızca `[a-z0-9._]`.
- Test vektörü: `fm-uygulama/app/src/test/resources/test-vektor.json` (Python script üretir, Android birim testi çözer).

### 3.3 Giriş akışı (uygulama)
1. `https://raw.githubusercontent.com/<sahip>/fm-uygulama/main/config/kullanicilar.json?t=<zaman>` indirilir (önbelleğe de yazılır).
2. `h` eşleşen kayıt bulunur → şifreyle anahtar türetilir → `ct` çözülür. Çözülemezse "Kullanıcı adı veya şifre hatalı".
3. `erisim.enc` indirilir, K ile çözülür → token + veri deposu.
4. K ve token cihazda **Android Keystore** ile şifrelenmiş olarak saklanır (bir daha şifre sorulmaz).
5. Her açılışta `kullanicilar.json` tekrar kontrol edilir: kullanıcı listeden silinmişse oturum kapatılır ve yerel veriler silinir. `erisim.enc` K ile çözülemezse (anahtar değişmiş) yeniden giriş istenir.

### 3.4 Yetki iptali / token yenileme (PC script'i)
- Token süresi dolunca: yeni token → `erisim.enc` aynı K ile yeniden şifrelenir. Kullanıcılara dokunulmaz.
- Kullanıcı çıkarma: kaydı silinir **ve** yeni K üretilir; kalan kullanıcıların blob'ları `fm-gizli/kullanici-anahtarlari.json`'daki türetilmiş anahtarlarla yeniden şifrelenir; `erisim.enc` yeni K ile yazılır; tam güvenlik için token da yenilenir.
- Not: Rol kısıtı (rapor yalnızca yönetici) uygulama tarafındadır; token tüm veri deposunu okuyabilir. Bu nedenle yalnızca güvenilen kişilere kullanıcı açılır.

## 4. Veri deposu biçimi (`fm-veri`, özel)

`personel.json`
```json
{ "guncelleme": "2026-12-11T10:00:00+03:00",
  "personel": [ { "sicil": "9459", "ad": "İLKER ÖRNEK", "yerleske": "M2", "aktif": true } ] }
```
`ayarlar/telafi-turleri.json` — `{"sik": ["ACİL DURUM NÖBETİ", ...5 adet], "tum": [ ...alfabetik... ]}` (kaynak: `prosedurler/HR-01_fm-telafi-turleri.md`). Uygulama dosya yoksa gömülü varsayılanı kullanır.

`kayitlar/YYYY-MM/<kullanici>.json` — ay, FM **tarihine** göre; dosyayı yalnızca o kaydı **giren** kullanıcının cihazı yazar (çakışma riski düşük).
```json
{ "surum": 1, "kullanici": "ali.veli",
  "kayitlar": [ {
    "id": "uuid4",
    "yerleske": "M2",
    "sicil": "9459", "ad": "İLKER ÖRNEK",
    "tarih": "2026-12-11",
    "baslangic": "16:30", "bitis": "20:00",
    "ertesi_gun": false,
    "sure_dk": 210,
    "telafi_turu": "ACİL DURUM NÖBETİ",
    "aciklama": "Arıza müdahalesi ...",
    "giren": "ali.veli", "giren_ad": "Ali Veli",
    "giris_zamani": "2026-12-11T20:15:03+03:00",
    "guncelleme_zamani": "2026-12-11T20:15:03+03:00",
    "guncelleyen": "ali.veli",
    "silindi": false
  } ] }
```
Kurallar:
- `ertesi_gun = bitis <= baslangic` (gece yarısını geçen FM). `sure_dk` buna göre hesaplanır. 0 dk ve > 16 saat reddedilir.
- Silme = `silindi: true` (yumuşak silme, iz kalır). Düzenleme `guncelleme_zamani/guncelleyen` doldurur.
- Yönetici başkasının kaydını düzenlerse kayıt, **sahibinin dosyasında** güncellenir.
- Yazma: GitHub Contents API `PUT /repos/{veri_repo}/contents/{yol}` + `sha`. 409/422 çakışmada dosya yeniden okunur, kayıt `id` ile birleştirilir, en çok 3 kez tekrar denenir.
- Commit mesajı: `FM: <kullanici> <tarih> <sicil> ekle|guncelle|sil` (isim yok).
- Çakışma uyarısı: aynı sicil + tarih + kesişen saat aralığı varsa uyarı (yönetici tüm dosyaları, personel kendi dosyasını kontrol eder).

## 5. Uygulama ekranları
1. **Giriş** — kullanıcı adı, şifre. (İlk girişten sonra atlanır.)
2. **Yerleşke seçimi** — M2 / M7 (son seçim hatırlanır).
3. **Personel listesi** — seçili yerleşkenin aktif personeli, arama (ad/sicil, Türkçe karaktere duyarsız).
4. **FM girişi** — tarih (varsayılan bugün), başlangıç ve bitiş saati (24 saat), FM telafi türü (açılır liste, sık 5 tür üstte), FM nedeni/açıklama (zorunlu, serbest metin) → **Kaydet**. Sonuç ekranı: "Kaydedildi" / "İnternet yok – sıraya alındı".
5. **Kayıtlarım** — bu ay girdiğim kayıtlar; düzenle / sil; bekleyen (gönderilmemiş) kayıt sayısı ve "Şimdi gönder".
6. **Aylık rapor** (yalnızca yönetici) — ay + yerleşke (M2/M7/Tümü) → personel bazında toplam saat ve kayıt sayısı, detay listesi, düzenle/sil, **CSV dışa aktar** (Paylaş menüsü + İndirilenler). Biçim §6.
7. **Ayarlar / Hakkında** — sürüm, güncelleme kontrolü, oturumu kapat.

Çevrimdışı: Kayıt gönderilemezse cihazda sıraya alınır, uygulama açılışında / bağlantı gelince gönderilir.
Güncelleme: açılışta `GET https://api.github.com/repos/<sahip>/fm-uygulama/releases/latest`; `tag_name` (`v1.0.<n>`) içindeki `<n>` > `versionCode` ise "Yeni sürüm var" + indirme linki (yukarıdaki sabit link). Veriler GitHub'da olduğu için güncelleme veri kaybı yapmaz.

## 6. Dışa aktarım biçimi (CSV) — ⏳ Yönetim oturumu onayı bekleniyor (HR-03 girdisi)
Uygulamadaki "CSV dışa aktar" ve PC'deki `fm_cek.py` **aynı** biçimi üretir.
- UTF-8 BOM, ayırıcı `;`, ondalık ayırıcı `,` (Türkçe Excel doğrudan açar).
- Dosya adı: `FM-APP_<YYYY-MM>_<YYYY-MM-DD>.csv` (PC: `veri/ham/YYYY-MM/`).
- Aciklama içindeki satır sonları tek boşluğa çevrilir.
- Silinmiş kayıtlar varsayılan olarak dahil edilmez (PC script'inde `--silinenler` ile `Durum=SILINDI` olarak eklenir).
- Sıralama: Tarih, Sicil_No, FM_Baslangic.

| Sütun | Örnek | Not |
|---|---|---|
| Kayit_ID | 3f2b…-uuid | eşleştirmede tekil anahtar |
| Yerleske | M2 | |
| Sicil_No | 9459 | = SAP PERNR, baştaki sıfırlar atılmış (HR-03 anahtarı: Sicil_No + Tarih) |
| Ad_Soyad | İLKER ÖRNEK | |
| Tarih | 11.12.2026 | FM'nin başladığı gün (GG.AA.YYYY) |
| FM_Baslangic | 16:30 | SS:DD |
| FM_Bitis | 20:00 | SS:DD |
| Ertesi_Gun | H | bitiş ertesi güne geçiyorsa E |
| Sure_Saat | 3,50 | 2 ondalık |
| FM_Telafi_Turu | ACİL DURUM NÖBETİ | HR-01 listesindeki metin |
| Aciklama | Arıza müdahalesi | FM nedeni |
| Giren_Kullanici | ali.veli | |
| Giren_Ad | Ali Veli | |
| Giris_Zamani | 11.12.2026 20:15 | |
| Durum | AKTIF | AKTIF / SILINDI |

## 7. Derleme ve yayın (GitHub Actions)
- Kotlin + Jetpack Compose (Material 3), minSdk 26, targetSdk/compileSdk 35, paket `tr.fmmesai.app`, uygulama adı "FM Mesai".
- Gradle wrapper yok; workflow `gradle/actions/setup-gradle` ile sabit Gradle sürümü kurar ve `gradle :app:assembleRelease` çalıştırır.
- İmza: tek ve kalıcı keystore (aksi halde güncelleme kurulmaz). Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Keystore yedeği `fm-gizli/`.
- `versionCode = github.run_number`, `versionName = 1.0.<run_number>`. Depo sahibi derlemede `BuildConfig.GH_SAHIP` olarak (`github.repository_owner`) gömülür; veri deposu adı token dosyasından gelir.
- Tetikleyici: `main`'e push (uygulama dosyaları) + elle çalıştırma. Çıktı: release `v1.0.<n>`, varlık adı **`fm-mesai.apk`**.
- Gizli bilgi kaynak koda yazılmaz. `config/` dışındaki hiçbir dosyada kişisel veri olmaz.

## 8. İş paketleri
| Paket | Sahibi | Çıktı |
|---|---|---|
| A — Android uygulaması + Actions workflow | Android oturumu | `fm-uygulama/` altında derlenebilir proje, `.github/workflows/build.yml`, birim testleri |
| B — PC script'leri | Script oturumu | `scriptler/fm-app/`: `fm_ortak.py` (kripto), `kullanici.py` (ekle/sil/listele/sifre-sifirla/anahtar-yenile/token-yenile), `personel_yukle.py` (Vardiya 2026_2.xlsm → personel.json), `fm_cek.py` (veri deposu → CSV §6), test vektörü üretimi, `prosedurler/GN-04_fm-uygulama-kurulum.md` |
| C — GitHub kurulumu, imza anahtarı, entegrasyon testi, yayın | Proje yöneticisi | depolar, secrets, ilk APK |
