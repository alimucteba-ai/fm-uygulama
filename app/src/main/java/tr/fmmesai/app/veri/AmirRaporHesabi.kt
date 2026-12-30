package tr.fmmesai.app.veri

import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Vardiya amirinin salt okunur raporu ve düzenli grup ortalaması (TASARIM §11).
 * Android'e bağımlı değildir; JVM birim testiyle sınanır (§11.4 ortak örnek, web ile aynı sonuç).
 * - Kişiler: personel listesinde aktif ve yerleşkesi amirin hattı olan herkes (0 FM dahil); listede olmayanlar gösterilmez.
 * - Kişinin dönemdeki tüm kayıtları sayılır (silindi hariç, aynı id bir kez).
 * - Ortalama yalnız düzenli gelenlerin toplam süre ortalamasıdır; düzenli gelmeyende fark yoktur.
 * Sonuç yalnız kişi başına toplam taşır; tek tek kayıt (açıklama, giren kişi) içermez.
 */
object AmirRaporHesabi {

    /** Düzenli sayılmak için dönemde ay başına en az FM sayısı. */
    const val DUZENLI_AYLIK_ADET = 2

    /** Düzenli sayılmak için FM'si olan ayların dönemdeki aylara en az oranı. */
    const val DUZENLI_AY_ORANI = 0.5

    /** ay = null: yıllık rapor; 1..12: aylık rapor. */
    data class Donem(val yil: Int, val ay: Int? = null) {
        init {
            require(ay == null || ay in 1..12) { "Geçersiz ay: $ay" }
        }

        fun kapsar(t: LocalDate): Boolean = t.year == yil && (ay == null || t.monthValue == ay)
    }

    data class Satir(
        val sicil: String,
        val ad: String,
        val toplamDk: Int,
        val adet: Int,
        /** Dönemdeki son FM tarihi (YYYY-MM-DD) ya da null. */
        val sonFm: String?,
        /** Ocak..Aralık dakika toplamları ve FM sayıları (12'şer eleman). */
        val aylikDk: List<Int>,
        val aylikAdet: List<Int>,
        val duzenli: Boolean,
        /** toplam − düzenli ortalama (dakika); düzenli gelmeyende null. */
        val farkDk: Int?,
    )

    data class Ozet(
        val donem: Donem,
        val hat: String,
        /** Düzenli kuralındaki N (§11.3). */
        val aySayisi: Int,
        val personelSayisi: Int,
        val fmAdedi: Int,
        val toplamDk: Int,
        val duzenliSayisi: Int,
        /** Düzenli gelen kişi yoksa null. */
        val ortalamaDk: Double?,
        val satirlar: List<Satir>,
    )

    /** N: aylıkta 1; geçmiş yılda 12; içinde bulunulan yılda tamamlanmış ay sayısı (en az 1). */
    fun donemAySayisi(donem: Donem, bugun: LocalDate): Int = when {
        donem.ay != null -> 1
        donem.yil < bugun.year -> 12
        donem.yil == bugun.year -> (bugun.monthValue - 1).coerceAtLeast(1)
        else -> 1
    }

    fun duzenliMi(adet: Int, aktifAy: Int, aySayisi: Int): Boolean =
        adet >= DUZENLI_AYLIK_ADET * aySayisi && aktifAy >= DUZENLI_AY_ORANI * aySayisi

    /** @param hat oturumdaki kullanıcının hattı (ekrandan alınmaz) */
    fun hesapla(kayitlar: List<Kayit>, personel: List<Personel>, hat: String, donem: Donem, bugun: LocalDate): Ozet {
        val h = requireNotNull(YerleskeKurallari.normal(hat)) { "Hat tanımsız" }
        val n = donemAySayisi(donem, bugun)

        val tekil = LinkedHashMap<String, Pair<LocalDate, Kayit>>()
        for (k in kayitlar) {
            if (k.silindi) continue
            val t = tarihOku(k.tarih) ?: continue
            if (donem.kapsar(t)) tekil[k.id] = t to k
        }
        val gruplar = tekil.values.groupBy { FmKurallari.sicilNormal(it.second.sicil) }

        val ham = personel
            .filter { it.aktif && YerleskeKurallari.normal(it.yerleske) == h }
            .associateBy { FmKurallari.sicilNormal(it.sicil) }
            .filterKeys { it.isNotEmpty() }
            .map { (sicil, p) ->
                val liste = gruplar[sicil].orEmpty()
                val aylikDk = IntArray(12)
                val aylikAdet = IntArray(12)
                for ((t, k) in liste) {
                    aylikDk[t.monthValue - 1] += k.sureDk
                    aylikAdet[t.monthValue - 1]++
                }
                Satir(
                    sicil = sicil,
                    ad = p.ad,
                    toplamDk = aylikDk.sum(),
                    adet = liste.size,
                    sonFm = liste.maxOfOrNull { it.first }?.toString(),
                    aylikDk = aylikDk.toList(),
                    aylikAdet = aylikAdet.toList(),
                    duzenli = duzenliMi(liste.size, aylikAdet.count { it > 0 }, n),
                    farkDk = null,
                )
            }

        val duzenliler = ham.filter { it.duzenli }
        val ortalama = if (duzenliler.isEmpty()) null else duzenliler.sumOf { it.toplamDk }.toDouble() / duzenliler.size
        val satirlar = ham.map { s ->
            if (s.duzenli && ortalama != null) s.copy(farkDk = (s.toplamDk - ortalama).roundToInt()) else s
        }
        return Ozet(
            donem = donem,
            hat = h,
            aySayisi = n,
            personelSayisi = satirlar.size,
            fmAdedi = satirlar.sumOf { it.adet },
            toplamDk = satirlar.sumOf { it.toplamDk },
            duzenliSayisi = duzenliler.size,
            ortalamaDk = ortalama,
            satirlar = sirala(satirlar),
        )
    }

    /** Varsayılan Saat ↑: en az gelen en üstte. Eşitlikte ad (Türkçe), sonra sicil. */
    fun sirala(
        satirlar: List<Satir>,
        siralama: YillikRaporHesabi.Siralama = YillikRaporHesabi.Siralama.SAAT,
        artan: Boolean = true,
    ): List<Satir> {
        val anahtar: (Satir) -> Int = if (siralama == YillikRaporHesabi.Siralama.SAAT) { s -> s.toplamDk } else { s -> s.adet }
        val birincil = if (artan) compareBy(anahtar) else compareByDescending(anahtar)
        val adSirasi = Comparator<Satir> { a, b -> YillikRaporHesabi.trSiralama.compare(a.ad, b.ad) }
        return satirlar.sortedWith(birincil.then(adSirasi).thenBy { it.sicil })
    }

    const val DUZENLI_DEGIL_METNI = "Düzenli gelmiyor, ortalamaya dahil değil"

    /** Ortalamaya göre durum: düzenli gelende fark, gelmeyende sabit etiket. */
    fun durumMetni(farkDk: Int?): String = farkDk?.let { YillikRaporHesabi.farkMetni(it) } ?: DUZENLI_DEGIL_METNI

    private fun tarihOku(tarih: String): LocalDate? = try {
        LocalDate.parse(tarih)
    } catch (e: Exception) {
        null
    }
}
