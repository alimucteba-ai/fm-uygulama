package tr.fmmesai.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.KullaniciKaydi
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.veri.AyarKurallari
import tr.fmmesai.app.veri.AyarKurallari.KullaniciDurumu
import java.time.OffsetDateTime

class AyarKurallariTest {

    private val simdi: OffsetDateTime = OffsetDateTime.parse("2026-12-11T12:00:00+03:00")
    private val k = ByteArray(32) { it.toByte() }
    private val biber = "VEVTVC1CSUJFUi1zYWh0ZS1kZWdlci0zMi1iYXl0ISE="

    private fun kayit(h: String, ek: String = "x") = KullaniciKaydi(h = h, salt = "s", iter = 1, iv = "i", ct = ek)

    private fun hler(json: String): List<String> =
        (Json.parseToJsonElement(json).jsonObject["kullanicilar"] as JsonArray).map {
            (it.jsonObject["h"] as JsonPrimitive).content
        }

    @Test
    fun yalnizca_h_kaydi_degisir_digerleri_ve_bilinmeyen_alanlar_korunur() {
        val mevcut = """
            {"surum": 1, "not": "kalsin", "kullanicilar": [
              {"h": "cc", "salt": "s", "iter": 1, "iv": "i", "ct": "eski-cc", "pc_alani": 5},
              {"h": "aa", "salt": "s", "iter": 1, "iv": "i", "ct": "eski-aa"}
            ]}
        """.trimIndent()
        val json = AyarKurallari.kullaniciDegistir(mevcut, "cc", kayit("cc", "yeni-cc"))
        val o = Json.parseToJsonElement(json).jsonObject
        assertEquals(2, (o["surum"] as JsonPrimitive).content.toInt())
        assertEquals("kalsin", (o["not"] as JsonPrimitive).content)
        assertEquals(listOf("aa", "cc"), hler(json)) // h'ye göre sıralı
        val dizi = (o["kullanicilar"] as JsonArray).map { it.jsonObject }
        val cc = dizi.first { (it["h"] as JsonPrimitive).content == "cc" }
        assertEquals("yeni-cc", (cc["ct"] as JsonPrimitive).content)
        assertEquals("5", (cc["pc_alani"] as JsonPrimitive).content)
        val aa = dizi.first { (it["h"] as JsonPrimitive).content == "aa" }
        assertEquals("eski-aa", (aa["ct"] as JsonPrimitive).content)
        // v1 kaydında meta yok → null meta alanları yazılmaz, son_gecerlilik yazılır.
        assertFalse(cc.containsKey("meta"))
        assertFalse(cc.containsKey("meta_iv"))
        assertTrue(cc.containsKey("son_gecerlilik"))
    }

    @Test
    fun ekleme_ve_silme() {
        val bos = AyarKurallari.kullaniciDegistir(null, "bb", kayit("bb"))
        assertEquals(listOf("bb"), hler(bos))
        val iki = AyarKurallari.kullaniciDegistir(bos, "aa", kayit("aa"))
        assertEquals(listOf("aa", "bb"), hler(iki))
        val tek = AyarKurallari.kullaniciDegistir(iki, "bb", null)
        assertEquals(listOf("aa"), hler(tek))
        // Olmayan kaydı silmek değişiklik yapmaz.
        assertEquals(listOf("aa"), hler(AyarKurallari.kullaniciDegistir(tek, "zz", null)))
    }

    @Test
    fun sifre_kurali() {
        assertNotNull(AyarKurallari.sifreKuraliHatasi("Kisa1", "9459"))
        assertNotNull(AyarKurallari.sifreKuraliHatasi("sadeceharf", "9459"))
        assertNotNull(AyarKurallari.sifreKuraliHatasi("12345678", "9459"))
        assertNotNull(AyarKurallari.sifreKuraliHatasi("abc9459xyz", "9459"))
        assertNull(AyarKurallari.sifreKuraliHatasi("Gunes2026!", "9459"))
        assertNull(AyarKurallari.sifreKuraliHatasi("şifreĞ12", "9459"))
    }

    @Test
    fun kullanici_durumu_ve_satirlar() {
        val g = FmKripto.geciciKayit("9459", "9459", k, KullaniciMeta("9459", "İLKER ÖRNEK", "yonetici"), biber, simdi, 1000)
        assertEquals(KullaniciDurumu.ILK_GIRIS_BEKLENIYOR, AyarKurallari.kullaniciDurumu(g, simdi.plusDays(6)))
        assertEquals(KullaniciDurumu.SURESI_DOLDU, AyarKurallari.kullaniciDurumu(g, simdi.plusDays(8)))
        assertEquals(KullaniciDurumu.AKTIF, AyarKurallari.kullaniciDurumu(g.copy(gecici = false, sonGecerlilik = null), simdi))

        val v1 = kayit("ff")
        val satirlar = AyarKurallari.kullaniciSatirlari(listOf(v1, g), k, simdi)
        assertEquals("İLKER ÖRNEK", satirlar.first().meta?.ad) // meta'lı kayıtlar önce
        assertNull(satirlar.last().meta)
        assertTrue(satirlar.first().yonetici)
    }

    @Test
    fun yetki_korumalari() {
        val y1 = FmKripto.geciciKayit("1001", "1001", k, KullaniciMeta("1001", "YÖNETİCİ BİR", "yonetici"), biber, simdi, 1000)
        val y2 = FmKripto.geciciKayit("1002", "1002", k, KullaniciMeta("1002", "YÖNETİCİ İKİ", "yonetici"), biber, simdi, 1000)
        val p1 = FmKripto.geciciKayit("1003", "1003", k, KullaniciMeta("1003", "PERSONEL ÜÇ", "personel"), biber, simdi, 1000)
        val iki = AyarKurallari.kullaniciSatirlari(listOf(y1, y2, p1), k, simdi)
        // Kendini silemez, kendi rolünü düşüremez.
        assertNotNull(AyarKurallari.yetkiKorumasi(iki, y1.h, y1.h, null))
        assertNotNull(AyarKurallari.yetkiKorumasi(iki, y1.h, y1.h, "personel"))
        // Başka yöneticiyi silebilir / düşürebilir (iki yönetici var).
        assertNull(AyarKurallari.yetkiKorumasi(iki, y2.h, y1.h, null))
        assertNull(AyarKurallari.yetkiKorumasi(iki, y2.h, y1.h, "personel"))
        assertNull(AyarKurallari.yetkiKorumasi(iki, p1.h, y1.h, null))
        // Tek yönetici kaldığında onu düşürmek/silmek engellenir.
        val tek = AyarKurallari.kullaniciSatirlari(listOf(y1, p1), k, simdi)
        assertNotNull(AyarKurallari.yetkiKorumasi(tek, y1.h, p1.h, null))
        assertNotNull(AyarKurallari.yetkiKorumasi(tek, y1.h, p1.h, "personel"))
        // Personeli yönetici yapmak serbest.
        assertNull(AyarKurallari.yetkiKorumasi(tek, p1.h, y1.h, "yonetici"))
    }

    @Test
    fun surum_karsilastirma() {
        assertEquals(12, AyarKurallari.etiketNumarasi("v1.0.12"))
        assertNull(AyarKurallari.etiketNumarasi("son"))
        val a = AyarKurallari.guncellemeKarari(surumKodu = 5, enSon = 7, enAz = 0)
        assertFalse(a.zorunlu)
        assertEquals(7, a.yeniSurum)
        val b = AyarKurallari.guncellemeKarari(surumKodu = 5, enSon = 7, enAz = 6)
        assertTrue(b.zorunlu)
        val c = AyarKurallari.guncellemeKarari(surumKodu = 7, enSon = 7, enAz = 7)
        assertFalse(c.zorunlu)
        assertNull(c.yeniSurum)
        assertNull(AyarKurallari.guncellemeKarari(surumKodu = 7, enSon = null, enAz = 0).yeniSurum)
    }

    @Test
    fun sonra_ertelemesi_24_saat() {
        val t0 = 1_000_000L
        val gun = 24L * 60 * 60 * 1000
        assertTrue(AyarKurallari.ertelemeGecerli(7, t0, 7, t0 + gun - 1))
        assertFalse(AyarKurallari.ertelemeGecerli(7, t0, 7, t0 + gun))
        assertFalse(AyarKurallari.ertelemeGecerli(7, t0, 8, t0 + 10)) // daha yeni sürüm yine sorulur
    }
}
