package tr.fmmesai.app.kripto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.Transient
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/*
 * TASARIM §12 — yalnız kendini gören personel (`calisan`) hesapları ve kişisel dosya zarfı.
 * Bu kişilerin cihazına K inmez; her şey kişiye özel Kp ile açılır. PC karşılığı: scriptler/fm-app/fm_hesap.py.
 */

/** fm-hesap/hesaplar.json içindeki tek kayıt (§12.3). */
@Serializable
data class HesapKaydi(
    val h: String,
    val salt: String,
    val iter: Int = FmKripto.ITERASYON,
    val iv: String,
    val ct: String,
    val gecici: Boolean = false,
    @SerialName("son_gecerlilik") val sonGecerlilik: String? = null,
    @SerialName("erisim_iv") val erisimIv: String,
    val erisim: String,
    @SerialName("meta_iv") val metaIv: String,
    val meta: String,
    val guncelleme: String? = null,
)

@Serializable
data class HesaplarDosyasi(
    val surum: Int = 1,
    val hesaplar: List<HesapKaydi> = emptyList(),
    /** Çözülemeyen kayıtlar: atlanır, yazarken olduğu gibi korunur. */
    @Transient val okunamayan: List<JsonElement> = emptyList(),
)

@Serializable
private data class HesapAnahtari(val kullanici: String, @SerialName("Kp") val kp: String)

/** erisim.enc içindeki isteğe bağlı `kisisel` alanı (§12.2). */
@Serializable
data class KisiselErisim(
    val token: String,
    @SerialName("kisisel_repo") val kisiselRepo: String,
    @SerialName("hesap_repo") val hesapRepo: String,
)

/** Kişinin kendi cihazında Kp ile açtığı erişim. */
@Serializable
data class HesapErisimi(
    val token: String,
    @SerialName("kisisel_repo") val kisiselRepo: String,
    @SerialName("hesap_repo") val hesapRepo: String,
    val pid: String,
    val ad: String,
)

/** K ile şifreli; yalnız amir/yönetici açar. */
@Serializable
data class HesapMeta(
    val kullanici: String,
    val ad: String,
    val rol: String = HesapKripto.ROL,
    @SerialName("Kp") val kp: String,
    val pid: String,
    val yerleske: String? = null,
)

/** Kişisel dosya zarfı (§12.4). */
@Serializable
data class Zarf(val surum: Int = 1, val iv: String, val ct: String)

class CalisanCozumu(val kayit: HesapKaydi, override val kullanici: String, val kp: ByteArray, val erisim: HesapErisimi) : IlkGiris {
    override val ad: String get() = erisim.ad
}

object HesapKripto {
    const val ROL = "calisan"
    private const val DOLGU = 2048

    /** null alanlar yazılmaz. */
    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private fun hmacHex(anahtar: ByteArray, metin: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(anahtar, "HmacSHA256"))
        return FmKripto.hex(mac.doFinal(metin.toByteArray(StandardCharsets.UTF_8)))
    }

    fun hesapHash(biber: String, kullanici: String): String {
        if (biber.isBlank()) throw KriptoHatasi("Uygulama personel hesabı için yapılandırılmamış.", tur = KriptoHataTuru.BIBER_YOK)
        return hmacHex(biber.toByteArray(StandardCharsets.UTF_8), "fm-hesap:" + FmKripto.kullaniciAdiNormal(kullanici))
    }

    fun sorumluKimligi(k: ByteArray, kullanici: String): String =
        hmacHex(k, "fm-sorumlu:" + FmKripto.kullaniciAdiNormal(kullanici)).take(32)

    fun yeniKp(): ByteArray = FmKripto.rastgeleBayt(32)

    fun yeniPid(): String = FmKripto.hex(FmKripto.rastgeleBayt(16))

    private fun aad(alan: String, h: String) = "fm-hesap|$alan|$h".toByteArray(StandardCharsets.UTF_8)

    /** Tek bozuk kayıt diğerlerini okunamaz yapmaz. Dosyanın kendisi bozuksa istisna. */
    fun oku(metin: String): HesaplarDosyasi {
        val kok = json.parseToJsonElement(metin) as? JsonObject ?: throw IllegalArgumentException("hesaplar.json biçimi geçersiz")
        val dizi = kok["hesaplar"] as? JsonArray ?: throw IllegalArgumentException("hesaplar.json: hesaplar yok")
        val iyi = mutableListOf<HesapKaydi>()
        val bozuk = mutableListOf<JsonElement>()
        for (e in dizi) {
            try {
                iyi += json.decodeFromJsonElement(HesapKaydi.serializer(), e)
            } catch (ex: Exception) {
                bozuk += e
            }
        }
        return HesaplarDosyasi((kok["surum"] as? JsonPrimitive)?.intOrNull ?: 1, iyi, bozuk)
    }

    fun yaz(d: HesaplarDosyasi): String {
        val kok = FmKripto.yazJson.encodeToJsonElement(HesaplarDosyasi.serializer(), d.copy(hesaplar = d.hesaplar.sortedBy { it.h })) as JsonObject
        val hepsi = JsonArray((kok["hesaplar"] as? JsonArray).orEmpty() + d.okunamayan)
        return FmKripto.yazJson.encodeToString(JsonElement.serializer(), JsonObject(kok + ("hesaplar" to hepsi))) + "\n"
    }

    fun bul(d: HesaplarDosyasi, h: String): HesapKaydi? = d.hesaplar.firstOrNull { it.h.equals(h, ignoreCase = true) }

    private fun metin(anahtar: ByteArray, iv: String, ct: String, aad: ByteArray): String =
        String(FmKripto.aesGcmCoz(anahtar, FmKripto.b64Coz(iv), FmKripto.b64Coz(ct), aad), StandardCharsets.UTF_8)

    private fun anahtarSifrele(h: String, kullanici: String, kp: ByteArray, sifreAnahtari: ByteArray): Pair<String, String> =
        FmKripto.sifrele(
            sifreAnahtari,
            json.encodeToString(HesapAnahtari.serializer(), HesapAnahtari(FmKripto.kullaniciAdiNormal(kullanici), FmKripto.b64(kp))),
            aad("ct", h),
        )

    /** Yeni hesap veya şifre sıfırlama: geçici şifreli, 7 gün. meta içindeki Kp ve pid kullanılır. */
    fun geciciHesap(
        meta: HesapMeta,
        geciciSifre: String,
        k: ByteArray,
        erisim: KisiselErisim,
        biber: String,
        simdi: OffsetDateTime,
        iterasyon: Int = FmKripto.ITERASYON,
    ): HesapKaydi {
        val h = hesapHash(biber, meta.kullanici)
        val kp = FmKripto.b64Coz(meta.kp)
        val salt = FmKripto.rastgeleBayt(16)
        val (iv, ct) = anahtarSifrele(h, meta.kullanici, kp, FmKripto.geciciAnahtar(biber, geciciSifre, salt, iterasyon))
        val kisi = HesapErisimi(erisim.token, erisim.kisiselRepo, erisim.hesapRepo, meta.pid, meta.ad)
        val (eIv, eCt) = FmKripto.sifrele(kp, json.encodeToString(HesapErisimi.serializer(), kisi), aad("erisim", h))
        val taban = HesapKaydi(
            h = h, salt = FmKripto.b64(salt), iter = iterasyon, iv = iv, ct = ct, gecici = true,
            sonGecerlilik = FmKripto.zamanMetni(simdi.plusDays(FmKripto.GECICI_GUN)),
            erisimIv = eIv, erisim = eCt, metaIv = "", meta = "", guncelleme = FmKripto.zamanMetni(simdi),
        )
        return metaYaz(taban, meta, k)
    }

    /** Kişinin kendi belirlediği şifre; erisim ve meta korunur. */
    fun kaliciHesap(
        eski: HesapKaydi,
        kullanici: String,
        kp: ByteArray,
        yeniSifre: String,
        simdi: OffsetDateTime,
        iterasyon: Int = FmKripto.ITERASYON,
    ): HesapKaydi {
        val salt = FmKripto.rastgeleBayt(16)
        val (iv, ct) = anahtarSifrele(eski.h, kullanici, kp, FmKripto.sifredenAnahtar(yeniSifre, salt, iterasyon))
        return eski.copy(
            salt = FmKripto.b64(salt), iter = iterasyon, iv = iv, ct = ct, gecici = false, sonGecerlilik = null,
            guncelleme = FmKripto.zamanMetni(simdi),
        )
    }

    fun metaYaz(kayit: HesapKaydi, meta: HesapMeta, k: ByteArray): HesapKaydi {
        val (iv, ct) = FmKripto.sifrele(k, json.encodeToString(HesapMeta.serializer(), meta), aad("meta", kayit.h))
        return kayit.copy(metaIv = iv, meta = ct)
    }

    /** K uyuşmazsa veya kayıt bozuksa null. */
    fun metaCoz(kayit: HesapKaydi, k: ByteArray): HesapMeta? = try {
        json.decodeFromString(HesapMeta.serializer(), metin(k, kayit.metaIv, kayit.meta, aad("meta", kayit.h)))
    } catch (e: Exception) {
        null
    }

    /** Kp uyuşmazsa veya kayıt bozuksa null. */
    fun erisimCoz(kayit: HesapKaydi, kp: ByteArray): HesapErisimi? = try {
        json.decodeFromString(HesapErisimi.serializer(), metin(kp, kayit.erisimIv, kayit.erisim, aad("erisim", kayit.h)))
    } catch (e: Exception) {
        null
    }

    /** Giriş: şifreyle Kp, Kp ile erişim. Hatalar FmKripto.kullaniciCoz ile aynı türlerde. */
    fun coz(kayit: HesapKaydi, sifre: String, biber: String, simdi: OffsetDateTime): CalisanCozumu {
        val a = try {
            val salt = FmKripto.b64Coz(kayit.salt)
            val anahtar = if (kayit.gecici) FmKripto.geciciAnahtar(biber, sifre, salt, kayit.iter)
            else FmKripto.sifredenAnahtar(sifre, salt, kayit.iter)
            json.decodeFromString(HesapAnahtari.serializer(), metin(anahtar, kayit.iv, kayit.ct, aad("ct", kayit.h)))
        } catch (e: KriptoHatasi) {
            throw e
        } catch (e: Exception) {
            throw KriptoHatasi("Kullanıcı adı veya şifre hatalı", e)
        }
        if (FmKripto.suresiDoldu(kayit.gecici, kayit.sonGecerlilik, simdi)) {
            throw KriptoHatasi("Geçici şifrenin süresi doldu, yöneticinize şifre sıfırlatın.", tur = KriptoHataTuru.SURESI_DOLDU)
        }
        val kp = FmKripto.b64Coz(a.kp)
        val erisim = erisimCoz(kayit, kp) ?: throw KriptoHatasi("Erişim bilgisi çözülemedi", tur = KriptoHataTuru.ERISIM)
        return CalisanCozumu(kayit, FmKripto.kullaniciAdiNormal(a.kullanici), kp, erisim)
    }

    // ------------------------------------------------------------------ kişisel dosya zarfı (§12.4)

    private fun dosyaAad(yol: String) = "fm-kisisel|$yol".toByteArray(StandardCharsets.UTF_8)

    /** Düz metin 2048'in katına boşlukla tamamlanır (dosya boyu kayıt sayısını ele vermesin). */
    fun zarfla(kp: ByteArray, yol: String, duz: String): String {
        val bayt = duz.toByteArray(StandardCharsets.UTF_8).size
        val (iv, ct) = FmKripto.sifrele(kp, duz + " ".repeat((DOLGU - bayt % DOLGU) % DOLGU), dosyaAad(yol))
        return json.encodeToString(Zarf.serializer(), Zarf(iv = iv, ct = ct)) + "\n"
    }

    /** Anahtar, yol veya içerik uyuşmazsa null. */
    fun zarfAc(kp: ByteArray, yol: String, zarf: String): String? = try {
        val z = json.decodeFromString(Zarf.serializer(), zarf)
        metin(kp, z.iv, z.ct, dosyaAad(yol))
    } catch (e: Exception) {
        null
    }
}
