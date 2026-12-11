package tr.fmmesai.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.Personel
import java.time.LocalDate

class FmKurallariTest {

    private fun kayit(
        id: String = "id-1",
        sicil: String = "9459",
        tarih: String = "2026-12-11",
        bas: String = "16:30",
        bit: String = "20:00",
        silindi: Boolean = false,
        guncelleme: String = "2026-12-11T20:15:03+03:00",
        aciklama: String = "Arıza müdahalesi",
    ) = Kayit(
        id = id, yerleske = "M2", sicil = sicil, ad = "İLKER ÖRNEK", tarih = tarih,
        baslangic = bas, bitis = bit, ertesiGun = FmKurallari.ertesiGun(bas, bit),
        sureDk = FmKurallari.sureDk(bas, bit), telafiTuru = "ACİL DURUM NÖBETİ", aciklama = aciklama,
        giren = "ali.veli", girenAd = "Ali Veli", girisZamani = "2026-12-11T20:15:03+03:00",
        guncellemeZamani = guncelleme, guncelleyen = "ali.veli", silindi = silindi,
    )

    @Test
    fun sure_ve_ertesi_gun() {
        assertEquals(210, FmKurallari.sureDk("16:30", "20:00"))
        assertFalse(FmKurallari.ertesiGun("16:30", "20:00"))
        assertEquals(510, FmKurallari.sureDk("22:00", "06:30"))
        assertTrue(FmKurallari.ertesiGun("22:00", "06:30"))
        assertTrue(FmKurallari.ertesiGun("23:00", "00:00"))
        assertEquals(60, FmKurallari.sureDk("23:00", "00:00"))
    }

    @Test
    fun sure_kurallari() {
        assertNull(FmKurallari.sureHatasi("16:30", "20:00"))
        assertNull(FmKurallari.sureHatasi("07:30", "23:30")) // tam 16 saat
        assertNotNull(FmKurallari.sureHatasi("07:30", "23:31")) // 16 saatten uzun
        assertNotNull(FmKurallari.sureHatasi("08:00", "08:00")) // 0 dk
        assertNotNull(FmKurallari.sureHatasi("20:00", "16:30")) // ertesi gün 20,5 saat
    }

    @Test
    fun saat_ondalik_virgullu() {
        assertEquals("3,50", FmKurallari.saatOndalik(210))
        assertEquals("0,02", FmKurallari.saatOndalik(1))
        assertEquals("16,00", FmKurallari.saatOndalik(960))
    }

    @Test
    fun turkce_arama() {
        val p = Personel(sicil = "00009459", ad = "İLKER ÖRNEK", yerleske = "M2")
        assertTrue(FmKurallari.personelEslesir(p, "abidin"))
        assertTrue(FmKurallari.personelEslesir(p, "akyuz"))
        assertTrue(FmKurallari.personelEslesir(p, "İlKer  örnek"))
        assertTrue(FmKurallari.personelEslesir(p, "akyüz abı"))
        assertTrue(FmKurallari.personelEslesir(p, "9459"))
        assertFalse(FmKurallari.personelEslesir(p, "mehmet"))
        assertEquals("isik", FmKurallari.aramaNormal("IŞIK"))
        assertEquals("cagri ogut", FmKurallari.aramaNormal("ÇAĞRI ÖĞÜT"))
    }

    @Test
    fun sicil_bastaki_sifirlar() {
        assertEquals("9459", FmKurallari.sicilNormal("00009459"))
        assertEquals("9459", FmKurallari.sicilNormal(" 9459 "))
        assertEquals("0", FmKurallari.sicilNormal("0000"))
        assertEquals("0A12", FmKurallari.sicilNormal("0A12")) // rakam dışı sicil olduğu gibi
    }

    @Test
    fun aciklama_tek_satir() {
        assertEquals("Arıza müdahalesi yapıldı", FmKurallari.tekSatir("  Arıza\r\nmüdahalesi \n\n yapıldı\n"))
    }

    @Test
    fun cakisma_kontrolu() {
        val mevcut = listOf(
            kayit(id = "a", bas = "16:30", bit = "20:00"),
            kayit(id = "b", bas = "22:00", bit = "02:00"), // gece yarısını geçen
            kayit(id = "c", sicil = "9999", bas = "16:30", bit = "20:00"), // başka personel
            kayit(id = "d", bas = "10:00", bit = "12:00", silindi = true), // silinmiş
        )
        assertEquals(listOf("a"), FmKurallari.cakisanlar(kayit(id = "y", bas = "19:00", bit = "21:00"), mevcut).map { it.id })
        assertTrue(FmKurallari.cakisanlar(kayit(id = "y", bas = "20:00", bit = "22:00"), mevcut).isEmpty()) // uç uca
        assertTrue(FmKurallari.cakisanlar(kayit(id = "y", bas = "10:00", bit = "12:00"), mevcut).isEmpty())
        // Ertesi gün 01:00-03:00, önceki günün 22:00-02:00 kaydıyla kesişir.
        val ertesi = kayit(id = "y", tarih = "2026-12-12", bas = "01:00", bit = "03:00")
        assertEquals(listOf("b"), FmKurallari.cakisanlar(ertesi, mevcut).map { it.id })
        // Aynı id (düzenleme) kendisiyle çakışmaz; sicil sıfırları önemsiz.
        assertTrue(FmKurallari.cakisanlar(kayit(id = "a", bas = "17:00", bit = "18:00"), mevcut).isEmpty())
        assertEquals(1, FmKurallari.cakisanlar(kayit(id = "y", sicil = "009459", bas = "17:00", bit = "18:00"), mevcut).size)
    }

    @Test
    fun birlestir_yeni_dosya() {
        val s = FmKurallari.birlestir(null, "ali.veli", kayit())
        assertTrue(s.degisti)
        val kok = Json.parseToJsonElement(s.json).jsonObject
        assertEquals(1, kok["surum"]!!.jsonPrimitive.content.toInt())
        assertEquals("ali.veli", kok["kullanici"]!!.jsonPrimitive.content)
        val k = kok["kayitlar"]!!.jsonArray.single().jsonObject
        assertEquals("id-1", k["id"]!!.jsonPrimitive.content)
        assertEquals("16:30", k["baslangic"]!!.jsonPrimitive.content)
        assertEquals("false", k["ertesi_gun"]!!.jsonPrimitive.content)
        assertEquals("210", k["sure_dk"]!!.jsonPrimitive.content)
        assertEquals("false", k["silindi"]!!.jsonPrimitive.content)
    }

    @Test
    fun birlestir_gunceller_ve_bilinmeyen_alanlari_korur() {
        val mevcut = """
            {"surum": 1, "kullanici": "ali.veli", "ek_alan": "kalsin",
             "kayitlar": [
               {"id": "baska", "yerleske": "M7", "sicil": "1", "ad": "X", "tarih": "2026-12-01", "baslangic": "08:00",
                "bitis": "09:00", "ertesi_gun": false, "sure_dk": 60, "telafi_turu": "TOPLANTI", "aciklama": "a",
                "giren": "ali.veli", "giren_ad": "Ali Veli", "giris_zamani": "2026-12-01T09:00:00+03:00",
                "guncelleme_zamani": "2026-12-01T09:00:00+03:00", "guncelleyen": "ali.veli", "silindi": false},
               {"id": "id-1", "yerleske": "M2", "sicil": "9459", "ad": "İLKER ÖRNEK", "tarih": "2026-12-11",
                "baslangic": "16:30", "bitis": "19:00", "ertesi_gun": false, "sure_dk": 150, "telafi_turu": "ACİL DURUM NÖBETİ",
                "aciklama": "eski", "giren": "ali.veli", "giren_ad": "Ali Veli", "giris_zamani": "2026-12-11T20:15:03+03:00",
                "guncelleme_zamani": "2026-12-11T20:15:03+03:00", "guncelleyen": "ali.veli", "silindi": false, "pc_notu": "x"}
             ]}
        """.trimIndent()
        val yeni = kayit(guncelleme = "2026-12-12T08:00:00+03:00", aciklama = "yeni açıklama")
        val s = FmKurallari.birlestir(mevcut, "ali.veli", yeni)
        assertTrue(s.degisti)
        val kok = Json.parseToJsonElement(s.json).jsonObject
        assertEquals("kalsin", kok["ek_alan"]!!.jsonPrimitive.content)
        val dizi = kok["kayitlar"] as JsonArray
        assertEquals(2, dizi.size)
        val k = dizi.map { it as JsonObject }.first { (it["id"] as JsonPrimitive).content == "id-1" }
        assertEquals("yeni açıklama", k["aciklama"]!!.jsonPrimitive.content)
        assertEquals("20:00", k["bitis"]!!.jsonPrimitive.content)
        assertEquals("x", k["pc_notu"]!!.jsonPrimitive.content)
        assertEquals(2, FmKurallari.kayitlariOku(s.json).size)
    }

    @Test
    fun birlestir_uzak_kopya_daha_yeniyse_dokunmaz() {
        val uzak = FmKurallari.birlestir(null, "ali.veli", kayit(guncelleme = "2026-12-12T10:00:00+03:00")).json
        val s = FmKurallari.birlestir(uzak, "ali.veli", kayit(guncelleme = "2026-12-12T09:00:00+03:00", aciklama = "eski düzenleme"))
        assertFalse(s.degisti)
        // Aynı içerik tekrar gönderilirse de yazma gerekmez.
        assertFalse(FmKurallari.birlestir(uzak, "ali.veli", kayit(guncelleme = "2026-12-12T10:00:00+03:00")).degisti)
    }

    @Test
    fun csv_bicimi() {
        val kayitlar = listOf(
            kayit(id = "b", sicil = "00009459", tarih = "2026-12-11", bas = "22:00", bit = "02:00", aciklama = "gece;\r\n\"acil\""),
            kayit(id = "a", sicil = "100", tarih = "2026-12-11", bas = "16:30", bit = "20:00"),
            kayit(id = "s", silindi = true),
        )
        val csv = FmKurallari.csvOlustur(kayitlar)
        assertTrue(csv.startsWith("﻿"))
        val satirlar = csv.removePrefix("﻿").split("\r\n").filter { it.isNotEmpty() }
        assertEquals(3, satirlar.size) // başlık + 2 (silinen hariç)
        assertEquals(
            "Kayit_ID;Yerleske;Sicil_No;Ad_Soyad;Tarih;FM_Baslangic;FM_Bitis;Ertesi_Gun;Sure_Saat;FM_Telafi_Turu;Aciklama;Giren_Kullanici;Giren_Ad;Giris_Zamani;Durum",
            satirlar[0],
        )
        // Sıralama: tarih, sicil (sayısal): 100 < 9459
        assertEquals(
            "a;M2;100;İLKER ÖRNEK;11.12.2026;16:30;20:00;H;3,50;ACİL DURUM NÖBETİ;Arıza müdahalesi;ali.veli;Ali Veli;11.12.2026 20:15;AKTIF",
            satirlar[1],
        )
        assertEquals(
            "b;M2;9459;İLKER ÖRNEK;11.12.2026;22:00;02:00;E;4,00;ACİL DURUM NÖBETİ;\"gece; \"\"acil\"\"\";ali.veli;Ali Veli;11.12.2026 20:15;AKTIF",
            satirlar[2],
        )
        val hepsi = FmKurallari.csvOlustur(kayitlar, silinenlerDahil = true)
        assertTrue(hepsi.contains(";SILINDI\r\n"))
    }

    @Test
    fun csv_dosya_adi() {
        assertEquals("FM-APP_2026-12_2026-12-11.csv", FmKurallari.csvDosyaAdi("2026-12", LocalDate.of(2026, 12, 11)))
    }

    @Test
    fun kayit_yolu() {
        assertEquals("kayitlar/2026-12/ali.veli.json", FmKurallari.kayitYolu(kayit()))
    }
}
