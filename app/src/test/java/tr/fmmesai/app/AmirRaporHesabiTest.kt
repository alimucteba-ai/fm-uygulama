package tr.fmmesai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.fmmesai.app.veri.AmirRaporHesabi
import tr.fmmesai.app.veri.AmirRaporHesabi.Donem
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.YillikRaporHesabi
import tr.fmmesai.app.veri.YillikRaporHesabi.Siralama
import java.time.LocalDate

/** TASARIM §11 vardiya amiri raporu. §11.4 örneği web testiyle ortaktır. Ad ve siciller sahtedir. */
class AmirRaporHesabiTest {

    private val bugun = LocalDate.of(2026, 12, 30)
    private var sayac = 0

    /** 180 dk'lık FM. */
    private fun fm(
        sicil: String,
        tarih: String,
        yerleske: String = "M2",
        silindi: Boolean = false,
        id: String = "k${sayac++}",
        sureDk: Int = 180,
    ) = Kayit(
        id = id, yerleske = yerleske, sicil = sicil, ad = "AD $sicil", tarih = tarih,
        baslangic = "17:00", bitis = "20:00", ertesiGun = false, sureDk = sureDk,
        telafiTuru = "TOPLANTI", aciklama = "gizli açıklama", giren = "9001", girenAd = "ÖRNEK AMİR",
        girisZamani = "${tarih}T20:00:00+03:00", guncellemeZamani = "${tarih}T20:00:00+03:00", guncelleyen = "9001",
        silindi = silindi,
    )

    private fun aylar(sicil: String, yil: Int, aylar: IntRange, adet: Int): List<Kayit> =
        aylar.flatMap { ay -> (1..adet).map { gun -> fm(sicil, "%04d-%02d-%02d".format(java.util.Locale.ROOT, yil, ay, gun)) } }

    private fun kisi(sicil: String, ad: String, yerleske: String = "M2", aktif: Boolean = true) = Personel(sicil, ad, yerleske, aktif)

    private val ornekPersonel = listOf(
        kisi("1", "A"), kisi("2", "B"), kisi("3", "C"), kisi("4", "D"), kisi("5", "E"), kisi("6", "F"),
    )

    private fun ornekKayitlar(): List<Kayit> =
        aylar("1", 2025, 1..12, 2) + aylar("2", 2025, 1..12, 3) + aylar("3", 2025, 1..12, 1) +
            listOf(fm("4", "2025-03-05"), fm("4", "2025-09-05")) + aylar("5", 2025, 1..5, 6)

    private fun AmirRaporHesabi.Ozet.kisi(ad: String) = satirlar.single { it.ad == ad }

    @Test
    fun ortak_ornek_11_4() {
        val o = AmirRaporHesabi.hesapla(ornekKayitlar(), ornekPersonel, "M2", Donem(2025), bugun)
        assertEquals(12, o.aySayisi)
        assertEquals(6, o.personelSayisi)
        assertEquals(24 + 36 + 12 + 2 + 30, o.fmAdedi)
        assertEquals(2, o.duzenliSayisi)
        assertEquals(90 * 60.0, o.ortalamaDk!!, 0.0001)

        assertEquals(listOf("A", "B"), o.satirlar.filter { it.duzenli }.map { it.ad }.sorted())
        assertEquals(
            mapOf("A" to 72 * 60, "B" to 108 * 60, "C" to 36 * 60, "D" to 6 * 60, "E" to 90 * 60, "F" to 0),
            o.satirlar.associate { it.ad to it.toplamDk },
        )
        assertEquals(-18 * 60, o.kisi("A").farkDk)
        assertEquals("ortalamanın 18,0 sa altında", AmirRaporHesabi.durumMetni(o.kisi("A").farkDk))
        assertEquals(18 * 60, o.kisi("B").farkDk)
        assertEquals("ortalamanın 18,0 sa üstünde", AmirRaporHesabi.durumMetni(o.kisi("B").farkDk))
        for (ad in listOf("C", "D", "E", "F")) {
            assertNull(ad, o.kisi(ad).farkDk)
            assertEquals("Düzenli gelmiyor, ortalamaya dahil değil", AmirRaporHesabi.durumMetni(o.kisi(ad).farkDk))
        }
        // Ay ay saat ve FM sayısı
        assertEquals(List(12) { 360 }, o.kisi("A").aylikDk)
        assertEquals(List(12) { 2 }, o.kisi("A").aylikAdet)
        assertEquals(listOf(6, 6, 6, 6, 6, 0, 0, 0, 0, 0, 0, 0), o.kisi("E").aylikAdet)
        assertEquals("2025-09-05", o.kisi("D").sonFm)
        assertNull(o.kisi("F").sonFm)
    }

    @Test
    fun varsayilan_siralama_en_az_saat_ustte() {
        val o = AmirRaporHesabi.hesapla(ornekKayitlar(), ornekPersonel, "M2", Donem(2025), bugun)
        assertEquals(listOf("F", "D", "C", "A", "E", "B"), o.satirlar.map { it.ad })
        assertEquals(
            listOf("B", "E", "A", "C", "D", "F"),
            AmirRaporHesabi.sirala(o.satirlar, Siralama.ADET, artan = false).map { it.ad },
        )
        // Eşitlikte Türkçe ad sırası
        val p = listOf(kisi("1", "ŞEVKET"), kisi("2", "SELİM"), kisi("3", "ÇETİN"), kisi("4", "CEM"))
        val esit = AmirRaporHesabi.hesapla(emptyList(), p, "M2", Donem(2025), bugun)
        assertEquals(listOf("CEM", "ÇETİN", "SELİM", "ŞEVKET"), esit.satirlar.map { it.ad })
    }

    @Test
    fun aylikta_iki_fm_duzenli_bir_fm_degil() {
        val k = listOf(
            fm("1", "2026-11-03"), fm("1", "2026-11-20"), fm("2", "2026-11-04"),
            fm("2", "2026-10-31"), fm("2", "2026-12-01"), // başka aylar sayılmaz
        )
        val o = AmirRaporHesabi.hesapla(k, ornekPersonel.take(3), "M2", Donem(2026, 11), bugun)
        assertEquals(1, o.aySayisi)
        assertTrue(o.kisi("A").duzenli)
        assertEquals("2026-11-20", o.kisi("A").sonFm)
        assertEquals("ortalamada", AmirRaporHesabi.durumMetni(o.kisi("A").farkDk))
        assertFalse(o.kisi("B").duzenli)
        assertEquals(1, o.kisi("B").adet)
        assertEquals(180, o.kisi("B").toplamDk)
        assertEquals(0, o.kisi("C").adet)
        assertEquals(360.0, o.ortalamaDk!!, 0.0001)
        assertEquals(3, o.fmAdedi)
    }

    @Test
    fun yalniz_kendi_hattinin_aktif_personeli() {
        val personel = listOf(kisi("0001", "A", " m2 "), kisi("2", "YEDİ", "M7"), kisi("3", "PASİF", aktif = false))
        val k = listOf(
            fm("1", "2026-05-01"), fm("1", "2026-05-02", yerleske = "M7"), // kişinin tüm kayıtları sayılır
            fm("2", "2026-05-01"), fm("2", "2026-05-02", yerleske = "M7"),
            fm("3", "2026-05-01"), fm("99", "2026-05-01"), // pasif ve listede olmayan
        )
        val m2 = AmirRaporHesabi.hesapla(k, personel, "m2", Donem(2026, 5), bugun)
        assertEquals("M2", m2.hat)
        assertEquals(listOf("1"), m2.satirlar.map { it.sicil })
        assertEquals(2, m2.fmAdedi)
        assertEquals(360, m2.toplamDk)
        val m7 = AmirRaporHesabi.hesapla(k, personel, "M7", Donem(2026, 5), bugun)
        assertEquals(listOf("YEDİ"), m7.satirlar.map { it.ad })
    }

    @Test(expected = IllegalArgumentException::class)
    fun hat_bos_olamaz() {
        AmirRaporHesabi.hesapla(emptyList(), ornekPersonel, " ", Donem(2026), bugun)
    }

    @Test
    fun silinen_ve_yinelenen_kayit() {
        val k = listOf(
            fm("1", "2026-05-01", id = "x"), fm("1", "2026-05-01", id = "x"),
            fm("1", "2026-05-02", silindi = true),
        )
        val o = AmirRaporHesabi.hesapla(k, ornekPersonel.take(1), "M2", Donem(2026, 5), bugun)
        assertEquals(1, o.fmAdedi)
        assertEquals(180, o.toplamDk)
        assertFalse(o.kisi("A").duzenli)
    }

    @Test
    fun donem_ay_sayisi() {
        fun n(yil: Int, ay: Int?, bugun: String) = AmirRaporHesabi.donemAySayisi(Donem(yil, ay), LocalDate.parse(bugun))
        assertEquals(12, n(2025, null, "2026-01-01"))
        assertEquals(1, n(2026, null, "2026-01-31"))
        assertEquals(1, n(2026, null, "2026-02-01"))
        assertEquals(11, n(2026, null, "2026-12-30"))
        assertEquals(1, n(2026, 12, "2026-12-30"))
    }

    @Test
    fun duzenli_esikleri_ve_icinde_bulunulan_ay() {
        assertEquals(2, AmirRaporHesabi.DUZENLI_AYLIK_ADET)
        assertEquals(0.5, AmirRaporHesabi.DUZENLI_AY_ORANI, 0.0)
        assertTrue(AmirRaporHesabi.duzenliMi(24, 6, 12))
        assertFalse(AmirRaporHesabi.duzenliMi(23, 12, 12))
        assertFalse(AmirRaporHesabi.duzenliMi(24, 5, 12))
        assertFalse(AmirRaporHesabi.duzenliMi(22, 5, 11)) // 5*2 < 11
        assertTrue(AmirRaporHesabi.duzenliMi(22, 6, 11))
        // İçinde bulunulan ayın (aralık) kayıtları da sayılır: 20 + 2 = 22, N = 11
        val k = aylar("1", 2026, 1..10, 2) + aylar("1", 2026, 12..12, 2)
        val o = AmirRaporHesabi.hesapla(k, ornekPersonel.take(1), "M2", Donem(2026), bugun)
        assertEquals(11, o.aySayisi)
        assertTrue(o.kisi("A").duzenli)
    }

    @Test
    fun duzenli_yokken_ortalama_bos() {
        val o = AmirRaporHesabi.hesapla(listOf(fm("1", "2026-05-01")), ornekPersonel, "M2", Donem(2026, 5), bugun)
        assertEquals(0, o.duzenliSayisi)
        assertNull(o.ortalamaDk)
        assertTrue(o.satirlar.all { it.farkDk == null })
    }

    /** §11.5: M2 seçili yönetici ile M2 amiri aynı ortalamayı görür; "listede yok" kişi ortalamaya girmez. */
    @Test
    fun yonetici_yillik_ortalamasi_amirle_ayni() {
        val k = ornekKayitlar() + aylar("77", 2025, 1..12, 4) + // listede yok, düzenli olurdu
            fm("1", "2025-06-15", yerleske = "M7") // listedeki kişinin başka hattaki kaydı ikisinde de sayılır
        val personel = ornekPersonel + kisi("8", "YEDİ", "M7")
        val amir = AmirRaporHesabi.hesapla(k, personel, "M2", Donem(2025), bugun)
        val yonetici = YillikRaporHesabi.hesapla(k, personel, 2025, "M2", bugun = bugun)
        assertEquals(amir.ortalamaDk!!, yonetici.ortalamaDk!!, 0.0001)
        assertEquals(2, yonetici.duzenliSayisi)
        val listedekiler = yonetici.satirlar.filter { it.listedeVar }
        assertEquals(amir.satirlar.map { it.sicil to it.farkDk }, listedekiler.map { it.sicil to it.ortalamayaFarkDk })
        assertEquals(amir.satirlar.map { it.toplamDk }, listedekiler.map { it.toplamDk })
        val yabanci = yonetici.satirlar.single { it.sicil == "77" }
        assertEquals(48, yabanci.adet)
        assertFalse(yabanci.duzenli)
        assertNull(yabanci.ortalamayaFarkDk)
        // Tümü: düzenli grup iki hattın aktif listesinden
        val tumu = YillikRaporHesabi.hesapla(k + aylar("8", 2025, 1..12, 2), personel, 2025, null, bugun = bugun)
        assertEquals(3, tumu.duzenliSayisi)
    }

    @Test
    fun yonetici_yillik_csv_duzenli_olmayanda_fark_bos() {
        val o = YillikRaporHesabi.hesapla(ornekKayitlar(), ornekPersonel, 2025, "M2", bugun = bugun)
        val satirlar = YillikRaporHesabi.csvOlustur(o).split("\r\n")
        assertTrue(satirlar.contains("1;A;M2;24;72,00;02.12.2025;-18,00"))
        assertTrue(satirlar.contains("3;C;M2;12;36,00;01.12.2025;"))
        assertTrue(satirlar.contains("6;F;M2;0;0,00;;"))
    }

    @Test
    fun ortalamada_siniri_otuz_dakika() {
        // 360 ve 420 dk → ortalama 390, fark ±30 → ortalamada; 360 ve 422 → ±31
        fun durumlar(ek: Int) = AmirRaporHesabi.hesapla(
            listOf(fm("1", "2026-05-01"), fm("1", "2026-05-02"), fm("2", "2026-05-01"), fm("2", "2026-05-02", sureDk = 180 + ek)),
            ornekPersonel.take(2), "M2", Donem(2026, 5), bugun,
        ).satirlar.map { YillikRaporHesabi.farkTuru(it.farkDk!!) }
        assertEquals(List(2) { YillikRaporHesabi.FarkTuru.ORTALAMADA }, durumlar(60))
        assertEquals(listOf(YillikRaporHesabi.FarkTuru.ALTINDA, YillikRaporHesabi.FarkTuru.USTUNDE), durumlar(62))
    }
}
