package tr.fmmesai.app.veri

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.KullaniciKaydi
import tr.fmmesai.app.kripto.KullaniciMeta
import java.time.OffsetDateTime

/**
 * fm-ayar ve sürüm kuralları (TASARIM §3, §5). Android'e bağımlı değildir; JVM birim testiyle sınanır.
 */
object AyarKurallari {

    // ------------------------------------------------------------------ kullanicilar.json birleştirme

    private fun h(e: JsonElement): String? = ((e as? JsonObject)?.get("h") as? JsonPrimitive)?.contentOrNull

    /** Kaydı JSON nesnesine çevirir; v1 kayıtta olmayan meta alanları null olarak yazılmaz. */
    fun kayitNesnesi(k: KullaniciKaydi): JsonObject {
        val o = FmKripto.yazJson.encodeToJsonElement(KullaniciKaydi.serializer(), k).jsonObject
        return JsonObject(o.filter { (ad, deger) -> !(deger is JsonNull && ad != "son_gecerlilik") })
    }

    /**
     * kullanicilar.json içinde yalnızca `h` kaydını değiştirir (TASARIM §3.5: başkasının kaydına dokunulmaz).
     * yeni = null → kayıt silinir. Diğer kayıtlar ve bilinmeyen alanlar korunur; dizi h'ye göre sıralanır, surum = 2.
     */
    fun kullaniciDegistir(mevcutJson: String?, hash: String, yeni: KullaniciKaydi?): String {
        val kok: JsonObject = mevcutJson?.takeIf { it.isNotBlank() }?.let {
            try {
                fmJson.parseToJsonElement(it) as? JsonObject
            } catch (e: Exception) {
                null
            }
        } ?: JsonObject(emptyMap())
        val dizi = (kok["kullanicilar"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        val sira = dizi.indexOfFirst { h(it).equals(hash, ignoreCase = true) }
        if (yeni == null) {
            if (sira >= 0) dizi.removeAt(sira)
        } else {
            val nesne = kayitNesnesi(yeni)
            if (sira >= 0) {
                val eski = dizi[sira] as JsonObject
                // Bilinmeyen eski alanlar korunur; yeni değerler üstüne yazılır; yenide kaldırılan meta alanları gider.
                val birlesik = LinkedHashMap<String, JsonElement>(eski)
                birlesik.putAll(nesne)
                dizi[sira] = JsonObject(birlesik)
            } else {
                dizi.add(nesne)
            }
        }
        val sirali = dizi.sortedBy { h(it) ?: "" }
        val yeniKok = LinkedHashMap<String, JsonElement>()
        yeniKok["surum"] = JsonPrimitive(2)
        kok.forEach { (ad, deger) -> if (ad != "surum" && ad != "kullanicilar") yeniKok[ad] = deger }
        yeniKok["kullanicilar"] = JsonArray(sirali)
        return fmJson.encodeToString(JsonObject.serializer(), JsonObject(yeniKok)) + "\n"
    }

    // ------------------------------------------------------------------ şifre kuralı (§3.2)

    /** Yeni şifre kuralı: en az 8 karakter, en az bir harf ve bir rakam, sicil (kullanıcı adı) içeremez. */
    fun sifreKuraliHatasi(sifre: String, kullanici: String): String? {
        if (sifre.length < 8) return "Şifre en az 8 karakter olmalı."
        if (sifre.none { it.isLetter() }) return "Şifrede en az bir harf olmalı."
        if (sifre.none { it.isDigit() }) return "Şifrede en az bir rakam olmalı."
        val ad = FmKripto.kullaniciAdiNormal(kullanici)
        if (ad.isNotEmpty() && sifre.lowercase().contains(ad)) return "Şifre sicil numaranızı (kullanıcı adınızı) içeremez."
        val sicil = FmKurallari.sicilNormal(ad)
        if (sicil.length >= 3 && sifre.contains(sicil)) return "Şifre sicil numaranızı içeremez."
        return null
    }

    // ------------------------------------------------------------------ kullanıcı listesi (yönetici ekranı)

    enum class KullaniciDurumu {
        AKTIF, ILK_GIRIS_BEKLENIYOR, SURESI_DOLDU,

        /** Yalnız personel (§12.3, §12.8): davet dosyası yazılamamış / kapatma yarıda kalmış / kişisel depo okunamadı. */
        DAVET_GEREKLI, KAPATILIYOR, BILINMIYOR,
    }

    data class KullaniciSatiri(
        val kayit: KullaniciKaydi,
        /** null: meta yok (v1 kaydı) veya K ile çözülemedi. */
        val meta: KullaniciMeta?,
        val durum: KullaniciDurumu,
        /** Yalnız kendini gören personel (TASARIM §12); kayit.h = pid. */
        val calisan: Boolean = false,
    ) {
        val yonetici: Boolean get() = !calisan && meta?.rol == "yonetici"
    }

    /** d = null: kişisel depo okunamadı. */
    fun calisanSatirlari(metalar: List<HesapMeta>, d: KisiselDepo.DavetDurumlari?, simdi: OffsetDateTime): List<KullaniciSatiri> = metalar.map { m ->
        val davet = d?.durumlar?.get(m.pid)
        val durum = when {
            d == null -> KullaniciDurumu.BILINMIYOR
            m.pid in d.iptal -> KullaniciDurumu.KAPATILIYOR
            davet == null -> KullaniciDurumu.DAVET_GEREKLI
            davet.durum == DavetDurumu.KULLANILDI -> KullaniciDurumu.AKTIF
            FmKripto.suresiDoldu(true, davet.sonGecerlilik, simdi) -> KullaniciDurumu.SURESI_DOLDU
            else -> KullaniciDurumu.ILK_GIRIS_BEKLENIYOR
        }
        KullaniciSatiri(
            KullaniciKaydi(h = m.pid, salt = "", iter = 0, iv = "", ct = "", gecici = durum != KullaniciDurumu.AKTIF, sonGecerlilik = m.davetSon),
            KullaniciMeta(m.kullanici, m.ad, HesapKripto.ROL, m.yerleske), durum, calisan = true,
        )
    }

    fun satirSirasi(satirlar: List<KullaniciSatiri>): List<KullaniciSatiri> =
        satirlar.sortedWith(compareBy<KullaniciSatiri>({ it.meta == null }, { FmKurallari.aramaNormal(it.meta?.ad ?: "") }))

    fun kullaniciDurumu(k: KullaniciKaydi, simdi: OffsetDateTime): KullaniciDurumu = when {
        !k.gecici -> KullaniciDurumu.AKTIF
        FmKripto.suresiDoldu(k, simdi) -> KullaniciDurumu.SURESI_DOLDU
        else -> KullaniciDurumu.ILK_GIRIS_BEKLENIYOR
    }

    fun kullaniciSatirlari(kayitlar: List<KullaniciKaydi>, k: ByteArray, simdi: OffsetDateTime): List<KullaniciSatiri> =
        satirSirasi(kayitlar.map { kayit ->
            val meta = try {
                FmKripto.metaCoz(kayit, k)
            } catch (e: Exception) {
                null
            }
            KullaniciSatiri(kayit, meta, kullaniciDurumu(kayit, simdi))
        })

    /**
     * Silme / rol düşürme korumaları (§3.4). Hata metni ya da null.
     * yeniRol = null → silme.
     */
    fun yetkiKorumasi(satirlar: List<KullaniciSatiri>, hedefHash: String, benimHash: String, yeniRol: String?): String? {
        val hedef = satirlar.firstOrNull { it.kayit.h.equals(hedefHash, ignoreCase = true) } ?: return "Kullanıcı bulunamadı."
        val kendisi = hedefHash.equals(benimHash, ignoreCase = true)
        if (yeniRol == null && kendisi) return "Kendinizi silemezsiniz."
        if (yeniRol != null && yeniRol != "yonetici" && kendisi) return "Kendi rolünüzü düşüremezsiniz."
        val dusuyor = hedef.yonetici && (yeniRol == null || yeniRol != "yonetici")
        if (dusuyor && satirlar.count { it.yonetici } <= 1) return "Son yönetici silinemez veya rolü düşürülemez."
        return null
    }

    // ------------------------------------------------------------------ sürüm (§5)

    /** tag_name "v1.0.<n>" → n. */
    fun etiketNumarasi(etiket: String): Int? = Regex("(\\d+)\\s*$").find(etiket)?.groupValues?.get(1)?.toIntOrNull()

    data class GuncellemeKarari(
        /** versionCode < en_az_versionCode: kapatılamayan pencere, FM girişi engelli. */
        val zorunlu: Boolean,
        /** Daha yeni yayın numarası (yoksa null). */
        val yeniSurum: Int?,
    )

    fun guncellemeKarari(surumKodu: Int, enSon: Int?, enAz: Int): GuncellemeKarari {
        val yeni = enSon?.takeIf { it > surumKodu }
        return GuncellemeKarari(zorunlu = surumKodu < enAz, yeniSurum = yeni)
    }

    /** "Sonra" denmiş sürüm 24 saat tekrar sorulmaz. */
    fun ertelemeGecerli(ertelenenSurum: Int, ertelemeZamaniMs: Long, yeniSurum: Int, simdiMs: Long): Boolean =
        ertelenenSurum == yeniSurum && simdiMs - ertelemeZamaniMs in 0 until 24L * 60 * 60 * 1000
}
