# FM Mesai — Android uygulaması tasarım belgesi (v2)

> Sahibi: "Fazla mesai Android uygulaması" oturumu (proje yöneticisi). Bu belge tüm alt oturumlar için **tek doğru kaynaktır**.
> Değişiklik gerekiyorsa kendi başına değiştirme; proje yöneticisi oturuma bildir.
> Tarih: 2026-12-11

## 1. Amaç
Ekip liderleri / şefler / yetkilendirilen personel, telefonlarındaki Android uygulamasıyla M2 ve M7 yerleşkelerindeki personelin fazla mesaisini (FM) girer. Veriler GitHub'daki **özel (private)** bir depoda saklanır; kullanıcı bu bilgisayardan verileri çeker ve HR-03 (FM çapraz kontrol) sürecinde kullanır.

KVKK: Kullanıcı 2026-12-11'de personel adı + sicil + FM bilgisinin GitHub **özel** depoda tutulmasını onayladı. Herkese açık depoda **hiçbir kişisel veri** (isim, sicil, kayıt) bulunmaz.

## 2. Bileşenler ve klasörler

| Bileşen | Yer | Görünürlük | İçerik |
|---|---|---|---|
| Uygulama deposu `fm-uygulama` | GitHub `<sahip>/fm-uygulama`, yerelde `F:\SAP Kontrol\fm-uygulama\` | **Herkese açık** (APK indirme linki giriş gerektirmesin diye) | Android kaynak kodu, GitHub Actions, Releases (APK). (v1'deki `config/` v2'de `fm-ayar`'a taşınır) |
| Veri deposu `fm-veri` | GitHub `<sahip>/fm-veri`, yerelde `F:\SAP Kontrol\veri\fm-veri\` | **Özel** | `personel.json`, `ayarlar/telafi-turleri.json`, `kayitlar/YYYY-MM/<kullanici>.json` |
| PC script'leri | `F:\SAP Kontrol\scriptler\fm-app\` | yerel | kullanıcı ekleme/silme, personel yükleme, FM çekme (CSV) |
| Ayar deposu `fm-ayar` | GitHub `<sahip>/fm-ayar`, yerelde `F:\SAP Kontrol\veri\fm-ayar\` | **Herkese açık**, tek commit'lik geçmiş | `kullanicilar.json`, `erisim.enc` (şifreli; kişisel veri düz metin yok) |
| Gizli dosyalar | `F:\SAP Kontrol\fm-gizli\` | yerel, hiçbir depoya girmez | APK imza anahtarı (keystore), kullanıcı türetilmiş anahtarları |

APK indirme linki (her sürümde aynı): `https://github.com/<sahip>/fm-uygulama/releases/latest/download/fm-mesai.apk`

## 3. Kimlik doğrulama ve erişim (sunucusuz) — v2 (2026-12-11)
GitHub'da sunucu yok. Uygulama bir **fine-grained PAT** ile çalışır: `fm-veri` (özel) + `fm-ayar` (açık) depolarında yalnızca Contents: Read and write. Token APK'ya **gömülmez**; K (ana anahtar) ile şifreli `erisim.enc` içindedir; K da her kullanıcının şifresiyle şifrelidir. `fm-uygulama` (kod) deposuna token'ın yazma yetkisi **yoktur** (kod/APK değiştirilemesin diye).

**Kullanıcı kararları (2026-12-11):** kullanıcı adı = sicil no; **ilk şifre ve sıfırlanan şifre = sicil no**; ilk girişte kişi kendi şifresini belirler; uygulamadan şifre değiştirilir; **yönetici uygulamadan kullanıcı ekler, şifre sıfırlar, rol değiştirir, kullanıcı siler**.
Kullanıcıya açıklanan risk: geçici (sicil) şifreli kayıt herkese açık depodadır. Azaltma önlemleri: (a) **biber**: geçici anahtar türetmede APK'ya derlemede gömülen gizli değer kullanılır, yalnız açık depoyu okuyan çözemez; (b) geçici kayıt **7 gün** sonra geçersizdir; (c) `fm-ayar` **tek commit'lik geçmiş** tutar (her yazmada geçmiş silinir, eski kayıtlar kalmaz). Kalan risk: APK'yı tersine mühendislikle açıp biberi bulan ve geçici kaydı süresi içinde yakalayan biri token'a, oradan özel depodaki personel verisine ulaşabilir; pencere her ekleme/sıfırlamada yeniden açılır. **Bu kalan risk kullanıcı tarafından kabul edildi, 2026-12-11.** (Alternatif olan 10 karakterlik rastgele kod önerildi, kullanıcı sicili tercih etti; değiştirmek için yalnızca geçici şifre üretim fonksiyonu değişir.)

### 3.1 Dosyalar (`fm-ayar` deposu, herkese açık, kök dizin)
`kullanicilar.json`
```json
{
  "surum": 2,
  "kullanicilar": [
    { "h": "<hex sha256('fm:' + kullanici_adi_normal)>",
      "salt": "<b64 16>", "iter": 210000, "iv": "<b64 12>", "ct": "<b64>",
      "gecici": false,
      "son_gecerlilik": null,
      "meta_iv": "<b64 12>", "meta": "<b64>",
      "guncelleme": "2026-12-11T15:00:00+03:00" }
  ]
}
```
- `ct` çözülünce: `{"kullanici":"9459","K":"<b64 32 bayt>"}` (v1'deki `ad`/`rol` alanları varsa yok sayılır).
- `meta` = AES-GCM(K, `{"kullanici":"9459","ad":"Örnek Yönetici","rol":"yonetici"}`). **Rol ve ad için tek doğru kaynak meta'dır** (yönetici, kullanıcının şifresini bilmeden rolü değiştirebilsin diye). Uygulama her açılışta meta'yı K ile çözer ve rolü oradan alır.
- `gecici: true` → `ct` geçici anahtarla şifrelidir; `son_gecerlilik` ISO zaman (oluşturma + 7 gün). Süre geçmişse giriş reddedilir: "Geçici şifrenin süresi doldu, yöneticinize şifre sıfırlatın."

`erisim.enc` — `{ "surum": 1, "iv": "<b64>", "ct": "<b64>" }`, ct = AES-GCM(K, `{"token":"github_pat_...","veri_repo":"<sahip>/fm-veri","ayar_repo":"<sahip>/fm-ayar"}`).

### 3.2 Kripto
- Kalıcı şifre anahtarı: `PBKDF2WithHmacSHA256(sifre UTF-8, salt, 210000, 256 bit)`
- **Geçici şifre anahtarı:** aynı PBKDF2, parola malzemesi = `"fm-gecici:" + BIBER + ":" + gecici_sifre`. Geçici şifre tek fonksiyonda üretilir (`GeciciSifre.uret` / `gecici_sifre_uret`); = sicil (kullanıcı kararı, Yönetim oturumunda risk açıklandıktan sonra yeniden teyit edildi, 2026-12-11). `BIBER` = 32 bayt rastgele değerin base64'ü; GitHub secret `FM_BIBER` → `BuildConfig.FM_BIBER`; PC'de `fm-gizli/biber.txt`. Kaynak kodda ve açık depoda **bulunmaz**.
- AES-256-GCM, 12 bayt IV, 128 bit etiket, AAD yok; Base64 standart dolgulu, satır sonu yok.
- `kullanici_adi_normal` = `trim()` + `lowercase(Locale.ROOT)`, yalnızca `[a-z0-9._]`.
- Yeni şifre kuralı: en az 8 karakter, en az bir harf ve bir rakam, sicil numarasını içeremez.
- Test vektörleri: `fm-uygulama/app/src/test/resources/test-vektor.json` (v1, kalıcı kayıt) + `test-vektor-v2.json` (geçici kayıt + meta + biber, Python üretir).

### 3.3 Giriş ve şifre akışları (uygulama)
1. `https://raw.githubusercontent.com/<sahip>/fm-ayar/main/kullanicilar.json?t=<zaman>` ve `erisim.enc` indirilir (önbelleğe de yazılır). Raw önbelleği gecikirse API `GET /repos/<sahip>/fm-ayar/contents/...` (kimliksiz) ile tekrar denenir.
2. Kayıt `h` ile bulunur. `gecici=true` ise: girilen şifre sicile eşit olmalı → geçici anahtarla çözülür → **"Yeni şifre belirle" ekranı zorunlu** (geri dönülemez) → yeni salt+anahtarla `ct` yeniden şifrelenir, `gecici=false`, `son_gecerlilik=null` → `fm-ayar`'a yazılır → devam.
3. `gecici=false`: normal şifreyle çözülür.
4. `erisim.enc` K ile çözülür → token. K, token, kullanıcı adı cihazda Android Keystore ile saklanır.
5. Her açılışta `kullanicilar.json` kontrolü: kayıt silinmişse veya `ct` değişmiş ve cihazdaki K ile meta çözülemiyorsa (anahtar yenilendi) oturum kapatılır. Kayıt `gecici=true`'ya dönmüşse (şifre sıfırlandı) oturum kapatılır, ilk giriş akışı başlar.
6. **Şifre değiştir** (Ayarlar): eski şifre + yeni şifre (2 kez) → doğrula → yeniden şifrele → yaz.

### 3.4 Yönetici ekranı: Kullanıcılar (yalnız `rol=yonetici`)
- Liste: her kaydın meta'sı K ile çözülür → sicil, ad, rol, durum (Aktif / İlk giriş bekleniyor + son geçerlilik / Süresi doldu).
- **Ekle:** personel listesinden seç (ya da sicil + ad elle) + rol → geçici kayıt (şifre = sicil, 7 gün). Aynı sicil varsa hata.
- **Şifre sıfırla:** kayıt geçici kayıtla değiştirilir (şifre = sicil, 7 gün). Ekranda: "Kullanıcı adı ve geçici şifre: <sicil>. 7 gün içinde giriş yapıp yeni şifre belirlemeli."
- **Rol değiştir:** yalnızca meta yeniden yazılır.
- **Sil:** kayıt çıkarılır. Uyarı: "Kişinin cihazındaki oturum kapanır. Teknik bilgisi olan biri token'ı saklamış olabilir; tam iptal için PC'den token yenilenmeli."
- Yönetici kendini silemez, kendi rolünü düşüremez; son yöneticiyi silme/düşürme engellenir.

### 3.5 `fm-ayar`'a yazma (tek commit'lik geçmiş)
Contents API **kullanılmaz** (geçmiş biriktirir). Git Data API:
1. `GET /repos/{ayar_repo}/git/ref/heads/main` → mevcut commit sha (iyimser kilit için).
2. Mevcut `kullanicilar.json` okunur, değişiklik **h** bazında uygulanır (başkasının kaydına dokunulmaz).
3. Mevcut ağaçtaki **tüm dosyalar korunur** (`surum.json`, `README.md` dahil): değişen dosyalar için `POST git/blobs` → `POST git/trees` (base_tree = mevcut commit'in ağacı, yalnız değişen yollar) → `POST git/commits` (**parents: []**, mesaj her zaman `ayar: guncelle`) → `PATCH git/refs/heads/main` `{sha, force:true}`.
4. PATCH öncesi ref yeniden okunur; 1. adımdaki sha'dan farklıysa (araya başka yazma girdi) baştan tekrarlanır (en çok 3 kez).
PC script'i ve web de aynı yöntemi kullanır.

**İşlem notu kuralı:** `fm-ayar` herkese açık olduğundan commit mesajı bütün yazma yollarında (uygulama, web, PC) sabit `ayar: guncelle`'dir. Kullanıcı adı, sicil, ad, bunlardan türetilmiş değer (hash öneki dahil) ve işlem türü yazılmaz. Mesaj çağırandan parametre olarak alınmaz; testler her yazma yolunu denetler.

### 3.6 PC script'i
- `ekle <sicil> --rol` → geçici kayıt (şifre sorulmaz). `sifre-sifirla <sicil>` → geçici kayıt. `rol <sicil> <rol>`, `sil <sicil>`, `listele` (meta'dan; yerel kayıt gerekmez).
- `token-yenile`: yeni PAT → `erisim.enc` aynı K ile.
- `anahtar-yenile` (tam iptal): yeni K + yeni token; **tüm kullanıcılar geçici kayda döner** (herkes sicil ile girip yeni şifre belirler). Türetilmiş anahtar saklama (`kullanici-anahtarlari.json`) v2'de kaldırılır.
- `tasi-v2`: `fm-uygulama/config/` → `fm-ayar` taşıma; mevcut kullanıcılara meta eklenir (ad/rol v1 yerel kaydından), ct'ye dokunulmaz (eski `ad/rol` alanları zararsız).
- Rol kısıtı uygulama tarafındadır; token tüm veri deposunu okuyabilir. Yalnızca güvenilen kişilere kullanıcı açılır.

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
Güncelleme uyarısı (v2, kullanıcı isteği): açılışta (ve günde en çok bir kez arka plana gelince) iki herkese açık, token'sız kaynak okunur:
- En son sürüm: `GET https://api.github.com/repos/<sahip>/fm-uygulama/releases/latest` → `tag_name` `v1.0.<n>` → `n`.
- Zorunlu alt sınır: `https://raw.githubusercontent.com/<sahip>/fm-ayar/main/surum.json` → `{"en_az_versionCode": 0, "not": "..."}` (yoksa 0 kabul edilir).
- `versionCode < en_az_versionCode` → **kapatılamayan** pencere: "Bu sürüm artık kullanılamıyor. Güncel uygulamayı indirin." + not + [İndir]; FM girişi engellenir.
- `versionCode < n` → pencere: "Yeni sürüm var (1.0.<n>). Güncel uygulamayı indirin." + [İndir] [Sonra]; "Sonra" o sürüm için 24 saat tekrar sorulmaz.
- [İndir] → sabit linki tarayıcıda açar (`Intent.ACTION_VIEW`). İnternet yoksa / hata olursa sessizce geçilir.
- `surum.json` PC'den `kullanici.py surum --en-az <n> --not "..."` ile yazılır (fm-ayar tek commit yöntemiyle). Actions'ın fm-ayar'a yazması gerekmez (en son sürüm Releases'ten gelir).

## 6. Dışa aktarım biçimi (CSV) — ✅ Yönetim oturumu onayladı (HR-03 girdisi)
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
- İmza: tek ve kalıcı keystore (aksi halde güncelleme kurulmaz). Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `FM_BIBER` (→ `BuildConfig.FM_BIBER`; yoksa derleme durur). Keystore yedeği `fm-gizli/`.
- `versionCode = github.run_number`, `versionName = 1.0.<run_number>`. Depo sahibi derlemede `BuildConfig.GH_SAHIP` olarak (`github.repository_owner`) gömülür; veri deposu adı token dosyasından gelir.
- Tetikleyici: `main`'e push (uygulama dosyaları) + elle çalıştırma. Çıktı: release `v1.0.<n>`, varlık adı **`fm-mesai.apk`**.
- Gizli bilgi kaynak koda yazılmaz. `config/` dışındaki hiçbir dosyada kişisel veri olmaz.

## 8. İş paketleri
| Paket | Sahibi | Çıktı |
|---|---|---|
| A — Android uygulaması + Actions workflow | Android oturumu | `fm-uygulama/` altında derlenebilir proje, `.github/workflows/build.yml`, birim testleri |
| B — PC script'leri | Script oturumu | `scriptler/fm-app/`: `fm_ortak.py` (kripto), `kullanici.py` (ekle/sil/listele/sifre-sifirla/anahtar-yenile/token-yenile), `personel_yukle.py` (Vardiya 2026_2.xlsm → personel.json), `fm_cek.py` (veri deposu → CSV §6), test vektörü üretimi, `prosedurler/GN-04_fm-uygulama-kurulum.md` |
| C — GitHub kurulumu, imza anahtarı, entegrasyon testi, yayın | Proje yöneticisi | depolar, secrets, ilk APK |

## 9. v3 (2026-12-11) — görsel tasarım, yerleşke yetkisi, yıllık rapor
Kullanıcı isteği ve onayı Yönetim oturumu üzerinden (2026-12-11).

### 9.1 Görsel tasarım
Tek kaynak: `F:\SAP Kontrol\fm-tasarim-v3\TASARIM-V3.md` (+ `ONIZLEME.html`, ikonlar). Kararlar §2.1: **Yön B (Hat ve enerji)**, 2×2 karo ana menü, başlatıcı ikonu **A** (`ic_launcher_on_A.xml`, lacivert `#0A3D6E` zemin), M7 rozeti beyaz yazı (`ik_hat_m7`), **her zaman açık tema**, "Kullanıcı ekle" tam ekran. Uygulama planı §10 (v2'nin son hâline göre gözden geçirilerek). Yeni ekranlar (yıllık özet, yerleşke kilidi) aynı bileşenlerle yapılır.

### 9.2 Yerleşke yetkisi
- **Kullanıcının yerleşkesi** = meta'daki isteğe bağlı `"yerleske": "M2"|"M7"` (yönetici atadıysa), yoksa `personel.json`'da `sicil == kullanici_adi` kaydının `yerleske` alanı (aktif/pasif fark etmez).
- `rol=yonetici` → M2 ve M7 serbest (yerleşkesi gösterilir ama kısıt yok).
- `rol=personel` → yalnız kendi yerleşkesi. Yerleşke seçimi adımı atlanır (doğrudan o yerleşkenin personel listesi; başlıkta hat rozeti). Diğer yerleşke gösterilmez.
- Yerleşkesi belirlenemeyen personel kullanıcısı → FM girişi **kapalı**: bant "Yerleşkeniz tanımlı değil. FM girmek için yöneticinize başvurun." Kayıtlarım/Ayarlar açık kalır.
- **Kayıt anında kontrol:** `KayitDeposu` (veya kaydetme kullanım durumu) kaydetme/düzenlemede `yerleskeYetkiliMi(oturum, kayit.yerleske)` çağırır; yetkisizse kayıt yapılmaz, kuyruğa da alınmaz ("Bu yerleşkeye FM girme yetkiniz yok"). Kuyruktaki eski kayıtlar gönderilirken de kontrol edilir; yetkisizler kuyrukta "yetki yok" durumunda kalır (silinmez).
- Yönetici **Kullanıcılar** ekranı: kartta yerleşke rozeti + kaynak ("listeden" / "atanmış" / "tanımsız"). ⋮ menüsüne **"Yerleşke ata"**: Otomatik (listeden) / M2 / M7 → yalnız meta yeniden yazılır. Kullanıcı ekle ekranında yerleşke listeden otomatik dolar, değiştirilebilir.
- Uygulama oturum açıkken yerleşkeyi her açılışta (meta + personel.json) yeniden hesaplar.
- Not: kısıt uygulama tarafındadır (token tüm depoya yazabilir); §3'teki güven modeli geçerli.

### 9.3 Yıllık mesai raporu (yalnız yönetici)
- Ana menüde **"Raporlar"** karosu → üstte `BolumluSecici`: **Aylık | Yıllık**. (Aylık = v2 raporu.)
- Yıllık: yıl seçici (‹ 2026 ›), yerleşke `BolumluSecici` (M2 / M7 / Tümü), sıralama `BolumluSecici` (**Saat ↑** varsayılan / Adet ↑; ikinci dokunuşta yön ↓).
- Satır (personel): baş harf, ad, sicil, hat rozeti; sağda **toplam saat** (22 sp) + FM adedi; altında **son FM tarihi** ve **ortalamaya göre fark** ("ortalamanın 12,5 sa altında" yeşil / "üstünde" turuncu / "ortalamada" ±0,5 sa); B tasarımındaki saat çubuğu (en yükseğe oranla). Dokununca: 12 aylık dağılım (Oca…Ara saat çubukları + sayılar).
- Kapsam: seçili yerleşkenin **aktif personeli** + o yıl FM kaydı olan diğer siciller (listede yok/pasif → "listede yok" çipi). Hiç FM'i olmayan aktif personel **0 sa, 0 adet, son FM "—"** ile listede.
- Hesap: `silindi=true` hariç; süre `sure_dk` (ertesi gün dahil, §4 kuralı) ile; kaydın yerleşkesi `kayit.yerleske`; yıl = `tarih` yılı. Ortalama = listedeki kişilerin (0'lar dahil) toplam saat ortalaması. Özet kutuları: personel, FM adedi, toplam saat, ortalama.
- Sıralama eşitliğinde ad (Türkçe sıralama).
- Veri yükleme: `GET /repos/{veri}/git/trees/main?recursive=1` (1 istek) → `kayitlar/YYYY-MM/*.json` blob sha'ları → sha'sı yerel önbellekte olmayanlar `git/blobs/{sha}` ile indirilir; önbellek cihazda (kişisel veri cihazda kalır, oturum kapatılınca silinir). İlerleme göstergesi "12 ayın 5'i".
- İsteğe bağlı: "CSV" düğmesi (Sicil;Ad_Soyad;Yerleske;FM_Adedi;Toplam_Saat;Son_FM;Ortalamaya_Fark_Saat; §6 kodlama kuralları).
- PC çıktısı (`fm_cek.py --yil`) = bu **7 sütun aynı ad ve sırada** + ek sütunlar (Oca..Ara, Liste). Yıllık CSV yalnız rapordur; HR-03 girdisi aylık §6 CSV'sidir (Yönetim kararı, 2026-12-11).
- Birim testleri: toplama, ertesi gün, silinmiş hariç, 0'lı personel, ortalama farkı, sıralama.

### 9.4 Yayın
Testler geçer → main'e push → Actions `v1.0.<n>`. `surum.json` `en_az_versionCode` **0 kalır** (kullanıcı istemedikçe); `not` = "Yeni görünüm, yerleşke yetkisi, yıllık rapor".

## 10. Web sürümü (PWA) — 2026-12-11
Statik HTML + vanilla JS, `fm-uygulama/web/`, GitHub Pages: https://alimucteba-ai.github.io/fm-uygulama/ (Actions ile yayınlanır). Aynı `fm-ayar`/`fm-veri` depoları ve dosya biçimleri; WebCrypto ile §3.2 kriptosu (Android test vektörleriyle doğrulandı). Token ve K yalnız `sessionStorage`'da; çevrimdışı kuyruk yok.
- **Kullanıcı kararı (2026-12-11): webde `BIBER` gömülmez.** Pages sitesi herkese açıktır; biber gömülürse sayfa kaynağından okunabilir ve §3'te kabul edilen risk (biber yalnız APK içinde) genişler. Sonuç: geçici (sicil) şifreyle ilk giriş ve yeni şifre belirleme yalnız Android uygulamasında yapılır; web yalnız kalıcı şifreyle girer. Derleme `vars.WEB_BIBER` ayarlı değilse biber boş bırakır; ayarlanmayacaktır.

## 11. Vardiya amiri raporu ve düzenli grup ortalaması (kullanıcı isteği, 2026-12-30)

Tek doğru kaynak bu bölümdür; Android ve web aynı kuralı uygular. "Vardiya amiri" = mevcut `rol=personel` (yeni rol eklenmez). Yönetici ekranlarının yetkileri ve düzeni değişmez; yalnız **yıllık ortalaması** §11.5 ile aynı kurala geçer (kullanıcı kararı, 2026-12-30).

### 11.1 Yetki
- `rol=personel` ana menüde **Raporlar** karosunu görür: **Aylık | Yıllık**, **salt okunur**.
- Kapsam yalnız **kendi hattı**: yerleşke seçici gösterilmez, başlıkta hat rozeti olur. Hat, ekrandan değil oturumdan alınır (§9.2 kuralı) ve hesap işlevine zorunlu verilir. Hattı tanımsızsa mevcut "tanımsız" iletisi gösterilir, veri gösterilmez.
- Amir raporunda **düzenle, sil, CSV, tek tek kayıt dökümü (açıklama, giren kişi) yoktur**; yalnız kişi başına toplamlar.
- **Kayıtlarım** aynen kalır: amir kendi girdiği kayıtları düzeltir / siler. Başkasının girdiği kaydı değiştiremez; bu kontrol ekranın yanında kaydetme katmanında da vardır.

### 11.2 İçerik
- Kişiler: `personel.json`'da aktif ve yerleşkesi amirin hattı olan **herkes** (0 FM dahil). Kişinin tüm kayıtları sayılır (`silindi` hariç, aynı `id` bir kez).
- **Aylık:** ay seçici; kişi başına **FM sayısı**, **toplam saat**, son FM tarihi, ortalamaya göre durum.
- **Yıllık:** yıl seçici; kişi başına **toplam FM sayısı**, **toplam saat**, son FM tarihi, ortalamaya göre durum; dokununca **her ayın saati ve FM sayısı** (Oca…Ara).
- Sıralama: Saat / Adet; varsayılan **Saat ↑** (en az gelen en üstte; acil çağrıda önce görülsün).

### 11.3 Düzenli grup ortalaması
- `N` = dönemdeki ay sayısı. Aylık: 1. Yıllık: geçmiş yılda 12; içinde bulunulan yılda **tamamlanmış** ay sayısı (en az 1).
- Kişi **düzenli** sayılır: `adet >= 2 * N` **ve** `aktifAy * 2 >= N` (`aktifAy` = en az bir FM'si olan ay sayısı; içinde bulunulan ayın kayıtları da sayılır). Yani ayda ortalama 1 kez ya da yılda birkaç kez gelen ortalamaya girmez.
- Eşikler adlandırılmış sabittir (`DUZENLI_AYLIK_ADET = 2`, `DUZENLI_AY_ORANI = 0,5`).
- **Ortalama = yalnız düzenli kişilerin toplam süre ortalaması.** Düzenli kişide "ortalamanın X sa altında / üstünde / ortalamada" (±30 dk) yazar. Düzenli olmayanda fark **yazılmaz**, "Düzenli gelmiyor, ortalamaya dahil değil" etiketi olur; saat ve adedi yine görünür.
- Özet kutuları: personel, FM, toplam saat, **düzenli ort. (n kişi)**. Düzenli kişi yoksa ortalama "—" ve fark yazılmaz. Ekranda kuralı anlatan tek satırlık açıklama bulunur.

### 11.4 Ortak test örneği (iki platformda aynı sonuç)
Yıl 2025 (N=12), hepsi M2, her FM 180 dk:

| Kişi | FM | Düzenli | Toplam | Fark |
|---|---|---|---|---|
| A | her ay 2 (24) | evet | 72 sa | 18 sa altında |
| B | her ay 3 (36) | evet | 108 sa | 18 sa üstünde |
| C | her ay 1 (12) | hayır | 36 sa | — |
| D | yılda 2 | hayır | 6 sa | — |
| E | 5 ayda 6'şar (30) | hayır (aktif ay 5) | 90 sa | — |
| F | 0 | hayır | 0 | — |

Düzenli ortalama = **90 sa** (2 kişi). Ayrıca: aylıkta 2 FM düzenli, 1 FM değil; M7 kişisi M2 amirine görünmez; silinmiş kayıt sayılmaz; içinde bulunulan yıl N (Ocak → 1, Aralık → 11); düzenli kişi yokken ortalama boş.

### 11.5 Yönetici yıllık raporu (kullanıcı kararı, 2026-12-30)
- Ortalama, fark metni, "düzenli gelmiyor" etiketi ve özet kutusu §11.3 kuralıyla hesaplanır. §9.3'teki "0'lar dahil herkesin ortalaması" tanımı **geçersizdir**.
- Düzenli grup, seçili yerleşkede (M2 / M7 / Tümü) görünen **aktif listedeki** kişilerden oluşur. "Listede yok" kişiler satır olarak görünür, ortalamaya girmez. Böylece M2 veya M7 seçiliyken yönetici ile o hattın amiri aynı ortalamayı görür.
- Yıllık CSV: sütunlar ve sıra aynı; `Ortalamaya_Fark_Saat` düzenli ortalamaya göredir, düzenli olmayanda **boş** bırakılır. PC çıktısı (`fm_cek.py --yil`) aynı kurala geçer.
- Yönetici aylık raporu (düzenleme/silme, CSV; ortalama yok) aynen kalır.

## 12. Yalnız kendini gören personel (`calisan`) — kullanıcı isteği, 2026-12-31

### 12.1 Roller ve ekran adları
| Rol değeri | Ekran adı | Hesabın yeri | Yetki |
|---|---|---|---|
| `yonetici` | Yönetici | `fm-ayar/kullanicilar.json` | değişmez |
| `personel` | Vardiya amiri (FM girer) | `fm-ayar/kullanicilar.json` | değişmez (§9.2, §11) + talepler |
| `calisan` | Personel (yalnız kendini görür) | **kendi telefonu**; yönetici listesi özel `fm-veri`'de | yalnız kendi FM'leri (salt okunur), talep gönderme, şifre değiştirme |

**Gizlilik kararları (kullanıcı, 2026-12-31):**
- **Gerçek ayrım:** `calisan` cihazına K, `fm-veri`/`fm-ayar` token'ı, personel listesi veya başkasının verisi **hiç inmez**. Aynı telefonda daha önce amir oturumu açıldıysa çıkışta veriler silinir; süren isteklerin sonradan gelen yanıtı yazılmaz.
- **Herkese açık hesap deposu yok:** personel hesabı şifreli hâliyle de hiçbir açık yere (`fm-ayar`, `fm-uygulama`, Pages, APK) konmaz. Giriş **davetle** yapılır (§12.3).
- İlk şifre = sicil, 7 gün.

### 12.2 Depolar ve anahtarlar
| Depo | Görünürlük | İçerik | Yazan |
|---|---|---|---|
| `fm-veri` | özel | `personel-hesaplari.json` (yeni) | yönetici uygulaması, PC script'i |
| `fm-kisisel` | özel | `k/<pid>/profil.json`, `k/<pid>/<YYYY>.json`, `t/<pid>/<YYYY-MM>/<talep>.json`, `d/<pid>.json` (davet durumu), `s/<pid>` (iptal işareti, kalıcı) | amir/yönetici uygulaması, PC script'i, `calisan` (yalnız `t/` ve kendi `d/`) |

- **Kişisel PAT** (ayrı, fine-grained): yalnız `fm-kisisel`, Contents: Read and write. `fm-veri`'yi görebiliyor ya da `fm-ayar`/`fm-uygulama`'ya yazabiliyorsa kurulum reddeder. Mevcut PAT ve `fm-ayar` **hiç değişmez**.
- `Kp`: kişi başına 32 bayt rastgele. `pid`: 16 bayt rastgele (hex, 32 karakter). K'dan türetilmez. **Her davette ikisi de yenilenir.**
- `fm-veri/personel-hesaplari.json`: `{"surum":1,"erisim":{"iv","ct"},"hesaplar":[{"pid","iv","ct"}]}` (pid'e göre sıralı)
  - `erisim.ct` = AES-GCM(K, `{"token","kisisel_repo"}`), AAD `fm-hesap|erisim`.
  - `hesaplar[].ct` = AES-GCM(K, `{"kullanici","ad","rol":"calisan","Kp","pid","yerleske"?,"davet_son","eski"?:[{"pid","Kp"}]}`), AAD `fm-hesap|meta|<pid>`. `davet_son` = davetin son geçerlilik zamanı (ISO). `eski` = önceki davetlerin anahtarları (en yeni başta, en çok 5); taşıma yarıda kalırsa tamamlanabilsin diye.
  - Aynı sicil için en çok bir kayıt (yazarken taze veriyle denetlenir). Çözülemeyen kayıt atlanır ve yazarken korunur.
  - Yazma Contents API ile `sha` vererek; çakışmada taze veriyle baştan (en çok 4 kez). `erisim` eldeki K ile açılmıyorsa (anahtar yenilenmiş) yazılmaz.
  - Dosya yoksa **kişisel depo kurulmamıştır**: hiçbir mevcut akış değişmez, `calisan` eklemek kapalıdır ("Kişisel depo kurulmadı").
- **Eski sürümler ve web** bu dosyayı ve `fm-kisisel`'i hiç okumaz (`fm-veri`'de yalnız `personel.json`, `ayarlar/`, `kayitlar/` okurlar); `calisan`'ı görmezler, giriş yaptıramazlar.
- Aynı sicil `kullanicilar.json`'da da varsa orası geçerlidir. Commit mesajlarında sicil **yazılmaz** (`hesap: ekle` / `davet` / `sil` / `yerleske` / `token` / `anahtar` / `kurulum` / `geri-yukle`).

### 12.3 Davet ve giriş
**Davet metni:** `FMDAVET1.<Base64url, dolgusuz>.` — baytlar: salt (16) + IV (12) + ct+etiket. Anahtar = geçici şifre anahtarı (§3.2: biber + ilk şifre, 210000 tur), AAD = `fm-davet|1|<kullanici_adi_normal>`. Düz metin: `{"p":pid,"x":Kp (Base64),"t":token,"r":kisisel_repo,"s":son geçerlilik (epoch sn)}`. Ad ve sicil davetin içinde **yoktur**.

**Yönetici** (Kullanıcı ekle → Personel, veya "Yeni davet"):
1. Yeni `Kp` + `pid` ile `personel-hesaplari.json` yazılır (öncekiler `eski`'ye).
2. `fm-kisisel`'de tek commit: `d/<pid>.json` yazılır; eski klasörün talepleri yeni anahtarla yeni klasöre taşınır, eski `k/ t/ d/` silinir, `s/<eski pid>` konur.
3. İkisi de bitince davet ekranı açılır: **QR** (önerilen: kişi kendi telefonuyla okutur) ve **Paylaş**. Davet metni saklanmaz; ekran kapanınca yeniden gösterilemez, yeni davet üretilir. Kişisel depoya hiç erişilemiyorsa 1. adımdan önce durulur, hiçbir şey değişmez. 2. adım yarıda kalırsa davet gösterilmez, satır "Davet hazırlanamadı" olarak kalır ve kişinin eski telefonu çalışmayı sürdürür (yayım ve talepler, `d/` dosyası duran `eski` klasörleri de kapsar); "Yeni davet" kalan taşımayı da (`eski` listesinden) tamamlar.

**`d/<pid>.json`** (§12.4 zarfı, Kp): `{"surum":1,"ad","durum":"bekliyor"|"kullanildi","son_gecerlilik","cihaz"?,"zaman"?,"token"?}`. `token` yalnız kişisel PAT yenilenince PC'nin yazdığı yeni token'dır; uygulama açılışta alır. PC, `eski` listesindeki hâlâ duran `d/` dosyalarına da yazar (yarıda kalan davette eski telefon çalışmayı sürdürsün).

**Personel** (giriş ekranı → "Davetim var"): QR okutur ya da metni yapıştırır → sicil + ilk şifre → davet cihazda açılır, süresi denetlenir → `d/<pid>` okunur (`kullanildi` ya da `s/<pid>` varsa reddedilir) → kendi şifresini belirler → `d/<pid>` `sha` ile `kullanildi` + rastgele `cihaz` yapılır → hesap telefona yazılır. Aynı anda iki telefondan yalnız biri başarılı olur. Yanıt kaybolursa aynı ekranda yeniden denenir (kendi `cihaz` değerini tanır).

**Telefondaki hesap:** Android Keystore ile şifreli kayıt; içinde Kp ayrıca kişinin kendi şifresinden türetilen anahtarla şifrelidir (§3.2, AAD `fm-yerel|<kullanici>`). Çıkıştan sonra aynı telefonda sicil + kendi şifresiyle girilir (çevrimdışı da olur). Şifre değiştirme yereldir. Yeni telefon veya unutulan şifre = yeni davet.

**İptal:** açılışta, yenilemede ve talep gönderirken `d/<pid>` yoksa ve `s/<pid>` varsa uygulama oturumu, hesabı ve verileri siler. İkisi de yoksa (depo sorunu) hiçbir şey silinmez.

**İzler:** davet metni günlüğe, kalıcı ekran durumuna, önbelleğe veya yedeğe yazılmaz (`allowBackup=false`; `dataExtractionRules` ile telefondan telefona aktarım da kapalı); bağlantı (URL) kullanılmaz. Kullanılınca pano temizlenir. Davet ve davet açma ekranlarında ekran görüntüsü kapalıdır (`FLAG_SECURE`).

### 12.4 `fm-kisisel` dosyaları
Zarf: `{"surum":1,"iv":"…","ct":"…"}`; ct = AES-GCM(Kp, düz metin), AAD `fm-kisisel|<depodaki yol>` (dosya başka kişiye, yıla veya talebe taşınırsa açılmaz). Düz metin JSON'dur ve UTF-8 boyu 2048'in katı olacak şekilde sonuna **boşluk** eklenir (boy sızmasın).
- `k/<pid>/<YYYY>.json`: `{"surum":1,"yil":2026,"guncelleme":"…","kayitlar":[{"id","yerleske","tarih","baslangic","bitis","ertesi_gun","sure_dk","telafi_turu","aciklama","giren_ad"}]}`. Yalnız o kişinin, `silindi` olmayan kayıtları; aynı `id` birden çoksa `guncelleme_zamani` en yeni olan; tarih, başlangıç, id sıralı. FM yoksa da dosya boş listeyle yazılır.
- `k/<pid>/profil.json`: `{"surum":1,"sicil","ad","yerleske","guncelleme","sorumlular":[{"id","ad","rol"}]}`. Sorumlular: kişinin hattına FM girebilen, ilk girişini yapmış amirler + yöneticiler. `id` = hex HMAC-SHA256(K, `"fm-sorumlu:" + kullanici_adi_normal`) ilk 32 karakter (sicil verilmez).
- `t/<pid>/<YYYY-MM>/<talep>.json`: `{"surum":1,"talepler":[…]}`; ay = FM ayı. Düzeltmede dosya adı `d-<kayit_id>`, hatırlatmada `h-<uuid4>`.

### 12.5 Eşitleme (amir/yönetici → kişisel dosyalar)
- Ne zaman: açılışta, yenilemede, kuyruktan kayıt gönderildikten sonra ve `calisan` ekleme/değiştirme sonrası. İptal işareti olan klasöre yayım yapılmaz, kalan `k/ t/ d/` dosyaları silinir. İşaretsiz klasöre dokunulmaz. Ayrıca PC: `fm_kisisel.py yayimla`.
- Kapsam: her `calisan` için içinde bulunulan ve önceki yıl + profil. Web, eski sürüm ve `zhr093_yukle` ile girilenler de böylece tamamlanır.
- Yöntem: (1) `fm-kisisel` ref'i okunur, (2) **sonra** `fm-veri` ve hesaplar okunur, (3) dosyalar hesaplanır; depodaki çözülüp `guncelleme` dışında aynıysa yazılmaz, çözülemiyorsa (bozulmuş) yeniden yazılır, (4) değişenlerin tümü tek commit (ebeveyn = 1. adımdaki commit), zorlamasız ref güncellemesi. Ref değişmişse baştan (en çok 4 kez). Bu sıra eski verinin yeninin üstüne yazılmasını önler.
- `fm-veri`'deki bir kayıt dosyası veya kaydı çözülemezse hiçbir şey yayımlanmaz (eksik liste gösterilmesin).
- Gönderilmemiş kuyruk kayıtları yayımlanmaz. Çevrimdışıyken yayım yapılmaz.

### 12.6 Talepler
- Türler: **düzeltme** (`kayit_id`, önerilen saatler, açıklama) ve **hatırlatma** (tarih, saatler, not, seçilen sorumlu).
- Alanlar: `id, tur, durum, kayit_id?, tarih, baslangic, bitis, eski_baslangic?, eski_bitis?, aciklama, sorumlu_id?, sorumlu_ad?, olusturma, karar_zamani?, karar_veren?, gerekce?`.
- Durum: `acik` → `geri` (personel) / `kabul` / `ret` (gerekçe zorunlu). Kapanan talep değişmez. Aynı dosyada en çok bir açık talep; aynı gün ve kesişen saatte ikinci açık hatırlatma reddedilir. Kapanmış düzeltmeden sonra yeni talep aynı dosyaya eklenir.
- **Ay kuralı:** FM tarihinin ayı = bugünün ayı (Europe/Istanbul) ve tarih bugünden ileri değil. Tarih, FM'nin **başladığı** gündür. Ekranda ve gönderme katmanında denetlenir.
- Yazma `sha` ile; çakışmada yeniden okunur ve geçiş taze durumda yeniden denetlenir.
- **Kime gider:** düzeltme, kaydı giren amire; hatırlatma, seçilen kişiye. Yönetici hepsini görür. Kaydı giren uygulama kullanıcısı değilse (ör. `sap-zhr093`) yalnız yönetici görür.
- **Kabul kaydı değiştirmez:** FM ekranı önerilen saatlerle açılır; amir kaydeder, mevcut kurallar (hat, sahiplik, çakışma, süre) geçerlidir. Karar kaydetmeden önce cihaza yazılır; kayıt `fm-veri`'ye ulaşınca talep `kabul` olur. Geçici sorunda karar bekler (en çok 7 gün). Kayıt sonradan başkasınca başka saate çevrildiyse talep açık kalır ve uyarı verilir. Kaydetmeden hemen önce talebin hâlâ açık olduğu denetlenir.
- Talepten açılan kayıtta çakışma denetimi amir için de **bütün girenlerin** dosyalarına bakar (aynı mesai iki kez girilmesin). Kişinin listesindeki bir kayıtla kesişen saat için hatırlatma gönderilemez; düzeltme istenir.
- Biçimi geçersiz talepler (elle yazılmış dosya) atlanır.
- Silinmiş kayda talep: personelde "Kayıt silinmiş", amirde yalnız ret.
- `calisan` yalnız çevrimiçi talep gönderir (kuyruk yok). Anlık bildirim yok; açılışta/yenilemede sayı rozeti.

### 12.7 `calisan` ekranları
Bu ay (liste; düzeltme iste; "Mesaim listede yok"), Yıllık (kendi ayları: adet + saat; ortalama ve kıyas yok), Taleplerim (durum, gerekçe, geri çek), Ayarlar (şifre değiştir, güncelleme, çıkış). FM girişi, personel listesi, CSV, Kullanıcılar, Raporlar **yok**.

### 12.8 Rol değişimi ve silme
- `calisan` → `personel`/`yonetici`: önce `fm-ayar`'da geçici şifreli hesap (sicil, 7 gün) açılır, sonra personel hesabı kapatılır. `personel`/`yonetici` → `calisan`: önce davet hazırlanır, sonra `fm-ayar` kaydı silinir. Yarıda kalırsa yeniden denenebilir.
- Amirlikten `calisan`'a inen kişinin eski cihazında K kalmış olabilir; uygulama oturumu ve veriyi siler, tam iptal için PC'den `anahtar-yenile` gerekir (§3.4 uyarısı).
- Aynı sicilin ilk girişi yapılmış amir/yönetici kaydı varken (yarıda kalmış değişim) o kayıt ezilmez; yalnız `calisan` hesabı kapanır.
- Silme: (1) `fm-kisisel`'de tek commit: `s/<pid>` konur, `k/ t/ d/` silinir; (2) `personel-hesaplari.json`'dan kayıt çıkar. Yarıda kalırsa satır "Kapatma yarıda kaldı" olarak kalır, yeniden silinir. Şifreli hâl depo geçmişinde kalır.
- `anahtar-yenile` (PC): `personel-hesaplari.json` yeni K ile yeniden yazılır; Kp, pid ve kişilerin girişi etkilenmez.

### 12.9 Bilinen kalan riskler
- Kişisel PAT her `calisan` cihazında aynıdır: teknik bilgisi olan biri başkasının dosyasını **okuyamaz**, ama silebilir, bozabilir ya da eski şifreli hâline döndürebilir. Eşitleme, kişisel FM dosyalarını onarır; talepler PC yedeğinden döner. İptal işaretini silip ya da başkası için işaret koyup kişiyi yeni davete zorlayabilir (başkasının `pid`'i ağaç listesinde görünür, kime ait olduğu görünmez). `fm-veri`, hesap listesi ve amir hesapları etkilenmez.
- Şifreli dosyaların sayısı ve değişme zamanı bu token'la görülebilir; kime ait oldukları görülmez.
- **Davet metni gizli tutulmalıdır.** Biber herkese açık APK'nın içinde ve ilk şifre sicil olduğundan, daveti ele geçiren teknik bilgili biri siciller deneyerek açabilir: o kişinin FM listesini okur ve kişisel PAT'yi alır (yukarıdaki silme/bozma yetkisi). Süre ve tek kullanım denetimini **uygulama** yapar; daveti kendi aracıyla açan biri bunlara uymaz. Yeni davet anahtarı değiştirir ve eskisini sonraki veriler için işe yaramaz kılar, ama PAT'yi iptal etmez (PAT iptali: `kisisel-token-yenile`). Bu yüzden önerilen yol QR'dır; mesajla gönderilen davet mesajlaşma uygulamasında ve yedeğinde kalır.
  - **Kullanıcı kararı (31.12.2026):** bu iki sınır (ele geçirilen davette sicil denemesi, davetin mesajlaşma uygulamasında kalması) bilinerek QR da Paylaş da açık tutulur. QR önde durur; Paylaş'ta "yalnız ilgili kişiye gönderin, grupta paylaşmayın" uyarısı vardır; metin yapıştırma yedek yoldur.
- Kamera izni yalnız "Kare kodu okut"a basılınca istenir; kamerasız cihaza da kurulur (o cihazda yalnız metin yapıştırma görünür).
- Daveti başkası önce kullanırsa asıl kişi "daha önce kullanılmış" iletisini görür; yönetici yeni davetle öncekini kapatır.
- Davet `kullanildi` yazıldıktan hemen sonra uygulama sistemce kapatılırsa (geri tuşu yazmayı kesmez) hesap telefona yazılmamış olabilir; yeni davet gerekir.
- İptal edilen kişinin telefonu internete çıkmadıkça son indirilen listeyi göstermeyi sürdürür.
- Kişisel PAT'nin süresi yenilenmeden dolarsa bütün personel yeni davet ister; `kisisel-token-yenile` süre dolmadan yapılmalıdır. Telefonlar yeni token'ı eskisiyle okur: eski PAT, herkes uygulamayı bir kez açtıktan sonra silinir. Sızdıysa hemen silinir; o ana kadar açmamış olanlara ve bekleyen davetlere yeni davet gerekir.
- GitHub istek sınırı (saatte 5000) token başına değil hesap başınadır; personel ve amir istekleri aynı sınırı paylaşır. Personel açılışı yaklaşık 7 istek + talep sayısı; açık uygulama en çok 5 dakikada bir tazeler.
- `anahtar-yenile` sonrası eski açık hatırlatmalar yalnız yöneticide görünür (sorumlu kimliği K'dan türer).
- Ay kuralı cihaz saatine dayanır; amir kararı olmadan kayıt değişmediğinden etkisi sınırlıdır.
- Web'de `calisan` girişi yoktur.
