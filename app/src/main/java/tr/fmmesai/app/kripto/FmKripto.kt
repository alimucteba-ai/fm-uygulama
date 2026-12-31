package tr.fmmesai.app.kripto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * TASARIM §3.1-3.2 (v2) — Android ve Python (scriptler/fm-app/fm_ortak.py) birebir aynı:
 *  - Kalıcı şifre anahtarı: PBKDF2-HMAC-SHA256(şifre UTF-8, salt, iter, 32 bayt)
 *  - Geçici şifre anahtarı: aynı PBKDF2, parola = "fm-gecici:" + BIBER + ":" + girilen_geçici_şifre.trim()
 *    (geçici şifre GeciciSifre.uret() ile üretilir; doğrulama yalnızca AES-GCM çözümüyle yapılır)
 *  - Şifreleme: AES/GCM/NoPadding, 12 bayt IV, 128 bit etiket, AAD yok; ct = şifreli metin ‖ etiket
 *  - Base64: standart, dolgulu, satır sonu yok
 *  - Kullanıcı adı karması: hex(sha256("fm:" + ad.trim().lowercase(Locale.ROOT)))
 *  - meta = AES-GCM(K, {"kullanici","ad","rol"}) — rol ve ad için tek doğru kaynak (v1 kayıtta yoksa ct'deki ad/rol)
 *
 * Bu dosya Android'e bağımlı değildir (java.util.Base64, javax.crypto); JVM birim testinde çalışır.
 * PBKDF2 elle (HmacSHA256 ile) uygulanır: SecretKeyFactory'nin şifre karakterlerini bayta çevirme
 * davranışı sağlayıcıya göre değişebildiği için şifre her zaman açıkça UTF-8 baytı olarak kullanılır.
 */

enum class KriptoHataTuru { HATALI_SIFRE, SURESI_DOLDU, BIBER_YOK, ERISIM, LISTE, ANAHTAR }

class KriptoHatasi(mesaj: String, neden: Throwable? = null, val tur: KriptoHataTuru = KriptoHataTuru.HATALI_SIFRE) :
    Exception(mesaj, neden)

/** kullanicilar.json içindeki tek kayıt (v1 ve v2 alanları). */
@Serializable
data class KullaniciKaydi(
    val h: String,
    val salt: String,
    val iter: Int = FmKripto.ITERASYON,
    val iv: String,
    val ct: String,
    val gecici: Boolean = false,
    @SerialName("son_gecerlilik") val sonGecerlilik: String? = null,
    @SerialName("meta_iv") val metaIv: String? = null,
    val meta: String? = null,
    val guncelleme: String? = null,
)

@Serializable
data class KullanicilarDosyasi(
    val surum: Int = 1,
    val kullanicilar: List<KullaniciKaydi> = emptyList(),
)

/** `ct` çözülünce: v2'de {"kullanici","K"}; v1'de ayrıca "ad","rol". */
@Serializable
data class KullaniciBilgisi(
    val kullanici: String,
    @SerialName("K") val k: String,
    val ad: String? = null,
    val rol: String? = null,
)

/** `meta` çözülünce. yerleske (v3, isteğe bağlı): yöneticinin atadığı "M2" / "M7"; yoksa personel.json'dan. */
@Serializable
data class KullaniciMeta(
    val kullanici: String,
    val ad: String,
    val rol: String,
    val yerleske: String? = null,
)

@Serializable
data class ErisimDosyasi(
    val surum: Int = 1,
    val iv: String,
    val ct: String,
)

/** erisim.enc içindeki `ct` çözülünce elde edilen içerik. */
@Serializable
data class ErisimBilgisi(
    val token: String,
    @SerialName("veri_repo") val veriRepo: String,
    @SerialName("ayar_repo") val ayarRepo: String? = null,
    /** Yalnız kişisel depo kurulduysa (TASARIM §12.2). */
    val kisisel: KisiselErisim? = null,
)

/** Geçici şifreyle girip yeni şifre belirleyecek kişi. */
interface IlkGiris {
    val kullanici: String
    val ad: String
}

class GirisCozumu(
    val kayit: KullaniciKaydi,
    override val kullanici: String,
    override val ad: String,
    val rol: String,
    val anahtar: ByteArray,
    val erisim: ErisimBilgisi,
    /** true: geçici şifreyle girildi, yeni şifre belirlenmeli. */
    val gecici: Boolean,
    /** meta'daki atanmış yerleşke (yoksa null; personel.json'dan hesaplanır). */
    val yerleske: String? = null,
) : IlkGiris {
    val hash: String get() = kayit.h
}

object FmKripto {
    const val ITERASYON = 210_000
    const val GECICI_GUN = 7L
    private const val ETIKET_BIT = 128

    val json = Json { ignoreUnknownKeys = true }

    /** Yazarken: null ve varsayılan değerler de yazılır (son_gecerlilik: null gibi). */
    val yazJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rastgele = SecureRandom()
    private val zamanBicimi: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx")

    fun rastgeleBayt(n: Int): ByteArray = ByteArray(n).also { rastgele.nextBytes(it) }

    fun zamanMetni(z: OffsetDateTime): String = z.truncatedTo(ChronoUnit.SECONDS).format(zamanBicimi)

    fun b64(veri: ByteArray): String = Base64.getEncoder().encodeToString(veri)

    /** Standart Base64 çözümü; araya girmiş boşluk/satır sonları yok sayılır. */
    fun b64Coz(metin: String): ByteArray =
        Base64.getDecoder().decode(metin.filterNot { it.isWhitespace() })

    fun hex(veri: ByteArray): String = buildString(veri.size * 2) {
        for (b in veri) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }

    fun sha256(veri: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(veri)

    fun kullaniciAdiNormal(ad: String): String = ad.trim().lowercase(Locale.ROOT)

    /** Kullanıcı adı yalnızca [a-z0-9._] olabilir (TASARIM §3.2). */
    fun kullaniciAdiGecerli(ad: String): Boolean {
        val n = kullaniciAdiNormal(ad)
        return n.isNotEmpty() && n.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }
    }

    fun kullaniciHash(ad: String): String =
        hex(sha256(("fm:" + kullaniciAdiNormal(ad)).toByteArray(StandardCharsets.UTF_8)))

    /** RFC 8018 PBKDF2, PRF = HMAC-SHA256. */
    fun pbkdf2Sha256(sifre: ByteArray, salt: ByteArray, iterasyon: Int, uzunluk: Int = 32): ByteArray {
        require(iterasyon > 0) { "iterasyon > 0 olmalı" }
        require(sifre.isNotEmpty()) { "Şifre boş olamaz" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(sifre, "HmacSHA256"))
        val hLen = mac.macLength
        val blokSayisi = (uzunluk + hLen - 1) / hLen
        val sonuc = ByteArray(uzunluk)
        var konum = 0
        for (i in 1..blokSayisi) {
            mac.update(salt)
            mac.update(
                byteArrayOf((i ushr 24).toByte(), (i ushr 16).toByte(), (i ushr 8).toByte(), i.toByte())
            )
            var u = mac.doFinal()
            val t = u.copyOf()
            for (j in 2..iterasyon) {
                u = mac.doFinal(u)
                for (k in t.indices) t[k] = (t[k].toInt() xor u[k].toInt()).toByte()
            }
            val kopyalanacak = minOf(hLen, uzunluk - konum)
            System.arraycopy(t, 0, sonuc, konum, kopyalanacak)
            konum += kopyalanacak
        }
        return sonuc
    }

    fun sifredenAnahtar(sifre: String, salt: ByteArray, iterasyon: Int): ByteArray =
        pbkdf2Sha256(sifre.toByteArray(StandardCharsets.UTF_8), salt, iterasyon, 32)

    /** Geçici şifre anahtarı: parola malzemesi "fm-gecici:" + biber + ":" + geçici şifre (trim). */
    fun geciciAnahtar(biber: String, geciciSifre: String, salt: ByteArray, iterasyon: Int): ByteArray {
        if (biber.isBlank()) throw KriptoHatasi("Uygulama geçici şifre için yapılandırılmamış.", tur = KriptoHataTuru.BIBER_YOK)
        val sifre = geciciSifre.trim()
        if (sifre.isEmpty()) throw KriptoHatasi("Kullanıcı adı veya şifre hatalı")
        val malzeme = "fm-gecici:" + biber + ":" + sifre
        return pbkdf2Sha256(malzeme.toByteArray(StandardCharsets.UTF_8), salt, iterasyon, 32)
    }

    fun aesGcmCoz(anahtar: ByteArray, iv: ByteArray, ct: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(anahtar, "AES"), GCMParameterSpec(ETIKET_BIT, iv))
        aad?.let { c.updateAAD(it) }
        return c.doFinal(ct)
    }

    fun aesGcmSifrele(anahtar: ByteArray, iv: ByteArray, duz: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(anahtar, "AES"), GCMParameterSpec(ETIKET_BIT, iv))
        aad?.let { c.updateAAD(it) }
        return c.doFinal(duz)
    }

    /** Rastgele IV ile şifreler; (iv, ct) Base64 döner. */
    fun sifrele(anahtar: ByteArray, duz: String, aad: ByteArray? = null): Pair<String, String> {
        val iv = rastgeleBayt(12)
        return b64(iv) to b64(aesGcmSifrele(anahtar, iv, duz.toByteArray(StandardCharsets.UTF_8), aad))
    }

    fun kullanicilarOku(metin: String): KullanicilarDosyasi =
        json.decodeFromString(KullanicilarDosyasi.serializer(), metin)

    fun erisimDosyasiOku(metin: String): ErisimDosyasi =
        json.decodeFromString(ErisimDosyasi.serializer(), metin)

    fun kaydiBul(dosya: KullanicilarDosyasi, kullaniciAdi: String): KullaniciKaydi? {
        val h = kullaniciHash(kullaniciAdi)
        return dosya.kullanicilar.firstOrNull { it.h.equals(h, ignoreCase = true) }
    }

    /** Geçici kaydın süresi dolmuş mu? Tarih okunamıyorsa dolmuş sayılır. */
    fun suresiDoldu(kayit: KullaniciKaydi, simdi: OffsetDateTime): Boolean =
        suresiDoldu(kayit.gecici, kayit.sonGecerlilik, simdi)

    fun suresiDoldu(gecici: Boolean, sonGecerlilik: String?, simdi: OffsetDateTime): Boolean {
        if (!gecici) return false
        val son = sonGecerlilik ?: return false
        return try {
            simdi.isAfter(OffsetDateTime.parse(son))
        } catch (e: Exception) {
            true
        }
    }

    /**
     * Kullanıcı kaydını şifreyle çözer. Geçici kayıtta anahtar girilen şifre + biberden türetilir; ön kontrol yoktur,
     * kayıt çözülebiliyorsa şifre doğrudur. Çözülen geçici kaydın süresi dolmuşsa SURESI_DOLDU.
     * Hata: KriptoHatasi (HATALI_SIFRE / SURESI_DOLDU / BIBER_YOK).
     */
    fun kullaniciCoz(
        kayit: KullaniciKaydi,
        sifre: String,
        biber: String,
        simdi: OffsetDateTime,
    ): KullaniciBilgisi {
        val anahtar = try {
            if (kayit.gecici) {
                geciciAnahtar(biber, sifre, b64Coz(kayit.salt), kayit.iter)
            } else {
                sifredenAnahtar(sifre, b64Coz(kayit.salt), kayit.iter)
            }
        } catch (e: KriptoHatasi) {
            throw e
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı adı veya şifre hatalı", e)
        }
        val bilgi = try {
            val duz = aesGcmCoz(anahtar, b64Coz(kayit.iv), b64Coz(kayit.ct))
            json.decodeFromString(KullaniciBilgisi.serializer(), String(duz, StandardCharsets.UTF_8))
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı adı veya şifre hatalı", e)
        }
        if (suresiDoldu(kayit, simdi)) {
            throw KriptoHatasi("Geçici şifrenin süresi doldu, yöneticinize şifre sıfırlatın.", tur = KriptoHataTuru.SURESI_DOLDU)
        }
        return bilgi
    }

    /** meta'yı K ile çözer; meta yoksa null; K uyuşmazsa KriptoHatasi(ANAHTAR). */
    fun metaCoz(kayit: KullaniciKaydi, k: ByteArray): KullaniciMeta? {
        val iv = kayit.metaIv ?: return null
        val ct = kayit.meta ?: return null
        try {
            val duz = aesGcmCoz(k, b64Coz(iv), b64Coz(ct))
            return json.decodeFromString(KullaniciMeta.serializer(), String(duz, StandardCharsets.UTF_8))
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı bilgisi çözülemedi (anahtar değişmiş)", e, KriptoHataTuru.ANAHTAR)
        }
    }

    /** meta düz metni: {"kullanici","ad","rol"} + atanmışsa "yerleske" (null alan yazılmaz). */
    fun metaMetni(meta: KullaniciMeta): String = buildJsonObject {
        put("kullanici", meta.kullanici)
        put("ad", meta.ad)
        put("rol", meta.rol)
        meta.yerleske?.takeIf { it.isNotBlank() }?.let { put("yerleske", it) }
    }.toString()

    /** meta şifreler: (meta_iv, meta). */
    fun metaSifrele(k: ByteArray, meta: KullaniciMeta): Pair<String, String> = sifrele(k, metaMetni(meta))

    /** erisim.enc içeriğini ana anahtar K ile çözer. K uyuşmazsa KriptoHatasi(ERISIM). */
    fun erisimCoz(dosya: ErisimDosyasi, k: ByteArray): ErisimBilgisi {
        try {
            val duz = aesGcmCoz(k, b64Coz(dosya.iv), b64Coz(dosya.ct))
            return json.decodeFromString(ErisimBilgisi.serializer(), String(duz, StandardCharsets.UTF_8))
        } catch (e: Exception) {
            throw KriptoHatasi("Erişim dosyası çözülemedi", e, KriptoHataTuru.ERISIM)
        }
    }

    /** v2 ct düz metni: yalnızca {"kullanici","K"}. */
    private fun ctIcerigi(kullanici: String, k: ByteArray): String = buildJsonObject {
        put("kullanici", kullaniciAdiNormal(kullanici))
        put("K", b64(k))
    }.toString()

    /** Kalıcı şifreli kayıt (yeni şifre belirleme / şifre değiştirme). meta korunur. */
    fun kaliciKayit(
        eski: KullaniciKaydi,
        kullanici: String,
        k: ByteArray,
        yeniSifre: String,
        simdi: OffsetDateTime,
        iterasyon: Int = ITERASYON,
    ): KullaniciKaydi {
        val salt = rastgeleBayt(16)
        val anahtar = sifredenAnahtar(yeniSifre, salt, iterasyon)
        val (iv, ct) = sifrele(anahtar, ctIcerigi(kullanici, k))
        return eski.copy(
            h = kullaniciHash(kullanici),
            salt = b64(salt),
            iter = iterasyon,
            iv = iv,
            ct = ct,
            gecici = false,
            sonGecerlilik = null,
            guncelleme = zamanMetni(simdi),
        )
    }

    /** Geçici kayıt (ekleme / şifre sıfırlama): geçici şifre GeciciSifre.uret() ile üretilir, süre 7 gün. */
    fun geciciKayit(
        kullanici: String,
        geciciSifre: String,
        k: ByteArray,
        meta: KullaniciMeta,
        biber: String,
        simdi: OffsetDateTime,
        iterasyon: Int = ITERASYON,
    ): KullaniciKaydi {
        val salt = rastgeleBayt(16)
        val anahtar = geciciAnahtar(biber, geciciSifre, salt, iterasyon)
        val (iv, ct) = sifrele(anahtar, ctIcerigi(kullanici, k))
        val (metaIv, metaCt) = metaSifrele(k, meta)
        return KullaniciKaydi(
            h = kullaniciHash(kullanici),
            salt = b64(salt),
            iter = iterasyon,
            iv = iv,
            ct = ct,
            gecici = true,
            sonGecerlilik = zamanMetni(simdi.plusDays(GECICI_GUN)),
            metaIv = metaIv,
            meta = metaCt,
            guncelleme = zamanMetni(simdi),
        )
    }

    /** Giriş akışının (TASARIM §3.3 adım 2-4) tamamı; ağdan bağımsız, birim testte de kullanılır. */
    fun girisCoz(
        kullanicilarJson: String,
        erisimJson: String,
        kullaniciAdi: String,
        sifre: String,
        biber: String,
        simdi: OffsetDateTime,
    ): GirisCozumu {
        val dosya = try {
            kullanicilarOku(kullanicilarJson)
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı listesi okunamadı", e, KriptoHataTuru.LISTE)
        }
        val kayit = kaydiBul(dosya, kullaniciAdi) ?: throw KriptoHatasi("Kullanıcı adı veya şifre hatalı")
        val bilgi = kullaniciCoz(kayit, sifre, biber, simdi)
        val k = try {
            b64Coz(bilgi.k)
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı anahtarı bozuk", e, KriptoHataTuru.ANAHTAR)
        }
        val meta = metaCoz(kayit, k)
        val erisimDosyasi = try {
            erisimDosyasiOku(erisimJson)
        } catch (e: Exception) {
            throw KriptoHatasi("Erişim dosyası okunamadı", e, KriptoHataTuru.ERISIM)
        }
        val erisim = erisimCoz(erisimDosyasi, k)
        val kullanici = kullaniciAdiNormal(bilgi.kullanici.ifBlank { kullaniciAdi })
        return GirisCozumu(
            kayit = kayit,
            kullanici = kullanici,
            ad = meta?.ad ?: bilgi.ad ?: kullanici,
            rol = meta?.rol ?: bilgi.rol ?: "personel",
            anahtar = k,
            erisim = erisim,
            gecici = kayit.gecici,
            yerleske = meta?.yerleske?.takeIf { it.isNotBlank() },
        )
    }
}
