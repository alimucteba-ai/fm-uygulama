package tr.fmmesai.app.kripto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * TASARIM §3.2 — Android ve Python (scriptler/fm-app/fm_ortak.py) birebir aynı:
 *  - Kullanıcı anahtarı: PBKDF2-HMAC-SHA256(şifre UTF-8, salt, iter=210000, 32 bayt)
 *  - Şifreleme: AES/GCM/NoPadding, 12 bayt IV, 128 bit etiket, AAD yok; ct = şifreli metin ‖ etiket
 *  - Base64: standart, dolgulu, satır sonu yok
 *  - Kullanıcı adı karması: hex(sha256("fm:" + ad.trim().lowercase(Locale.ROOT)))
 *
 * Bu dosya Android'e bağımlı değildir (java.util.Base64, javax.crypto); JVM birim testinde çalışır.
 * PBKDF2 elle (HmacSHA256 ile) uygulanır: SecretKeyFactory'nin şifre karakterlerini bayta çevirme
 * davranışı sağlayıcıya göre değişebildiği için şifre her zaman açıkça UTF-8 baytı olarak kullanılır.
 */

class KriptoHatasi(mesaj: String, neden: Throwable? = null) : Exception(mesaj, neden)

@Serializable
data class KullaniciKaydi(
    val h: String,
    val salt: String,
    val iter: Int = FmKripto.ITERASYON,
    val iv: String,
    val ct: String,
)

@Serializable
data class KullanicilarDosyasi(
    val surum: Int = 1,
    val kullanicilar: List<KullaniciKaydi> = emptyList(),
)

/** kullanicilar.json içindeki `ct` çözülünce elde edilen içerik. */
@Serializable
data class KullaniciBilgisi(
    val kullanici: String,
    val ad: String,
    val rol: String,
    @SerialName("K") val k: String,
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
)

class GirisCozumu(
    val hash: String,
    val kullanici: KullaniciBilgisi,
    val anahtar: ByteArray,
    val erisim: ErisimBilgisi,
)

object FmKripto {
    const val ITERASYON = 210_000
    private const val ETIKET_BIT = 128

    val json = Json { ignoreUnknownKeys = true }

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

    fun aesGcmCoz(anahtar: ByteArray, iv: ByteArray, ct: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(anahtar, "AES"), GCMParameterSpec(ETIKET_BIT, iv))
        return c.doFinal(ct)
    }

    fun aesGcmSifrele(anahtar: ByteArray, iv: ByteArray, duz: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(anahtar, "AES"), GCMParameterSpec(ETIKET_BIT, iv))
        return c.doFinal(duz)
    }

    fun kullanicilarOku(metin: String): KullanicilarDosyasi =
        json.decodeFromString(KullanicilarDosyasi.serializer(), metin)

    fun erisimDosyasiOku(metin: String): ErisimDosyasi =
        json.decodeFromString(ErisimDosyasi.serializer(), metin)

    fun kaydiBul(dosya: KullanicilarDosyasi, kullaniciAdi: String): KullaniciKaydi? {
        val h = kullaniciHash(kullaniciAdi)
        return dosya.kullanicilar.firstOrNull { it.h.equals(h, ignoreCase = true) }
    }

    /** Kullanıcı kaydını şifreyle çözer. Şifre yanlışsa KriptoHatasi. */
    fun kullaniciCoz(kayit: KullaniciKaydi, sifre: String): KullaniciBilgisi {
        try {
            val anahtar = sifredenAnahtar(sifre, b64Coz(kayit.salt), kayit.iter)
            val duz = aesGcmCoz(anahtar, b64Coz(kayit.iv), b64Coz(kayit.ct))
            return json.decodeFromString(KullaniciBilgisi.serializer(), String(duz, StandardCharsets.UTF_8))
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı adı veya şifre hatalı", e)
        }
    }

    /** erisim.enc içeriğini ana anahtar K ile çözer. K uyuşmazsa KriptoHatasi. */
    fun erisimCoz(dosya: ErisimDosyasi, k: ByteArray): ErisimBilgisi {
        try {
            val duz = aesGcmCoz(k, b64Coz(dosya.iv), b64Coz(dosya.ct))
            return json.decodeFromString(ErisimBilgisi.serializer(), String(duz, StandardCharsets.UTF_8))
        } catch (e: Exception) {
            throw KriptoHatasi("Erişim dosyası çözülemedi", e)
        }
    }

    /** Giriş akışının (TASARIM §3.3 adım 2-3) tamamı; ağdan bağımsız, birim testte de kullanılır. */
    fun girisCoz(kullanicilarJson: String, erisimJson: String, kullaniciAdi: String, sifre: String): GirisCozumu {
        val dosya = try {
            kullanicilarOku(kullanicilarJson)
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı listesi okunamadı", e)
        }
        val kayit = kaydiBul(dosya, kullaniciAdi) ?: throw KriptoHatasi("Kullanıcı adı veya şifre hatalı")
        val bilgi = kullaniciCoz(kayit, sifre)
        val k = try {
            b64Coz(bilgi.k)
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı anahtarı bozuk", e)
        }
        val erisimDosyasi = try {
            erisimDosyasiOku(erisimJson)
        } catch (e: Exception) {
            throw KriptoHatasi("Erişim dosyası okunamadı", e)
        }
        val erisim = erisimCoz(erisimDosyasi, k)
        return GirisCozumu(kayit.h, bilgi, k, erisim)
    }
}
