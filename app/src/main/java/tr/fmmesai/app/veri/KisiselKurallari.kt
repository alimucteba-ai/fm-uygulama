package tr.fmmesai.app.veri

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.KullaniciMeta
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Kişinin kendi FM kaydı (TASARIM §12.4): yalnız adı dışında kimlik bilgisi taşımayan alanlar. */
@Serializable
data class KisiselKayit(
    val id: String,
    val yerleske: String,
    val tarih: String,
    val baslangic: String,
    val bitis: String,
    @SerialName("ertesi_gun") val ertesiGun: Boolean,
    @SerialName("sure_dk") val sureDk: Int,
    @SerialName("telafi_turu") val telafiTuru: String,
    val aciklama: String,
    @SerialName("giren_ad") val girenAd: String,
)

@Serializable
data class YilDosyasi(
    val surum: Int = 1,
    val yil: Int,
    val guncelleme: String = "",
    val kayitlar: List<KisiselKayit> = emptyList(),
)

/** Hatırlatma gönderilebilecek kişi; id sicil içermez. */
@Serializable
data class Sorumlu(val id: String, val ad: String, val rol: String)

@Serializable
data class ProfilDosyasi(
    val surum: Int = 1,
    val sicil: String,
    val ad: String,
    val yerleske: String? = null,
    val guncelleme: String = "",
    val sorumlular: List<Sorumlu> = emptyList(),
)

@Serializable
data class Talep(
    val id: String,
    val tur: String,
    val durum: String = TalepKurallari.ACIK,
    @SerialName("kayit_id") val kayitId: String? = null,
    val tarih: String,
    val baslangic: String,
    val bitis: String,
    @SerialName("eski_baslangic") val eskiBaslangic: String? = null,
    @SerialName("eski_bitis") val eskiBitis: String? = null,
    val aciklama: String,
    @SerialName("sorumlu_id") val sorumluId: String? = null,
    @SerialName("sorumlu_ad") val sorumluAd: String? = null,
    val olusturma: String,
    @SerialName("karar_zamani") val kararZamani: String? = null,
    @SerialName("karar_veren") val kararVeren: String? = null,
    val gerekce: String? = null,
) {
    val acik: Boolean get() = durum == TalepKurallari.ACIK
    val duzeltme: Boolean get() = tur == TalepKurallari.DUZELTME
}

@Serializable
data class TalepDosyasi(val surum: Int = 1, val talepler: List<Talep> = emptyList())

/** d/<pid>.json: davetin durumu (§12.3). token: kişisel PAT yenilenince PC'nin yazdığı yeni token. */
@Serializable
data class DavetDurumu(
    val surum: Int = 1,
    val ad: String,
    val durum: String = BEKLIYOR,
    @SerialName("son_gecerlilik") val sonGecerlilik: String,
    val cihaz: String? = null,
    val zaman: String? = null,
    val token: String? = null,
) {
    companion object {
        const val BEKLIYOR = "bekliyor"
        const val KULLANILDI = "kullanildi"
    }
}

/** Kişisel dosyaların içeriği ve yolları (TASARIM §12.4–12.5). Android'e bağımlı değildir. */
object KisiselKurallari {

    fun klasor(pid: String) = "k/$pid/"
    fun talepKlasoru(pid: String) = "t/$pid/"

    /** İptal işareti: kalıcıdır; kişinin telefonu bunu görünce kapanır (§12.3, §12.8). */
    fun iptalIsareti(pid: String) = "s/$pid"
    fun davetYolu(pid: String) = "d/$pid.json"

    fun kisininDosyasiMi(yol: String, pid: String) =
        yol.startsWith(klasor(pid)) || yol.startsWith(talepKlasoru(pid)) || yol == davetYolu(pid)

    /** İptal edilmiş kişilerin kalan dosyaları. İşaretsiz klasöre dokunulmaz (hesap listesi bozulmuş olabilir). */
    fun temizlenecekler(yollar: Collection<String>): List<String> {
        val iptal = yollar.filter { it.startsWith("s/") }.map { it.removePrefix("s/") }.toSet()
        return yollar.filter { y -> y.split('/').let { it.size >= 2 && it[0] in setOf("k", "t", "d") && it[1].removeSuffix(".json") in iptal } }
    }

    fun davetOku(kp: ByteArray, yol: String, zarf: String): DavetDurumu? =
        ac(kp, yol, zarf) { HesapKripto.json.decodeFromString(DavetDurumu.serializer(), it) }

    fun davetZarfla(kp: ByteArray, yol: String, d: DavetDurumu): String =
        HesapKripto.zarfla(kp, yol, HesapKripto.json.encodeToString(DavetDurumu.serializer(), d))

    fun profilYolu(pid: String) = "k/$pid/profil.json"
    fun yilYolu(pid: String, yil: Int) = "k/$pid/$yil.json"

    internal fun zaman(s: String): Long = try {
        OffsetDateTime.parse(s).toEpochSecond()
    } catch (e: Exception) {
        Long.MIN_VALUE
    }

    /** Aynı id birden çok dosyadaysa en son güncellenen geçerlidir. */
    fun tekille(kayitlar: List<Kayit>): List<Kayit> =
        kayitlar.groupBy { it.id }.values.map { l -> l.maxBy { zaman(it.guncellemeZamani) } }

    fun yilDosyasi(sicil: String, yil: Int, kayitlar: List<Kayit>, simdi: String): YilDosyasi {
        val s = FmKurallari.sicilNormal(sicil)
        return YilDosyasi(
            yil = yil,
            guncelleme = simdi,
            kayitlar = tekille(kayitlar)
                .filter { !it.silindi && FmKurallari.sicilNormal(it.sicil) == s && it.tarih.startsWith("$yil-") }
                .sortedWith(compareBy({ it.tarih }, { it.baslangic }, { it.id }))
                .map {
                    KisiselKayit(
                        it.id, it.yerleske, it.tarih, it.baslangic, it.bitis, it.ertesiGun, it.sureDk,
                        it.telafiTuru, it.aciklama, it.girenAd,
                    )
                },
        )
    }

    /** girebilenler: ilk girişini yapmış amir ve yöneticiler. Yalnız kişinin hattına FM girebilenler listelenir. */
    fun profil(
        meta: HesapMeta,
        girebilenler: List<KullaniciMeta>,
        personel: List<Personel>,
        k: ByteArray,
        simdi: String,
    ): ProfilDosyasi {
        val hat = YerleskeKurallari.kullaniciYerleskesi(meta.yerleske, meta.kullanici, personel).yerleske
        return ProfilDosyasi(
            sicil = meta.kullanici,
            ad = meta.ad,
            yerleske = hat,
            guncelleme = simdi,
            sorumlular = girebilenler
                .filter { g ->
                    g.rol == "yonetici" || hat != null && YerleskeKurallari.yerleskeYetkiliMi(
                        g.rol, YerleskeKurallari.kullaniciYerleskesi(g.yerleske, g.kullanici, personel).yerleske, hat,
                    )
                }
                .map { Sorumlu(HesapKripto.sorumluKimligi(k, it.kullanici), it.ad, it.rol) }
                .sortedWith(compareBy({ it.rol == "yonetici" }, { FmKurallari.aramaNormal(it.ad) }, { it.id })),
        )
    }

    /**
     * Yazılması gereken dosyalar: yol → şifreli zarf. mevcut(yol) depodaki zarftır (yoksa null).
     * `guncelleme` dışında aynı olan yazılmaz; açılamayan (bozulmuş) yeniden yazılır.
     */
    fun farklar(kp: ByteArray, profil: ProfilDosyasi, pid: String, yillar: List<YilDosyasi>, mevcut: (String) -> String?): Map<String, String> {
        val sonuc = LinkedHashMap<String, String>()
        val py = profilYolu(pid)
        val eskiProfil = mevcut(py)?.let { profilOku(kp, py, it) }
        if (eskiProfil?.copy(guncelleme = "") != profil.copy(guncelleme = "")) {
            sonuc[py] = HesapKripto.zarfla(kp, py, HesapKripto.json.encodeToString(ProfilDosyasi.serializer(), profil))
        }
        for (y in yillar) {
            val yol = yilYolu(pid, y.yil)
            val eski = mevcut(yol)?.let { yilOku(kp, yol, it) }
            if (eski?.copy(guncelleme = "") != y.copy(guncelleme = "")) {
                sonuc[yol] = HesapKripto.zarfla(kp, yol, HesapKripto.json.encodeToString(YilDosyasi.serializer(), y))
            }
        }
        return sonuc
    }

    private fun <T> ac(kp: ByteArray, yol: String, zarf: String, coz: (String) -> T): T? = try {
        HesapKripto.zarfAc(kp, yol, zarf)?.let(coz)
    } catch (e: Exception) {
        null
    }

    fun profilOku(kp: ByteArray, yol: String, zarf: String): ProfilDosyasi? =
        ac(kp, yol, zarf) { HesapKripto.json.decodeFromString(ProfilDosyasi.serializer(), it) }

    fun yilOku(kp: ByteArray, yol: String, zarf: String): YilDosyasi? =
        ac(kp, yol, zarf) { HesapKripto.json.decodeFromString(YilDosyasi.serializer(), it) }

    fun talepOku(kp: ByteArray, yol: String, zarf: String): TalepDosyasi? =
        ac(kp, yol, zarf) { HesapKripto.json.decodeFromString(TalepDosyasi.serializer(), it) }
            ?.let { d -> d.copy(talepler = d.talepler.filter { TalepKurallari.gecerli(it, yol) }.distinctBy { it.olusturma }) }

    fun talepZarfla(kp: ByteArray, yol: String, d: TalepDosyasi): String =
        HesapKripto.zarfla(kp, yol, HesapKripto.json.encodeToString(TalepDosyasi.serializer(), d))

    /** Yıllık görünüm: ay başına (adet, dakika), Oca…Ara. */
    fun aylikDagilim(kayitlar: List<KisiselKayit>): List<Pair<Int, Int>> = (1..12).map { ay ->
        val l = kayitlar.filter { it.tarih.substring(5, 7).toIntOrNull() == ay }
        l.size to l.sumOf { it.sureDk }
    }
}

/** Talep kuralları (TASARIM §12.6). */
object TalepKurallari {
    const val DUZELTME = "duzeltme"
    const val HATIRLATMA = "hatirlatma"
    const val ACIK = "acik"
    const val GERI = "geri"
    const val KABUL = "kabul"
    const val RET = "ret"

    val ISTANBUL: ZoneId = ZoneId.of("Europe/Istanbul")

    fun bugun(): LocalDate = LocalDate.now(ISTANBUL)

    /** Tarih, FM'nin başladığı gündür. Uygunsa null. */
    fun ayHatasi(tarih: String, bugun: LocalDate): String? {
        val t = try {
            LocalDate.parse(tarih)
        } catch (e: Exception) {
            return "Tarih geçersiz."
        }
        return when {
            YearMonth.from(t) != YearMonth.from(bugun) -> "Yalnız içinde bulunulan aydaki mesailer için talep gönderilebilir."
            t.isAfter(bugun) -> "İleri tarihli mesai için talep gönderilemez."
            else -> null
        }
    }

    fun yol(pid: String, t: Talep): String = "t/$pid/${FmKurallari.ay(t.tarih)}/${t.id}.json"

    fun duzeltmeKimligi(kayitId: String): String = "d-$kayitId"

    private fun aralik(t: Talep): LongRange {
        val bas = LocalDate.parse(t.tarih).toEpochDay() * 1440 + FmKurallari.saatDk(t.baslangic)
        return bas until bas + FmKurallari.sureDk(t.baslangic, t.bitis)
    }

    private fun saatHatasi(b: String, s: String): String? = try {
        FmKurallari.sureHatasi(b, s)
    } catch (e: Exception) {
        "Başlangıç ve bitiş saatini seçin."
    }

    /** Dosyayı personelin telefonu yazar; elle bozulmuş bir talep amirin ekranını etkilemesin diye atlanır. */
    fun gecerli(t: Talep, yol: String): Boolean = try {
        LocalDate.parse(t.tarih)
        OffsetDateTime.parse(t.olusturma)
        t.kararZamani?.let { OffsetDateTime.parse(it) }
        listOfNotNull(t.eskiBaslangic, t.eskiBitis).forEach { FmKurallari.saatDk(it) }
        saatHatasi(t.baslangic, t.bitis) == null && (t.tur == HATIRLATMA || t.duzeltme && t.kayitId != null) &&
            t.durum in setOf(ACIK, GERI, KABUL, RET) && yol.endsWith("/${FmKurallari.ay(t.tarih)}/${t.id}.json")
    } catch (e: Exception) {
        false
    }

    private fun kayitAraligi(k: KisiselKayit): LongRange {
        val bas = LocalDate.parse(k.tarih).toEpochDay() * 1440 + FmKurallari.saatDk(k.baslangic)
        return bas until bas + k.sureDk
    }

    private fun kesisir(a: LongRange, b: LongRange) = a.first <= b.last && b.first <= a.last

    /** Yeni talebin engeli; yoksa null. kayit: düzeltmede kişinin güncel kaydı. digerleri: kişinin o aydaki talepleri. listem: kişinin listesindeki kayıtlar. */
    fun gonderimHatasi(
        t: Talep,
        kayit: KisiselKayit?,
        digerleri: List<Talep>,
        sorumlular: List<Sorumlu>,
        bugun: LocalDate,
        listem: List<KisiselKayit> = emptyList(),
    ): String? {
        ayHatasi(t.tarih, bugun)?.let { return it }
        saatHatasi(t.baslangic, t.bitis)?.let { return it }
        if (t.aciklama.isBlank()) return "Açıklama yazın."
        val aciklar = digerleri.filter { it.acik }
        if (t.duzeltme) {
            if (kayit == null || kayit.id != t.kayitId || kayit.tarih != t.tarih) return "Bu kayıt artık listenizde yok. Ekranı yenileyin."
            if (kayit.baslangic == t.baslangic && kayit.bitis == t.bitis) return "Önerdiğiniz saatler kayıttakiyle aynı."
            if (aciklar.any { it.kayitId == t.kayitId }) return "Bu kayıt için açık bir talebiniz var."
        } else {
            if (sorumlular.none { it.id == t.sorumluId }) return "Hatırlatma gönderilecek kişiyi seçin."
            val a = aralik(t)
            listem.firstOrNull { kesisir(a, kayitAraligi(it)) }?.let {
                return "Bu saatlerde listenizde kayıt var (${it.baslangic}–${it.bitis}). Saati yanlışsa o kayıttan düzeltme isteyin."
            }
            if (aciklar.any { !it.duzeltme && it.id != t.id && kesisir(a, aralik(it)) }) {
                return "Bu gün ve saatler için açık bir hatırlatmanız var."
            }
        }
        return null
    }

    /** Yeni talebi dosyaya ekler; aynı dosyada başka açık talep varsa IslemHatasi. Aynısı zaten yazılmışsa (yanıtı kaybolmuş istek) değişmez. */
    fun ekle(d: TalepDosyasi?, t: Talep): TalepDosyasi {
        val eski = d ?: TalepDosyasi()
        if (eski.talepler.any { it.acik && it == t }) return eski
        if (eski.talepler.any { it.acik }) throw IslemHatasi("Bu kayıt için açık bir talebiniz var.")
        // olusturma dosya içinde talebin kimliğidir; aynı saniyede yeniden açılırsa bir sonraki boş saniye verilir.
        var zaman = t.olusturma
        while (eski.talepler.any { it.olusturma == zaman }) zaman = OffsetDateTime.parse(zaman).plusSeconds(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx"))
        return eski.copy(talepler = eski.talepler + t.copy(olusturma = zaman))
    }

    /**
     * Açık talebi kapatır (geri / kabul / ret). Açık talep yoksa veya başka bir talepse TalepKapandi.
     * Aynı kararı aynı kişi zaten yazmışsa (yanıtı kaybolmuş istek) değişmeden döner.
     */
    fun kapat(d: TalepDosyasi?, olusturma: String, durum: String, veren: String?, gerekce: String?, simdi: String): TalepDosyasi {
        if (d != null && d.talepler.any { it.olusturma == olusturma && it.durum == durum && it.kararVeren == veren }) return d
        val sira = d?.talepler?.indexOfFirst { it.acik && it.olusturma == olusturma } ?: -1
        if (d == null || sira < 0) throw TalepKapandi("Talep bu sırada kapanmış veya geri çekilmiş.")
        if (durum == RET && gerekce.isNullOrBlank()) throw IslemHatasi("Ret gerekçesi yazın.")
        val yeni = d.talepler[sira].copy(durum = durum, kararZamani = simdi, kararVeren = veren, gerekce = gerekce?.trim()?.ifEmpty { null })
        return d.copy(talepler = d.talepler.toMutableList().also { it[sira] = yeni })
    }

    /** Talep bu kullanıcıya mı ait? Yönetici hepsini görür. */
    fun banaMi(t: Talep, kayit: Kayit?, rol: String, kullanici: String, sorumluId: String): Boolean = when {
        rol == "yonetici" -> true
        t.duzeltme -> kayit?.giren == kullanici
        else -> t.sorumluId == sorumluId
    }

    fun durumMetni(durum: String): String = when (durum) {
        ACIK -> "Bekliyor"
        GERI -> "Geri çekildi"
        KABUL -> "Kabul edildi"
        RET -> "Reddedildi"
        else -> durum
    }
}
