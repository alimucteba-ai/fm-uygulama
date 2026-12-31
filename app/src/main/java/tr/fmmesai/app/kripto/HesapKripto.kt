package tr.fmmesai.app.kripto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/*
 * TASARIM §12 — yalnız kendini gören personel (`calisan`): hesap listesi, davet, telefondaki hesap ve kişisel dosya zarfı.
 * Bu kişilerin cihazına K inmez; her şey kişiye özel Kp ile açılır. PC karşılığı: scriptler/fm-app/fm_hesap.py.
 */

@Serializable
data class SifreliAlan(val iv: String, val ct: String)

/** fm-veri/personel-hesaplari.json içindeki tek kayıt; ct K ile şifreli HesapMeta. */
@Serializable
data class HesapKaydi(val pid: String, val iv: String, val ct: String)

@Serializable
data class HesaplarDosyasi(
    val surum: Int = 1,
    val erisim: SifreliAlan,
    val hesaplar: List<HesapKaydi> = emptyList(),
    /** Çözülemeyen kayıtlar: atlanır, yazarken olduğu gibi korunur. */
    @Transient val okunamayan: List<JsonElement> = emptyList(),
)

/** Kişisel depoya (fm-kisisel) erişim. */
@Serializable
data class KisiselErisim(val token: String, @SerialName("kisisel_repo") val kisiselRepo: String)

/** Önceki davetin anahtarı: taşıma yarıda kaldıysa sonraki davette tamamlanır. */
@Serializable
data class EskiAnahtar(val pid: String, @SerialName("Kp") val kp: String)

/** K ile şifreli; yalnız amir/yönetici açar. */
@Serializable
data class HesapMeta(
    val kullanici: String,
    val ad: String,
    val rol: String = HesapKripto.ROL,
    @SerialName("Kp") val kp: String,
    val pid: String,
    val yerleske: String? = null,
    @SerialName("davet_son") val davetSon: String? = null,
    val eski: List<EskiAnahtar> = emptyList(),
)

/** Kişisel dosya zarfı (§12.4). */
@Serializable
data class Zarf(val surum: Int = 1, val iv: String, val ct: String)

/** Davetin şifreli içeriği (§12.3). Ad ve sicil bilerek yoktur. */
@Serializable
data class DavetIcerigi(
    @SerialName("p") val pid: String,
    @SerialName("x") val kp: String,
    @SerialName("t") val token: String,
    @SerialName("r") val kisiselRepo: String,
    /** Son geçerlilik (epoch sn). */
    @SerialName("s") val son: Long,
)

/** Açılmış davet; kişi kendi şifresini belirleyince hesap telefona yazılır. cihaz: bu denemenin rastgele kimliği. */
class DavetCozumu(override val kullanici: String, override val ad: String, val icerik: DavetIcerigi, val cihaz: String) : IlkGiris

/** Personelin yalnız kendi telefonunda duran hesabı (kasa içinde). Kp ayrıca kişinin şifresiyle kilitlidir. */
@Serializable
data class YerelHesap(
    val kullanici: String,
    val ad: String,
    val pid: String,
    val erisim: KisiselErisim,
    val salt: String,
    val iter: Int,
    val iv: String,
    val ct: String,
)

object HesapKripto {
    const val ROL = "calisan"
    private const val DOLGU = 2048
    private const val DAVET_ONEK = "FMDAVET1."
    private const val SALT = 16
    private const val IV = 12

    /** null alanlar yazılmaz. */
    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun sorumluKimligi(k: ByteArray, kullanici: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(k, "HmacSHA256"))
        return FmKripto.hex(mac.doFinal(("fm-sorumlu:" + FmKripto.kullaniciAdiNormal(kullanici)).toByteArray(StandardCharsets.UTF_8))).take(32)
    }

    fun yeniKp(): ByteArray = FmKripto.rastgeleBayt(32)

    fun yeniPid(): String = FmKripto.hex(FmKripto.rastgeleBayt(16))

    private fun aad(metin: String) = metin.toByteArray(StandardCharsets.UTF_8)

    private fun metin(anahtar: ByteArray, iv: String, ct: String, aad: ByteArray): String =
        String(FmKripto.aesGcmCoz(anahtar, FmKripto.b64Coz(iv), FmKripto.b64Coz(ct), aad), StandardCharsets.UTF_8)

    // ------------------------------------------------------------------ hesap listesi (§12.2)

    /** Tek bozuk kayıt diğerlerini okunamaz yapmaz. Dosyanın kendisi bozuksa istisna. */
    fun oku(metin: String): HesaplarDosyasi {
        val kok = json.parseToJsonElement(metin) as? JsonObject ?: throw IllegalArgumentException("hesap listesi biçimi geçersiz")
        val erisim = json.decodeFromJsonElement(SifreliAlan.serializer(), kok["erisim"] ?: throw IllegalArgumentException("erisim yok"))
        val dizi = kok["hesaplar"] as? JsonArray ?: throw IllegalArgumentException("hesaplar yok")
        val iyi = mutableListOf<HesapKaydi>()
        val bozuk = mutableListOf<JsonElement>()
        for (e in dizi) {
            try {
                iyi += json.decodeFromJsonElement(HesapKaydi.serializer(), e)
            } catch (ex: Exception) {
                bozuk += e
            }
        }
        return HesaplarDosyasi(erisim = erisim, hesaplar = iyi, okunamayan = bozuk)
    }

    fun yaz(d: HesaplarDosyasi): String {
        val kok = FmKripto.yazJson.encodeToJsonElement(HesaplarDosyasi.serializer(), d.copy(hesaplar = d.hesaplar.sortedBy { it.pid })) as JsonObject
        val hepsi = JsonArray((kok["hesaplar"] as? JsonArray).orEmpty() + d.okunamayan)
        return FmKripto.yazJson.encodeToString(JsonElement.serializer(), JsonObject(kok + ("hesaplar" to hepsi))) + "\n"
    }

    fun metaSifrele(k: ByteArray, m: HesapMeta): HesapKaydi {
        val (iv, ct) = FmKripto.sifrele(k, json.encodeToString(HesapMeta.serializer(), m), aad("fm-hesap|meta|${m.pid}"))
        return HesapKaydi(m.pid, iv, ct)
    }

    /** K uyuşmazsa veya kayıt bozuksa null. */
    fun metaCoz(kayit: HesapKaydi, k: ByteArray): HesapMeta? = try {
        json.decodeFromString(HesapMeta.serializer(), metin(k, kayit.iv, kayit.ct, aad("fm-hesap|meta|${kayit.pid}")))
            .takeIf { it.pid == kayit.pid && FmKripto.b64Coz(it.kp).size == 32 }
    } catch (e: Exception) {
        null
    }

    fun erisimSifrele(k: ByteArray, e: KisiselErisim): SifreliAlan =
        FmKripto.sifrele(k, json.encodeToString(KisiselErisim.serializer(), e), aad("fm-hesap|erisim")).let { SifreliAlan(it.first, it.second) }

    /** K uyuşmazsa (anahtar yenilenmiş) null. */
    fun erisimCoz(e: SifreliAlan, k: ByteArray): KisiselErisim? = try {
        json.decodeFromString(KisiselErisim.serializer(), metin(k, e.iv, e.ct, aad("fm-hesap|erisim")))
    } catch (ex: Exception) {
        null
    }

    // ------------------------------------------------------------------ davet (§12.3)

    private fun davetAad(kullanici: String) = aad("fm-davet|1|" + FmKripto.kullaniciAdiNormal(kullanici))

    fun davetOlustur(kullanici: String, ilkSifre: String, icerik: DavetIcerigi, biber: String): String {
        val salt = FmKripto.rastgeleBayt(SALT)
        val iv = FmKripto.rastgeleBayt(IV)
        val anahtar = FmKripto.geciciAnahtar(biber, ilkSifre, salt, FmKripto.ITERASYON)
        val duz = json.encodeToString(DavetIcerigi.serializer(), icerik).toByteArray(StandardCharsets.UTF_8)
        val ct = FmKripto.aesGcmSifrele(anahtar, iv, duz, davetAad(kullanici))
        return DAVET_ONEK + Base64.getUrlEncoder().withoutPadding().encodeToString(salt + iv + ct) + "."
    }

    private val davetDeseni = Regex("FMDAVET1\\.([A-Za-z0-9_\\-\\s]+)\\.")

    /** Mesajın içindeki davet (satır bölünmeleri atılır); yoksa veya eksikse null. */
    fun davetBul(mesaj: String): String? = davetDeseni.find(mesaj)?.let { m ->
        DAVET_ONEK + m.groupValues[1].filterNot { it.isWhitespace() } + "."
    }

    /** Yanlış sicil, yanlış ilk şifre, başkasının daveti veya bozuk metin: hepsi HATALI_SIFRE. Süre burada denetlenmez. */
    fun davetCoz(davet: String, kullanici: String, ilkSifre: String, biber: String): DavetIcerigi = try {
        val bayt = Base64.getUrlDecoder().decode(davet.removePrefix(DAVET_ONEK).removeSuffix("."))
        val anahtar = FmKripto.geciciAnahtar(biber, ilkSifre, bayt.copyOfRange(0, SALT), FmKripto.ITERASYON)
        val duz = FmKripto.aesGcmCoz(anahtar, bayt.copyOfRange(SALT, SALT + IV), bayt.copyOfRange(SALT + IV, bayt.size), davetAad(kullanici))
        json.decodeFromString(DavetIcerigi.serializer(), String(duz, StandardCharsets.UTF_8))
    } catch (e: KriptoHatasi) {
        throw e
    } catch (e: Exception) {
        throw KriptoHatasi("Davet açılamadı", e)
    }

    fun davetSuresiDoldu(i: DavetIcerigi, simdi: OffsetDateTime): Boolean = simdi.toEpochSecond() > i.son

    // ------------------------------------------------------------------ telefondaki hesap (§12.3)

    private fun yerelAad(kullanici: String) = aad("fm-yerel|$kullanici")

    fun yerelHesap(kullanici: String, ad: String, pid: String, erisim: KisiselErisim, kp: ByteArray, sifre: String, iterasyon: Int = FmKripto.ITERASYON): YerelHesap {
        val salt = FmKripto.rastgeleBayt(SALT)
        val (iv, ct) = FmKripto.sifrele(FmKripto.sifredenAnahtar(sifre, salt, iterasyon), FmKripto.b64(kp), yerelAad(kullanici))
        return YerelHesap(kullanici, ad, pid, erisim, FmKripto.b64(salt), iterasyon, iv, ct)
    }

    /** Şifre yanlışsa null. */
    fun yerelAc(h: YerelHesap, sifre: String): ByteArray? = try {
        FmKripto.b64Coz(metin(FmKripto.sifredenAnahtar(sifre, FmKripto.b64Coz(h.salt), h.iter), h.iv, h.ct, yerelAad(h.kullanici)))
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------------ kişisel dosya zarfı (§12.4)

    private fun dosyaAad(yol: String) = aad("fm-kisisel|$yol")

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
