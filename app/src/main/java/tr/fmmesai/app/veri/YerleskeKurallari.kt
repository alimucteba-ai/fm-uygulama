package tr.fmmesai.app.veri

/**
 * Yerleşke yetkisi (TASARIM §9.2). Android'e bağımlı değildir; JVM birim testiyle sınanır.
 * - Kullanıcının yerleşkesi: meta'daki atanmış "yerleske" (M2/M7), yoksa personel.json'da sicil == kullanıcı adı
 *   kaydının yerleşkesi (aktif/pasif fark etmez), yoksa tanımsız.
 * - Yönetici: M2 ve M7 serbest. Personel: yalnız kendi yerleşkesi; tanımsızsa FM girişi kapalı.
 */
object YerleskeKurallari {

    val YERLESKELER = listOf("M2", "M7")

    enum class Kaynak { ATANMIS, LISTEDEN, TANIMSIZ }

    data class Bilgi(val yerleske: String?, val kaynak: Kaynak)

    /** "m2 " → "M2"; boşsa null. */
    fun normal(y: String?): String? = y?.trim()?.uppercase(java.util.Locale.ROOT)?.takeIf { it.isNotEmpty() }

    fun kullaniciYerleskesi(metaYerleske: String?, kullanici: String, personel: List<Personel>): Bilgi {
        normal(metaYerleske)?.let { return Bilgi(it, Kaynak.ATANMIS) }
        val sicil = FmKurallari.sicilNormal(kullanici)
        val adaylar = personel.filter { FmKurallari.sicilNormal(it.sicil) == sicil && normal(it.yerleske) != null }
        // Aynı sicil birden çok kez varsa aktif kayıt öncelikli.
        val kayit = adaylar.firstOrNull { it.aktif } ?: adaylar.firstOrNull()
        return kayit?.let { Bilgi(normal(it.yerleske), Kaynak.LISTEDEN) } ?: Bilgi(null, Kaynak.TANIMSIZ)
    }

    /** Kullanıcının FM girebileceği yerleşkeler. */
    fun izinliYerleskeler(rol: String, kullaniciYerleskesi: String?): List<String> = when {
        rol == "yonetici" -> YERLESKELER
        normal(kullaniciYerleskesi) != null -> listOf(normal(kullaniciYerleskesi)!!)
        else -> emptyList()
    }

    /** Kaydetme / düzenleme / kuyruk gönderimi anındaki kontrol. */
    fun yerleskeYetkiliMi(rol: String, kullaniciYerleskesi: String?, kayitYerleskesi: String): Boolean {
        if (rol == "yonetici") return true
        val k = normal(kullaniciYerleskesi) ?: return false
        return k == normal(kayitYerleskesi)
    }

    /**
     * Kaydı ekleme / düzenleme / silme engeli varsa iletisi, yoksa null (TASARIM §9.2, §11.1).
     * Yönetici serbesttir. Personel (vardiya amiri) yalnız kendi hattında ve yalnız kendi girdiği kayıtta işlem yapar.
     */
    fun kayitYetkiHatasi(rol: String, kullaniciYerleskesi: String?, kullanici: String, kayit: Kayit): String? = when {
        rol == "yonetici" -> null
        !yerleskeYetkiliMi(rol, kullaniciYerleskesi, kayit.yerleske) -> YETKI_YOK
        kayit.giren != kullanici -> BASKASININ_KAYDI
        else -> null
    }

    /** Kuyruğu gönderilebilir ve yetkisiz olarak ayırır (yetkisizler kuyrukta kalır, silinmez). */
    fun kuyrukAyir(ogeler: List<KuyrukOgesi>, yetkili: (KuyrukOgesi) -> Boolean): Pair<List<KuyrukOgesi>, List<KuyrukOgesi>> =
        ogeler.partition(yetkili)

    const val YETKI_YOK = "Bu yerleşkeye FM girme yetkiniz yok"
    const val BASKASININ_KAYDI = "Başka bir kullanıcının girdiği kaydı değiştiremezsiniz"
    const val TANIMSIZ_MESAJ = "Yerleşkeniz tanımlı değil. FM girmek için yöneticinize başvurun."
}
