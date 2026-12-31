package tr.fmmesai.app.veri

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.KisiselErisim

/** Ortak JSON ayarı: bilinmeyen alanlar yok sayılır, varsayılanlar yazılır. */
val fmJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
    isLenient = true
}

/** TASARIM §4 — kayitlar/YYYY-MM/<kullanici>.json içindeki tek kayıt. */
@Serializable
data class Kayit(
    val id: String,
    val yerleske: String,
    val sicil: String,
    val ad: String,
    val tarih: String,
    val baslangic: String,
    val bitis: String,
    @SerialName("ertesi_gun") val ertesiGun: Boolean,
    @SerialName("sure_dk") val sureDk: Int,
    @SerialName("telafi_turu") val telafiTuru: String,
    val aciklama: String,
    val giren: String,
    @SerialName("giren_ad") val girenAd: String,
    @SerialName("giris_zamani") val girisZamani: String,
    @SerialName("guncelleme_zamani") val guncellemeZamani: String,
    val guncelleyen: String,
    val silindi: Boolean = false,
)

@Serializable
data class Personel(
    val sicil: String,
    val ad: String,
    val yerleske: String,
    val aktif: Boolean = true,
)

@Serializable
data class PersonelDosyasi(
    val guncelleme: String? = null,
    val personel: List<Personel> = emptyList(),
)

@Serializable
data class TelafiTurleri(
    val sik: List<String> = emptyList(),
    val tum: List<String> = emptyList(),
) {
    /** Sık kullanılanlar üstte, kalanlar listedeki (alfabetik) sırayla. */
    fun siraliListe(): List<String> = (sik + tum.filterNot { it in sik }).distinct()
}

/** Cihazda Android Keystore ile şifreli saklanan oturum. */
@Serializable
data class Oturum(
    val kullanici: String,
    val ad: String,
    val rol: String,
    val k: String,
    val token: String,
    val veriRepo: String,
    val h: String,
    /** v2: fm-ayar deposu (v1 oturumlarında yok → "<GH_SAHIP>/fm-ayar"). */
    val ayarRepo: String? = null,
    /** v3: meta'da yöneticinin atadığı yerleşke (yoksa personel.json'dan hesaplanır, TASARIM §9.2). */
    val metaYerleske: String? = null,
    /** Kişisel depo erişimi (TASARIM §12.2); kurulmamışsa null. calisan'da tek erişim budur (k, token, veriRepo boştur). */
    val kisisel: KisiselErisim? = null,
    /** Yalnız calisan: kişisel anahtar (Base64) ve klasör kimliği. */
    val kp: String? = null,
    val pid: String? = null,
) {
    val yonetici: Boolean get() = rol == "yonetici"
    val calisan: Boolean get() = rol == HesapKripto.ROL
}

/** Çevrimdışı kuyruk öğesi. islem: ekle | guncelle | sil; yapan: işlemi yapan kullanıcı. */
@Serializable
data class KuyrukOgesi(
    val islem: String,
    val kayit: Kayit,
    val yapan: String,
)

@Serializable
data class KuyrukDosyasi(val ogeler: List<KuyrukOgesi> = emptyList())

/** Aylık rapor: personel bazında özet. */
data class PersonelOzeti(
    val sicil: String,
    val ad: String,
    val yerleske: String,
    val toplamDk: Int,
    val adet: Int,
    val kayitlar: List<Kayit>,
)
