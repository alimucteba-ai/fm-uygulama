package tr.fmmesai.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.KuyrukOgesi
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.YerleskeKurallari
import tr.fmmesai.app.veri.YerleskeKurallari.Kaynak

/** TASARIM §9.2 yerleşke yetkisi. Örnek ad/siciller sahtedir. */
class YerleskeKurallariTest {

    private val personel = listOf(
        Personel(sicil = "00009459", ad = "İLKER ÖRNEK", yerleske = "M2", aktif = true),
        Personel(sicil = "9460", ad = "SELİN DENEME", yerleske = "m7", aktif = false), // pasif de sayılır
        Personel(sicil = "9461", ad = "AYŞE TEST", yerleske = "M7", aktif = false),
        Personel(sicil = "9461", ad = "AYŞE TEST", yerleske = "M2", aktif = true), // aktif kayıt öncelikli
    )

    @Test
    fun kaynak_onceligi_meta_sonra_liste() {
        assertEquals(YerleskeKurallari.Bilgi("M7", Kaynak.ATANMIS), YerleskeKurallari.kullaniciYerleskesi(" m7 ", "9459", personel))
        assertEquals(YerleskeKurallari.Bilgi("M2", Kaynak.LISTEDEN), YerleskeKurallari.kullaniciYerleskesi(null, "9459", personel))
        assertEquals(YerleskeKurallari.Bilgi("M7", Kaynak.LISTEDEN), YerleskeKurallari.kullaniciYerleskesi("", "9460", personel))
        assertEquals("M2", YerleskeKurallari.kullaniciYerleskesi(null, "9461", personel).yerleske)
        val yok = YerleskeKurallari.kullaniciYerleskesi(null, "9999", personel)
        assertNull(yok.yerleske)
        assertEquals(Kaynak.TANIMSIZ, yok.kaynak)
        assertEquals(Kaynak.TANIMSIZ, YerleskeKurallari.kullaniciYerleskesi(null, "9459", emptyList()).kaynak)
    }

    @Test
    fun yetki_ve_izinli_yerleskeler() {
        // Yönetici: M2 ve M7 serbest (yerleşkesi olsa da olmasa da).
        assertEquals(listOf("M2", "M7"), YerleskeKurallari.izinliYerleskeler("yonetici", null))
        assertTrue(YerleskeKurallari.yerleskeYetkiliMi("yonetici", "M2", "M7"))
        assertTrue(YerleskeKurallari.yerleskeYetkiliMi("yonetici", null, "M2"))
        // Personel: yalnız kendi yerleşkesi.
        assertEquals(listOf("M2"), YerleskeKurallari.izinliYerleskeler("personel", "m2"))
        assertTrue(YerleskeKurallari.yerleskeYetkiliMi("personel", "M2", " m2"))
        assertFalse(YerleskeKurallari.yerleskeYetkiliMi("personel", "M2", "M7"))
        // Tanımsız personel: FM kapalı.
        assertTrue(YerleskeKurallari.izinliYerleskeler("personel", null).isEmpty())
        assertFalse(YerleskeKurallari.yerleskeYetkiliMi("personel", null, "M2"))
    }

    private fun oge(id: String, yerleske: String) = KuyrukOgesi(
        islem = "ekle",
        yapan = "9459",
        kayit = Kayit(
            id = id, yerleske = yerleske, sicil = "9460", ad = "SELİN DENEME", tarih = "2026-12-11",
            baslangic = "16:30", bitis = "20:00", ertesiGun = false, sureDk = 210, telafiTuru = "TOPLANTI",
            aciklama = "a", giren = "9459", girenAd = "İLKER ÖRNEK", girisZamani = "2026-12-11T20:00:00+03:00",
            guncellemeZamani = "2026-12-11T20:00:00+03:00", guncelleyen = "9459",
        ),
    )

    @Test
    fun kuyruk_yetkisizleri_ayirir_silmez() {
        val kuyruk = listOf(oge("a", "M2"), oge("b", "M7"), oge("c", "M2"))
        val (gonder, yetkisiz) = YerleskeKurallari.kuyrukAyir(kuyruk) {
            YerleskeKurallari.yerleskeYetkiliMi("personel", "M2", it.kayit.yerleske)
        }
        assertEquals(listOf("a", "c"), gonder.map { it.kayit.id })
        assertEquals(listOf("b"), yetkisiz.map { it.kayit.id })
        assertEquals(3, gonder.size + yetkisiz.size)
    }

    /** §11.1: amir kendi kaydını düzeltir / siler; başkasınınkini ve başka hattınkini değiştiremez. */
    @Test
    fun kayit_sahipligi_kaydetme_katmaninda() {
        fun hata(rol: String, hat: String?, kullanici: String, k: Kayit) =
            YerleskeKurallari.kayitYetkiHatasi(rol, hat, kullanici, k)
        val kendi = oge("a", "M2").kayit // giren 9459
        assertNull(hata("personel", "M2", "9459", kendi))
        assertNull(hata("personel", "M2", "9459", kendi.copy(baslangic = "17:00", guncelleyen = "9459")))
        assertNull(hata("personel", "M2", "9459", kendi.copy(silindi = true)))
        val baskasi = kendi.copy(giren = "9460")
        assertEquals(YerleskeKurallari.BASKASININ_KAYDI, hata("personel", "M2", "9459", baskasi))
        assertEquals(YerleskeKurallari.BASKASININ_KAYDI, hata("personel", "M2", "9459", baskasi.copy(silindi = true)))
        assertEquals(YerleskeKurallari.YETKI_YOK, hata("personel", "M2", "9459", kendi.copy(yerleske = "M7")))
        assertEquals(YerleskeKurallari.YETKI_YOK, hata("personel", null, "9459", kendi))
        // Yönetici herkesin kaydını iki hatta da değiştirir.
        assertNull(hata("yonetici", null, "9461", baskasi.copy(yerleske = "M7")))
    }

    @Test
    fun kuyrukta_baskasinin_kaydi_gonderilmez_ama_silinmez() {
        val yabanci = oge("b", "M2").let { it.copy(islem = "guncelle", kayit = it.kayit.copy(giren = "9460")) }
        val (gonder, yetkisiz) = YerleskeKurallari.kuyrukAyir(listOf(oge("a", "M2"), yabanci)) {
            YerleskeKurallari.kayitYetkiHatasi("personel", "M2", "9459", it.kayit) == null
        }
        assertEquals(listOf("a"), gonder.map { it.kayit.id })
        assertEquals(listOf("b"), yetkisiz.map { it.kayit.id })
    }

    @Test
    fun meta_yerleske_istege_bagli() {
        val k = ByteArray(32) { it.toByte() }
        // Atanmamışsa "yerleske" alanı yazılmaz (eski PC script'iyle uyumlu).
        val duz = Json.parseToJsonElement(FmKripto.metaMetni(KullaniciMeta("9459", "İLKER ÖRNEK", "personel"))).jsonObject
        assertFalse(duz.containsKey("yerleske"))
        val atanmis = Json.parseToJsonElement(FmKripto.metaMetni(KullaniciMeta("9459", "İLKER ÖRNEK", "personel", "M7"))).jsonObject
        assertTrue(atanmis.containsKey("yerleske"))
        // Şifreleme gidiş-dönüş.
        val (iv, ct) = FmKripto.metaSifrele(k, KullaniciMeta("9459", "İLKER ÖRNEK", "personel", "M7"))
        val kayit = tr.fmmesai.app.kripto.KullaniciKaydi(h = "x", salt = "", iv = "", ct = "", metaIv = iv, meta = ct)
        assertEquals("M7", FmKripto.metaCoz(kayit, k)!!.yerleske)
        val (iv2, ct2) = FmKripto.metaSifrele(k, KullaniciMeta("9459", "İLKER ÖRNEK", "personel"))
        assertNull(FmKripto.metaCoz(kayit.copy(metaIv = iv2, meta = ct2), k)!!.yerleske)
    }
}
