# FM Mesai — Android uygulaması

Ekip liderleri ve yetkili personelin M2/M7 yerleşkelerindeki fazla mesai (FM) kayıtlarını telefondan girmesi için Android uygulaması. Tasarım: `TASARIM.md`.

Bu depo **herkese açıktır**; burada kişisel veri (isim, sicil, FM kaydı) bulunmaz.

| Depo | Görünürlük | İçerik |
|---|---|---|
| `fm-uygulama` (bu depo) | açık | kaynak kod, Actions, Releases (APK) |
| `fm-veri` | **özel** | `personel.json`, `ayarlar/telafi-turleri.json`, `kayitlar/YYYY-MM/<kullanici>.json` |
| `fm-ayar` | açık, tek commit'lik geçmiş | `kullanicilar.json`, `erisim.enc` (şifreli), `surum.json` |

## Kullanıcılar ve şifreler (v2)

- Kullanıcı adı = sicil no. Ekleme ve sıfırlamada geçici şifre `GeciciSifre.uret()` ile üretilir (şimdilik sicil no), 7 gün geçerlidir ve yöneticiye tek bir pencerede gösterilir. Geçici kayıt, girilen şifre + biber ile çözülebiliyorsa geçerlidir (ön kontrol yok). İlk girişte kişi kendi şifresini belirler (en az 8 karakter, harf + rakam, sicili içeremez).
- Yönetici uygulamadan kullanıcı ekler, şifre sıfırlar, rol değiştirir, siler (**Kullanıcılar** ekranı). Herkes **Ayarlar → Şifre değiştir** ile şifresini değiştirir.
- Ad ve rol `kullanicilar.json` içindeki `meta` alanında (ana anahtar K ile şifreli) tutulur; uygulama her açılışta rolü oradan okur.
- Uygulama `fm-ayar`'a Git Data API ile yazar: her yazma tek, ebeveynsiz bir commit oluşturur (geçmiş birikmez), diğer dosyalar korunur, yalnızca ilgili kullanıcı kaydı değişir.
- Açılışta: kayıt silinmişse oturum kapanır ve cihaz verisi silinir; şifre sıfırlanmışsa veya anahtarlar yenilenmişse yeniden giriş istenir.

## v3 (görünüm, yerleşke yetkisi, yıllık rapor)

- **Görünüm:** `F:\SAP Kontrol\fm-tasarim-v3\TASARIM-V3.md` Yön B (hat ve enerji). Her zaman açık tema, grafit üst çubuk + sarı şerit, sarı ana buton (2 dp grafit kenar), en az 56 dp dokunma alanı, büyük yazı. Kod: `ui/tema/*` (renk, tipografi, ölçü), `ui/bilesen/*` (FmButon, FmAlan, SecimKutusu, BolumluSecici, FmKart, Bant, DurumCipi, HatRozeti, FmDiyalog, çizimler), `res/drawable/ik_*.xml` (özgün ikon seti), başlatıcı ikonu A (lacivert zemin). M2/M7 hat rozetleri resmi renklerde, M7 beyaz yazılı (kullanıcı kararı).
- **Yerleşke yetkisi (TASARIM §9.2):** kullanıcının yerleşkesi meta'daki isteğe bağlı `yerleske` (yönetici atadıysa), yoksa `personel.json`'da sicil eşlemesi. Yönetici M2 ve M7 girer; personel yalnız kendi yerleşkesine girer (seçim adımı yok); yerleşkesi tanımsız personelde FM girişi kapalıdır. Kontrol kaydetme anında da yapılır; kuyruktaki yetkisiz kayıtlar gönderilmez, "Yetki yok" çipiyle kuyrukta kalır. Yönetici **Kullanıcılar** ekranında rozet + kaynak (listeden / atanmış / tanımsız) görür ve "Yerleşke ata" ile değiştirir.
- **Yıllık rapor (TASARIM §9.3):** Raporlar → Yıllık. Yıl, yerleşke, sıralama (Saat ↑ varsayılan / Adet; ikinci dokunuş yönü çevirir). Aktif personelin tamamı (0 saatliler dahil) + o yıl FM'i olan diğer siciller ("listede yok"). Ortalamaya fark, son FM, saat çubuğu, dokununca 12 aylık dağılım. Veri `git/trees` (tek istek) + blob sha önbelleği ile yüklenir; önbellek cihazda kalır, oturum kapanınca silinir. İsteğe bağlı CSV: `FM-APP-YILLIK_<yıl>_<M2|M7|TUMU>_<tarih>.csv` (Sicil;Ad_Soyad;Yerleske;FM_Adedi;Toplam_Saat;Son_FM;Ortalamaya_Fark_Saat).

## Güncelleme uyarısı

Açılışta (ve günde en çok bir kez arka plandan dönüşte) `releases/latest` ve `fm-ayar/surum.json` (`{"en_az_versionCode": n, "not": "..."}`) okunur. Sürüm `en_az_versionCode` altındaysa kapatılamayan "Bu sürüm artık kullanılamıyor" penceresi çıkar ve FM girişi engellenir; yalnızca daha yeni sürüm varsa [İndir] [Sonra] sorulur ("Sonra" o sürüm için 24 saat). İnternet yoksa sessiz geçilir.

## İndirme

Her sürümde aynı link:

```
https://github.com/<sahip>/fm-uygulama/releases/latest/download/fm-mesai.apk
```

Uygulama açılışta yeni sürümü denetler ve "Yeni sürüm var" uyarısıyla aynı linki gösterir. İmza anahtarı sabit olduğu için yeni APK eskisinin üzerine kurulur; veriler GitHub'da olduğundan kayıp olmaz.

## Derleme

Gradle wrapper yoktur; proje yalnızca GitHub Actions'ta derlenir (`.github/workflows/build.yml`):

- `main` dalına `app/**`, Gradle dosyaları veya workflow değişikliği gelince ya da elle (**Run workflow**) çalışır. Belge (`*.md`) değişikliği derleme başlatmaz.
- Ubuntu + Temurin JDK 17 + Gradle 8.10.2 → `gradle :app:testDebugUnitTest :app:assembleRelease`
- Çıktı: `v1.0.<run_number>` sürümü, varlık adı `fm-mesai.apk` (en son sürüm olarak işaretlenir).
- `versionCode = run_number`, `versionName = 1.0.<run_number>`, `BuildConfig.GH_SAHIP = github.repository_owner`, `BuildConfig.FM_BIBER = secrets.FM_BIBER`.

Sürümler: AGP 8.7.3, Kotlin 2.1.0 (Compose compiler eklentisi), Compose BOM 2024.10.01, compileSdk/targetSdk 35, minSdk 26.

Yerelde derlemek için (Android SDK + JDK 17 + Gradle 8.10.x gerekir):

```
gradle :app:testDebugUnitTest :app:assembleDebug -PGH_SAHIP=<sahip>
```

Debug derlemesinde `FM_BIBER` ortam değişkeni yoksa geçici şifreyle giriş ve kullanıcı ekleme/sıfırlama çalışmaz; release derlemesi `FM_BIBER` olmadan durur.

## Secrets (Settings → Secrets and variables → Actions)

| Secret | İçerik |
|---|---|
| `KEYSTORE_BASE64` | İmza anahtarı dosyasının (keystore) satır sonu olmayan Base64 hali. PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("fm-mesai.jks"))` |
| `KEYSTORE_PASSWORD` | Keystore şifresi |
| `KEY_ALIAS` | Anahtar takma adı |
| `KEY_PASSWORD` | Anahtar şifresi |
| `FM_BIBER` | Geçici şifre biberi: 32 rastgele baytın Base64'ü (PC'de `fm-gizli/biber.txt` ile **aynı**). Değişirse bekleyen tüm geçici şifreler geçersiz olur. |

Keystore'un ve biberin yedeği yalnızca `F:\SAP Kontrol\fm-gizli\` altındadır; keystore kaybolursa mevcut kurulumlar güncellenemez.

## Klasörler

- `app/` — uygulama kaynak kodu (Kotlin + Jetpack Compose, Material 3)
  - `kripto/FmKripto.kt` — PBKDF2-HMAC-SHA256 + AES-256-GCM, geçici (biberli) anahtar, meta (Python `fm_ortak.py` ile birebir aynı; Android'e bağımlı değil)
  - `veri/` — GitHub istemcisi (Contents API + Git Data API), `fm-ayar` işlemleri, kullanıcı yönetimi, kayıt kuralları, CSV, çevrimdışı kuyruk
  - `ui/` — ekranlar; `ui/tema` (Yön B token'ları), `ui/bilesen` (ortak bileşenler)
- `app/src/test/` — JVM birim testleri (kripto v1/v2, FM kuralları, ayar kuralları, yerleşke yetkisi, yıllık rapor hesabı); `resources/test-vektor.json` (v1) ve `test-vektor-v2.json` (geçici kayıt + meta + test biberi) PC script'iyle üretilir (yoksa ilgili test atlanır)
- `config/` — v1 kalıntısı; v2'de kullanıcı ve erişim dosyaları `fm-ayar` deposundadır
