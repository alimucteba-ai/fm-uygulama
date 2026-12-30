package tr.fmmesai.app.veri

import java.text.Collator
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Yönetici yıllık mesai raporu hesabı (TASARIM §9.3, §11.5). Android'e bağımlı değildir; JVM birim testiyle sınanır.
 * - silindi=true hariç; süre sure_dk (ertesi gün dahil); yıl = tarih yılı. Listedeki kişinin o yılki tüm kayıtları,
 *   listede olmayanın yalnız seçili yerleşkedeki (kayit.yerleske) kayıtları sayılır.
 * - Kapsam: seçili yerleşkenin aktif personeli + o yıl FM kaydı olan diğer siciller ("listede yok").
 * - Hiç FM'i olmayan aktif personel 0 sa, 0 adet, son FM yok.
 * - Ortalama = yalnız düzenli gelen (§11.3) aktif listedeki kişilerin toplam süre ortalaması; diğerlerinde fark yoktur.
 * - Sıralama: Saat veya Adet (artan / azalan); eşitlikte ad (Türkçe sıralama).
 */
object YillikRaporHesabi {

    enum class Siralama { SAAT, ADET }

    /** Ortalamaya göre fark gösterimi: ±0,5 sa içinde "ortalamada". */
    enum class FarkTuru { ALTINDA, ORTALAMADA, USTUNDE }

    const val ORTALAMADA_ESIK_DK = 30

    data class Satir(
        val sicil: String,
        val ad: String,
        val yerleske: String,
        /** Seçili yerleşkenin aktif personel listesinde yoksa false ("listede yok" çipi). */
        val listedeVar: Boolean,
        val toplamDk: Int,
        val adet: Int,
        /** Son FM tarihi (YYYY-MM-DD) ya da null. */
        val sonFm: String?,
        /** Ocak..Aralık dakika toplamları (12 eleman). */
        val aylikDk: List<Int>,
        /** Aktif listede ve düzenli geliyor (§11.3): ortalamaya girer. */
        val duzenli: Boolean,
        /** toplam − düzenli ortalama (dakika, yuvarlanmış); düzenli olmayanda null. */
        val ortalamayaFarkDk: Int?,
    )

    fun farkTuru(farkDk: Int): FarkTuru = when {
        abs(farkDk) <= ORTALAMADA_ESIK_DK -> FarkTuru.ORTALAMADA
        farkDk < 0 -> FarkTuru.ALTINDA
        else -> FarkTuru.USTUNDE
    }

    data class Ozet(
        val yil: Int,
        val yerleske: String?,
        val personelSayisi: Int,
        val fmAdedi: Int,
        val toplamDk: Int,
        val duzenliSayisi: Int,
        /** Düzenli gelen kişi yoksa null. */
        val ortalamaDk: Double?,
        val satirlar: List<Satir>,
    )

    internal val trSiralama: Collator = Collator.getInstance(Locale.forLanguageTag("tr-TR")).apply { strength = Collator.SECONDARY }

    private fun yerleskeNormal(y: String?): String? = y?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    private fun yili(tarih: String): Int? = try {
        LocalDate.parse(tarih).year
    } catch (e: Exception) {
        null
    }

    private fun ayi(tarih: String): Int? = try {
        LocalDate.parse(tarih).monthValue
    } catch (e: Exception) {
        null
    }

    /**
     * @param yerleske "M2" / "M7"; null = Tümü
     * @param artan true: ↑ (küçükten büyüğe)
     * @param bugun düzenli kuralındaki dönem uzunluğu için (§11.3)
     */
    fun hesapla(
        kayitlar: List<Kayit>,
        personel: List<Personel>,
        yil: Int,
        yerleske: String?,
        siralama: Siralama = Siralama.SAAT,
        artan: Boolean = true,
        bugun: LocalDate = LocalDate.now(),
    ): Ozet {
        val y = yerleskeNormal(yerleske)
        val aySayisi = AmirRaporHesabi.donemAySayisi(AmirRaporHesabi.Donem(yil), bugun)
        val aktifler = personel
            .filter { it.aktif && (y == null || yerleskeNormal(it.yerleske) == y) }
            .associateBy { FmKurallari.sicilNormal(it.sicil) }
        val secili = kayitlar.filter { k ->
            !k.silindi && yili(k.tarih) == yil &&
                (y == null || yerleskeNormal(k.yerleske) == y || FmKurallari.sicilNormal(k.sicil) in aktifler)
        }
        // Aynı id iki kez gelirse bir kez sayılır.
        val tekil = LinkedHashMap<String, Kayit>().apply { secili.forEach { put(it.id, it) } }.values
        val kayitGruplari = tekil.groupBy { FmKurallari.sicilNormal(it.sicil) }
        val siciller = LinkedHashSet<String>().apply {
            addAll(aktifler.keys)
            addAll(kayitGruplari.keys)
        }.filter { it.isNotEmpty() }

        val hamSatirlar = siciller.map { sicil ->
            val liste = kayitGruplari[sicil].orEmpty()
            val p = aktifler[sicil]
            val sonKayit = liste.maxWithOrNull(compareBy<Kayit>({ it.tarih }, { it.baslangic }))
            val aylik = IntArray(12)
            for (k in liste) ayi(k.tarih)?.let { aylik[it - 1] += k.sureDk }
            val aktifAy = liste.mapNotNull { ayi(it.tarih) }.distinct().size
            Satir(
                sicil = sicil,
                ad = p?.ad ?: sonKayit?.ad ?: sicil,
                yerleske = yerleskeNormal(p?.yerleske) ?: yerleskeNormal(sonKayit?.yerleske) ?: "",
                listedeVar = p != null,
                toplamDk = liste.sumOf { it.sureDk },
                adet = liste.size,
                sonFm = sonKayit?.tarih,
                aylikDk = aylik.toList(),
                duzenli = p != null && AmirRaporHesabi.duzenliMi(liste.size, aktifAy, aySayisi),
                ortalamayaFarkDk = null,
            )
        }
        val toplam = hamSatirlar.sumOf { it.toplamDk }
        val duzenliler = hamSatirlar.filter { it.duzenli }
        val ortalama = if (duzenliler.isEmpty()) null else duzenliler.sumOf { it.toplamDk }.toDouble() / duzenliler.size
        val farkli = hamSatirlar.map { s ->
            if (s.duzenli && ortalama != null) s.copy(ortalamayaFarkDk = (s.toplamDk - ortalama).roundToInt()) else s
        }

        val anahtar: (Satir) -> Int = if (siralama == Siralama.SAAT) { s -> s.toplamDk } else { s -> s.adet }
        val adSirasi = Comparator<Satir> { a, b -> trSiralama.compare(a.ad, b.ad) }
        val birincil = if (artan) compareBy(anahtar) else compareByDescending(anahtar)
        val sirali = farkli.sortedWith(birincil.then(adSirasi).thenBy { it.sicil })

        return Ozet(
            yil = yil,
            yerleske = y,
            personelSayisi = sirali.size,
            fmAdedi = sirali.sumOf { it.adet },
            toplamDk = toplam,
            duzenliSayisi = duzenliler.size,
            ortalamaDk = ortalama,
            satirlar = sirali,
        )
    }

    /** "ortalamanın 12,5 sa altında" / "ortalamanın 3 sa üstünde" / "ortalamada". */
    fun farkMetni(farkDk: Int): String = when (farkTuru(farkDk)) {
        FarkTuru.ORTALAMADA -> "ortalamada"
        FarkTuru.ALTINDA -> "ortalamanın ${saatKisa(-farkDk)} sa altında"
        FarkTuru.USTUNDE -> "ortalamanın ${saatKisa(farkDk)} sa üstünde"
    }

    /** Saat, 1 ondalık, virgüllü: 750 dk → "12,5"; 480 → "8,0". */
    fun saatKisa(dk: Int): String {
        val onda = (dk / 6.0).roundToInt() // 0,1 saat birimi
        return "${onda / 10},${abs(onda % 10)}"
    }

    /** Tam saate yuvarlanmış (aylık grafik etiketi): 750 dk → "13". */
    fun saatTam(dk: Int): String = (dk / 60.0).roundToInt().toString()

    /** Sayıya Türkçe belirtme durumu eki: 1'i, 2'si, 3'ü, 6'sı, 9'u, 10'u, 12'si ... ("12 ayın 5'i"). */
    fun sayiEki(n: Int): String {
        val son = n % 10
        val ek = when {
            n == 0 -> "ı"
            son == 0 -> when ((n / 10) % 10) { 1, 3 -> "u"; 2, 5 -> "si"; 7, 8 -> "i"; 4, 6, 9 -> "ı"; else -> "ü" }
            son == 1 || son == 5 || son == 8 -> "i"
            son == 2 || son == 7 -> "si"
            son == 3 || son == 4 -> "ü"
            son == 6 -> "sı"
            else -> "u" // 9
        }
        return "$n'$ek"
    }

    // ---------------------------------------------------------------- CSV (§6 kodlama kuralları)

    val CSV_BASLIKLAR = listOf("Sicil", "Ad_Soyad", "Yerleske", "FM_Adedi", "Toplam_Saat", "Son_FM", "Ortalamaya_Fark_Saat")

    fun csvDosyaAdi(yil: Int, yerleske: String?, bugun: LocalDate): String =
        "FM-APP-YILLIK_${yil}_${yerleske ?: "TUMU"}_$bugun.csv"

    private fun csvAlan(s: String): String {
        val gerek = s.contains(';') || s.contains('"') || s.contains('\n') || s.contains('\r')
        return if (gerek) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun ondalik(dk: Int): String = String.format(Locale.ROOT, "%.2f", dk / 60.0).replace('.', ',')

    /** UTF-8 BOM, `;`, `\r\n`; satırlar ekrandaki sırayla. Düzenli olmayanda fark sütunu boştur (§11.5). */
    fun csvOlustur(ozet: Ozet): String {
        val sb = StringBuilder()
        sb.append('﻿')
        sb.append(CSV_BASLIKLAR.joinToString(";")).append("\r\n")
        for (s in ozet.satirlar) {
            val son = s.sonFm?.let {
                try {
                    val d = LocalDate.parse(it)
                    String.format(Locale.ROOT, "%02d.%02d.%04d", d.dayOfMonth, d.monthValue, d.year)
                } catch (e: Exception) {
                    it
                }
            } ?: ""
            val alanlar = listOf(
                s.sicil, s.ad, s.yerleske, s.adet.toString(), ondalik(s.toplamDk), son,
                s.ortalamayaFarkDk?.let { ondalik(it) } ?: "",
            )
            sb.append(alanlar.joinToString(";") { csvAlan(it) }).append("\r\n")
        }
        return sb.toString()
    }
}
