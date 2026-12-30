package tr.fmmesai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.YillikRaporHesabi
import tr.fmmesai.app.veri.YillikRaporHesabi.FarkTuru
import tr.fmmesai.app.veri.YillikRaporHesabi.Siralama
import java.time.LocalDate

/** TASARIM §9.3 yıllık rapor hesabı. Örnek ad/siciller sahtedir. */
class YillikRaporHesabiTest {

    private var sayac = 0

    private fun kayit(
        sicil: String,
        tarih: String,
        bas: String,
        bit: String,
        yerleske: String = "M2",
        ad: String = "AD $sicil",
        silindi: Boolean = false,
    ) = Kayit(
        id = "k${sayac++}", yerleske = yerleske, sicil = sicil, ad = ad, tarih = tarih,
        baslangic = bas, bitis = bit, ertesiGun = FmKurallari.ertesiGun(bas, bit), sureDk = FmKurallari.sureDk(bas, bit),
        telafiTuru = "TOPLANTI", aciklama = "a", giren = "9459", girenAd = "İLKER ÖRNEK",
        girisZamani = "${tarih}T20:00:00+03:00", guncellemeZamani = "${tarih}T20:00:00+03:00", guncelleyen = "9459",
        silindi = silindi,
    )

    private val personel = listOf(
        Personel("9459", "İLKER ÖRNEK", "M2"),
        Personel("9460", "SELİN DENEME", "M2"),
        Personel("9461", "AYŞE TEST", "M2"), // hiç FM yok → 0 sa
        Personel("9462", "ÇAĞRI PROVA", "M7"),
        Personel("9463", "ESKİ PERSONEL", "M2", aktif = false),
    )

    private val kayitlar = listOf(
        kayit("9459", "2026-01-10", "16:30", "20:00"), // 210
        kayit("9459", "2026-03-05", "22:00", "02:00"), // ertesi gün, 240
        kayit("9459", "2026-03-06", "08:00", "09:00", silindi = true), // hariç
        kayit("9460", "2026-12-01", "17:00", "18:00"), // 60
        kayit("9460", "2025-12-31", "17:00", "23:00"), // başka yıl, hariç
        kayit("9462", "2026-05-05", "10:00", "12:00", yerleske = "M7"), // 120, M7
        kayit("9463", "2026-06-01", "10:00", "11:00", ad = "ESKİ PERSONEL"), // pasif → listede yok, 60
        kayit("009464", "2026-07-01", "10:00", "10:30", ad = "LİSTEDE YOK"), // listede hiç yok, 30
    )

    @Test
    fun m2_toplama_ertesi_gun_silinmis_haric_ve_sifirli_personel() {
        val o = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, "M2")
        val bySicil = o.satirlar.associateBy { it.sicil }
        assertEquals(setOf("9459", "9460", "9461", "9463", "9464"), bySicil.keys)
        assertEquals(450, bySicil["9459"]!!.toplamDk)
        assertEquals(2, bySicil["9459"]!!.adet)
        assertEquals("2026-03-05", bySicil["9459"]!!.sonFm)
        assertEquals(210, bySicil["9459"]!!.aylikDk[0])
        assertEquals(240, bySicil["9459"]!!.aylikDk[2])
        assertEquals(60, bySicil["9460"]!!.toplamDk)
        val sifir = bySicil["9461"]!!
        assertEquals(0, sifir.toplamDk)
        assertEquals(0, sifir.adet)
        assertNull(sifir.sonFm)
        assertTrue(sifir.listedeVar)
        assertFalse(bySicil["9463"]!!.listedeVar) // pasif
        assertFalse(bySicil["9464"]!!.listedeVar) // listede yok; sicil sıfırları atıldı
        assertEquals("LİSTEDE YOK", bySicil["9464"]!!.ad)
        // Özet
        assertEquals(5, o.personelSayisi)
        assertEquals(5, o.fmAdedi)
        assertEquals(450 + 60 + 60 + 30, o.toplamDk)
        // Düzenli gelen yok (§11.5): ortalama ve fark boş
        assertNull(o.ortalamaDk)
        assertEquals(0, o.duzenliSayisi)
        assertTrue(o.satirlar.all { it.ortalamayaFarkDk == null })
    }

    @Test
    fun ortalamaya_fark_ve_metin() {
        assertEquals(FarkTuru.USTUNDE, YillikRaporHesabi.farkTuru(330))
        assertEquals("ortalamanın 5,5 sa üstünde", YillikRaporHesabi.farkMetni(330))
        assertEquals(FarkTuru.ALTINDA, YillikRaporHesabi.farkTuru(-120))
        assertEquals("ortalamanın 2,0 sa altında", YillikRaporHesabi.farkMetni(-120))
        // ±0,5 sa içinde "ortalamada"
        assertEquals("ortalamada", YillikRaporHesabi.farkMetni(30))
        assertEquals("ortalamada", YillikRaporHesabi.farkMetni(-30))
        assertEquals(FarkTuru.USTUNDE, YillikRaporHesabi.farkTuru(31))
        // Ocak ayında N = 1: iki kişi 2'şer FM ile düzenli, üçüncüsü 1 FM ile değil (§11.3, §11.5)
        val o = YillikRaporHesabi.hesapla(
            listOf(
                kayit("9459", "2026-01-02", "10:00", "13:00"), kayit("9459", "2026-01-03", "10:00", "13:00"),
                kayit("9460", "2026-01-02", "10:00", "11:00"), kayit("9460", "2026-01-03", "10:00", "11:00"),
                kayit("9461", "2026-01-02", "10:00", "20:00"),
            ),
            personel, 2026, "M2", bugun = LocalDate.of(2026, 1, 20),
        )
        assertEquals(240.0, o.ortalamaDk!!, 0.0001)
        assertEquals(2, o.duzenliSayisi)
        assertEquals(
            mapOf("9459" to 120, "9460" to -120, "9461" to null),
            o.satirlar.associate { it.sicil to it.ortalamayaFarkDk },
        )
    }

    @Test
    fun siralama_saat_artan_varsayilan_azalan_ve_adet() {
        val artan = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, "M2")
        // 9460 ve 9463 eşit (60 dk): ad sırası ESKİ < SELİN
        assertEquals(listOf("9461", "9464", "9463", "9460", "9459"), artan.satirlar.map { it.sicil })
        val azalan = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, "M2", Siralama.SAAT, artan = false)
        assertEquals("9459", azalan.satirlar.first().sicil)
        val adet = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, "M2", Siralama.ADET, artan = false)
        assertEquals("9459", adet.satirlar.first().sicil)
        assertEquals(0, adet.satirlar.last().adet)
    }

    @Test
    fun esitlikte_turkce_ad_sirasi() {
        val p = listOf(
            Personel("1", "ŞEVKET", "M2"),
            Personel("2", "SELİM", "M2"),
            Personel("3", "ÇETİN", "M2"),
            Personel("4", "CEM", "M2"),
        )
        val o = YillikRaporHesabi.hesapla(emptyList(), p, 2026, "M2")
        assertEquals(listOf("CEM", "ÇETİN", "SELİM", "ŞEVKET"), o.satirlar.map { it.ad })
    }

    @Test
    fun tumu_ve_m7() {
        val m7 = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, "M7")
        assertEquals(listOf("9462"), m7.satirlar.map { it.sicil })
        assertEquals(120, m7.toplamDk)
        val tumu = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, null)
        assertEquals(6, tumu.personelSayisi) // 4 aktif + pasif + listede yok
        assertEquals(720, tumu.toplamDk)
    }

    @Test
    fun csv_bicimi() {
        val o = YillikRaporHesabi.hesapla(kayitlar, personel, 2026, "M2", Siralama.SAAT, artan = false)
        val csv = YillikRaporHesabi.csvOlustur(o)
        assertTrue(csv.startsWith("﻿"))
        val satirlar = csv.removePrefix("﻿").split("\r\n").filter { it.isNotEmpty() }
        assertEquals("Sicil;Ad_Soyad;Yerleske;FM_Adedi;Toplam_Saat;Son_FM;Ortalamaya_Fark_Saat", satirlar[0])
        assertEquals("9459;İLKER ÖRNEK;M2;2;7,50;05.03.2026;", satirlar[1])
        assertTrue(satirlar.any { it == "9461;AYŞE TEST;M2;0;0,00;;" })
        assertEquals(
            "FM-APP-YILLIK_2026_M2_2026-12-11.csv",
            YillikRaporHesabi.csvDosyaAdi(2026, "M2", LocalDate.of(2026, 12, 11)),
        )
    }

    @Test
    fun saat_kisa_bicim() {
        assertEquals("12,5", YillikRaporHesabi.saatKisa(750))
        assertEquals("8,0", YillikRaporHesabi.saatKisa(480))
        assertEquals("0,0", YillikRaporHesabi.saatKisa(0))
        assertEquals("13", YillikRaporHesabi.saatTam(750))
        assertEquals("0", YillikRaporHesabi.saatTam(20))
        assertEquals(
            listOf("1'i", "2'si", "3'ü", "4'ü", "5'i", "6'sı", "7'si", "8'i", "9'u", "10'u", "11'i", "12'si"),
            (1..12).map { YillikRaporHesabi.sayiEki(it) },
        )
    }
}
