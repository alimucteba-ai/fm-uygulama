# FM Mesai — Android uygulaması

Ekip liderleri ve yetkili personelin M2/M7 yerleşkelerindeki fazla mesai (FM) kayıtlarını telefondan girmesi için Android uygulaması. Tasarım: `TASARIM.md`.

Bu depo **herkese açıktır**; burada kişisel veri (isim, sicil, FM kaydı) bulunmaz. Kayıtlar özel `fm-veri` deposunda tutulur.

## İndirme

Her sürümde aynı link:

```
https://github.com/<sahip>/fm-uygulama/releases/latest/download/fm-mesai.apk
```

Uygulama açılışta yeni sürümü denetler ve "Yeni sürüm var" uyarısıyla aynı linki gösterir. İmza anahtarı sabit olduğu için yeni APK eskisinin üzerine kurulur; veriler GitHub'da olduğundan kayıp olmaz.

## Derleme

Gradle wrapper yoktur; proje yalnızca GitHub Actions'ta derlenir (`.github/workflows/build.yml`):

- `main` dalına `app/**`, Gradle dosyaları veya workflow değişikliği gelince ya da elle (**Run workflow**) çalışır. `config/**` değişikliği derleme başlatmaz.
- Ubuntu + Temurin JDK 17 + Gradle 8.10.2 → `gradle :app:testDebugUnitTest :app:assembleRelease`
- Çıktı: `v1.0.<run_number>` sürümü, varlık adı `fm-mesai.apk` (en son sürüm olarak işaretlenir).
- `versionCode = run_number`, `versionName = 1.0.<run_number>`, `BuildConfig.GH_SAHIP = github.repository_owner`.

Sürümler: AGP 8.7.3, Kotlin 2.1.0 (Compose compiler eklentisi), Compose BOM 2024.10.01, compileSdk/targetSdk 35, minSdk 26.

Yerelde derlemek için (Android SDK + JDK 17 + Gradle 8.10.x gerekir):

```
gradle :app:testDebugUnitTest :app:assembleDebug -PGH_SAHIP=<sahip>
```

## Secrets (Settings → Secrets and variables → Actions)

| Secret | İçerik |
|---|---|
| `KEYSTORE_BASE64` | İmza anahtarı dosyasının (keystore) satır sonu olmayan Base64 hali. PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("fm-mesai.jks"))` |
| `KEYSTORE_PASSWORD` | Keystore şifresi |
| `KEY_ALIAS` | Anahtar takma adı |
| `KEY_PASSWORD` | Anahtar şifresi |

Keystore'un yedeği yalnızca `F:\SAP Kontrol\fm-gizli\` altındadır; kaybolursa mevcut kurulumlar güncellenemez.

## Klasörler

- `app/` — uygulama kaynak kodu (Kotlin + Jetpack Compose, Material 3)
  - `kripto/FmKripto.kt` — PBKDF2-HMAC-SHA256 + AES-256-GCM (Python `fm_ortak.py` ile birebir aynı; Android'e bağımlı değil)
  - `veri/` — GitHub Contents API istemcisi, kayıt kuralları, CSV, çevrimdışı kuyruk
  - `ui/` — ekranlar
- `app/src/test/` — JVM birim testleri; `resources/test-vektor.json` PC script'iyle üretilir (yoksa ilgili test atlanır)
- `config/` — `kullanicilar.json`, `erisim.enc` (şifreli; PC script'leri üretir, elle düzenlenmez)
