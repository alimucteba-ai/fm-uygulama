package tr.fmmesai.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import tr.fmmesai.app.kripto.ErisimBilgisi
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.GeciciSifre
import tr.fmmesai.app.kripto.KriptoHataTuru
import tr.fmmesai.app.kripto.KriptoHatasi
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.veri.AyarKurallari
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime

/** v2: geçici kayıt (biber), meta, kalıcı kayıt, PC test vektörü (test-vektor-v2.json). */
class KriptoV2Test {

    private val biber = "VEVTVC1CSUJFUi1zYWh0ZS1kZWdlci0zMi1iYXl0ISE=" // yalnızca test; gerçek biber değil
    private val simdi: OffsetDateTime = OffsetDateTime.parse("2026-12-11T12:00:00+03:00")
    private val k = ByteArray(32) { (it * 7 + 3).toByte() }
    private val iter = 1000

    private fun erisimJson(): String {
        val duz = """{"token":"github_pat_TEST","veri_repo":"ornek/fm-veri","ayar_repo":"ornek/fm-ayar"}"""
        val (iv, ct) = FmKripto.sifrele(k, duz)
        return """{"surum":1,"iv":"$iv","ct":"$ct"}"""
    }

    private fun kullanicilarJson(vararg kayitlar: tr.fmmesai.app.kripto.KullaniciKaydi): String {
        var json: String? = null
        for (kk in kayitlar) json = AyarKurallari.kullaniciDegistir(json, kk.h, kk)
        return json ?: """{"surum":2,"kullanicilar":[]}"""
    }

    @Test
    fun gecici_anahtar_turetme_python_ile_ayni() {
        // Python: hashlib.pbkdf2_hmac('sha256', ('fm-gecici:' + biber + ':9459').encode(), bytes(range(16)), 1000, 32)
        // Parola malzemesi girilen geçici şifredir (trim); şimdilik geçici şifre = sicil.
        val a = FmKripto.geciciAnahtar(biber, " 9459 ", ByteArray(16) { it.toByte() }, 1000)
        assertEquals("6d4a1e535e7bc8693fb360ea44fa53bda699de1c9774db93dc81f1af77708342", FmKripto.hex(a))
    }

    @Test
    fun gecici_anahtar_biber_olmadan_reddedilir() {
        try {
            FmKripto.geciciAnahtar("", "9459", ByteArray(16), 1000)
            fail("Biber olmadan geçici anahtar türetildi")
        } catch (e: KriptoHatasi) {
            assertEquals(KriptoHataTuru.BIBER_YOK, e.tur)
        }
    }

    @Test
    fun gecici_kayit_ile_giris_ve_yeni_sifre() {
        val meta = KullaniciMeta("9459", "İLKER ÖRNEK", "yonetici")
        val gecici = FmKripto.geciciKayit("9459", GeciciSifre.uret("9459"), k, meta, biber, simdi, iter)
        assertTrue(gecici.gecici)
        assertEquals("2026-12-18T12:00:00+03:00", gecici.sonGecerlilik)
        assertEquals(FmKripto.kullaniciHash("9459"), gecici.h)

        val kj = kullanicilarJson(gecici)
        val c = FmKripto.girisCoz(kj, erisimJson(), "9459", "9459", biber, simdi)
        assertTrue(c.gecici)
        assertEquals("9459", c.kullanici)
        assertEquals("İLKER ÖRNEK", c.ad)
        assertEquals("yonetici", c.rol)
        assertArrayEquals(k, c.anahtar)
        assertEquals("ornek/fm-ayar", c.erisim.ayarRepo)

        // Geçici kayıtta yanlış şifre çözümde reddedilir (ön kontrol yok).
        hataBekle(KriptoHataTuru.HATALI_SIFRE) { FmKripto.girisCoz(kj, erisimJson(), "9459", " ", biber, simdi) }
        hataBekle(KriptoHataTuru.HATALI_SIFRE) { FmKripto.girisCoz(kj, erisimJson(), "9459", "Baska123", biber, simdi) }
        // Yanlış biberle çözülemez.
        hataBekle(KriptoHataTuru.HATALI_SIFRE) { FmKripto.girisCoz(kj, erisimJson(), "9459", "9459", "YANLIS", simdi) }
        // 7 gün sonra süresi dolar.
        hataBekle(KriptoHataTuru.SURESI_DOLDU) {
            FmKripto.girisCoz(kj, erisimJson(), "9459", "9459", biber, simdi.plusDays(7).plusSeconds(1))
        }

        // Yeni şifre belirlenir: kalıcı kayıt, meta korunur.
        val kalici = FmKripto.kaliciKayit(gecici, "9459", k, "Yeni2026sifre", simdi, iter)
        assertFalse(kalici.gecici)
        assertNull(kalici.sonGecerlilik)
        assertEquals(gecici.meta, kalici.meta)
        assertEquals(gecici.metaIv, kalici.metaIv)
        val kj2 = AyarKurallari.kullaniciDegistir(kj, kalici.h, kalici)
        val c2 = FmKripto.girisCoz(kj2, erisimJson(), "9459", "Yeni2026sifre", "", simdi.plusDays(30))
        assertFalse(c2.gecici)
        assertEquals("yonetici", c2.rol)
        assertArrayEquals(k, c2.anahtar)
        hataBekle(KriptoHataTuru.HATALI_SIFRE) { FmKripto.girisCoz(kj2, erisimJson(), "9459", "9459", biber, simdi) }

        // Yazılan kayıtta son_gecerlilik açıkça null, meta alanları var.
        val o = Json.parseToJsonElement(kj2).jsonObject
        assertEquals(2, (o["surum"] as JsonPrimitive).intOrNull)
        val kayit = (o["kullanicilar"] as JsonArray).single().jsonObject
        assertEquals(JsonPrimitive(false), kayit["gecici"])
        assertTrue(kayit.containsKey("son_gecerlilik"))
        assertNotNull(kayit["meta"])
    }

    @Test
    fun gecici_sifre_sicilden_farkli_olabilir() {
        // Karar değişip geçici şifre rastgele kod olursa yalnızca GeciciSifre.uret() değişir; doğrulama aynı kalır.
        assertEquals("9459", GeciciSifre.uret(" 9459 "))
        assertEquals("9459", GeciciSifre.uret("009459"))
        assertEquals("0", GeciciSifre.uret("000"))
        val kod = "Ab3xK9pQ2z"
        val g = FmKripto.geciciKayit("9459", kod, k, KullaniciMeta("9459", "İLKER ÖRNEK", "personel"), biber, simdi, iter)
        val kj = kullanicilarJson(g)
        val c = FmKripto.girisCoz(kj, erisimJson(), "9459", " $kod ", biber, simdi)
        assertTrue(c.gecici)
        assertEquals("personel", c.rol)
        hataBekle(KriptoHataTuru.HATALI_SIFRE) { FmKripto.girisCoz(kj, erisimJson(), "9459", "9459", biber, simdi) }
        hataBekle(KriptoHataTuru.HATALI_SIFRE) { FmKripto.girisCoz(kj, erisimJson(), "9459", kod.lowercase(), biber, simdi) }
    }

    @Test
    fun meta_rol_degisikligi_ve_anahtar_kontrolu() {
        val gecici = FmKripto.geciciKayit("9460", "9460", k, KullaniciMeta("9460", "AYŞE DENEME", "personel"), biber, simdi, iter)
        assertEquals("personel", FmKripto.metaCoz(gecici, k)!!.rol)
        val (iv, ct) = FmKripto.metaSifrele(k, KullaniciMeta("9460", "AYŞE DENEME", "yonetici"))
        val yeni = gecici.copy(metaIv = iv, meta = ct)
        assertEquals("yonetici", FmKripto.metaCoz(yeni, k)!!.rol)
        // Başka K ile meta çözülemez (anahtar yenilendi → oturum kapanır).
        try {
            FmKripto.metaCoz(yeni, ByteArray(32))
            fail("Yanlış K ile meta çözüldü")
        } catch (e: KriptoHatasi) {
            assertEquals(KriptoHataTuru.ANAHTAR, e.tur)
        }
        // v1 kaydı: meta yok → null.
        assertNull(FmKripto.metaCoz(gecici.copy(metaIv = null, meta = null), k))
    }

    @Test
    fun erisim_ayar_repo_alani_istege_bagli() {
        val (iv, ct) = FmKripto.sifrele(k, """{"token":"t","veri_repo":"a/fm-veri"}""")
        val e: ErisimBilgisi = FmKripto.erisimCoz(FmKripto.erisimDosyasiOku("""{"surum":1,"iv":"$iv","ct":"$ct"}"""), k)
        assertNull(e.ayarRepo)
        assertEquals("a/fm-veri", e.veriRepo)
    }

    private fun hataBekle(tur: KriptoHataTuru, blok: () -> Unit) {
        try {
            blok()
            fail("Hata bekleniyordu: $tur")
        } catch (e: KriptoHatasi) {
            assertEquals(tur, e.tur)
        }
    }

    /**
     * PC script'inin ürettiği test-vektor-v2.json (yoksa atlanır). Biçim:
     * {"biber","simdi","kullanicilar","erisim","erisim_beklenen":{token,veri_repo,ayar_repo},
     *  "gecici_anahtar":{kullanici,salt,iter,anahtar_hex},
     *  "durumlar":[{kullanici,sifre,sonuc: tamam|gecici|suresi_doldu|hatali_sifre, beklenen:{ad,rol}}]}
     */
    @Test
    fun pc_test_vektoru_v2() {
        val kaynak = javaClass.classLoader?.getResource("test-vektor-v2.json")
        assumeTrue("test-vektor-v2.json yok; test atlandı", kaynak != null)
        val kok = Json.parseToJsonElement(String(kaynak!!.readBytes(), StandardCharsets.UTF_8).removePrefix("﻿")).jsonObject

        fun metin(o: JsonObject?, ad: String): String = (o?.get(ad) as? JsonPrimitive)?.contentOrNull
            ?: throw AssertionError("test-vektor-v2.json: '$ad' alanı yok")
        fun icerik(e: JsonElement?): String {
            assertNotNull(e)
            return if (e is JsonPrimitive && e.isString) e.content else e.toString()
        }

        val vBiber = metin(kok, "biber")
        val vSimdi = OffsetDateTime.parse(metin(kok, "simdi"))
        val kj = icerik(kok["kullanicilar"])
        val ej = icerik(kok["erisim"])

        (kok["gecici_anahtar"] as? JsonObject)?.let { g ->
            val geciciSifre = (g["gecici_sifre"] as? JsonPrimitive)?.contentOrNull ?: metin(g, "kullanici")
            (g["parola"] as? JsonPrimitive)?.contentOrNull?.let {
                assertEquals("fm-gecici:$vBiber:${geciciSifre.trim()}", it)
            }
            val a = FmKripto.geciciAnahtar(
                vBiber, geciciSifre, FmKripto.b64Coz(metin(g, "salt")),
                (g["iter"] as JsonPrimitive).intOrNull ?: FmKripto.ITERASYON,
            )
            assertEquals(metin(g, "anahtar_hex").lowercase(), FmKripto.hex(a))
        }

        val eb = kok["erisim_beklenen"] as? JsonObject
        val durumlar = kok["durumlar"] as? JsonArray ?: throw AssertionError("test-vektor-v2.json: 'durumlar' yok")
        assertTrue(durumlar.isNotEmpty())
        for (d in durumlar.map { it.jsonObject }) {
            val kullanici = metin(d, "kullanici")
            val sifre = metin(d, "sifre")
            val sonuc = metin(d, "sonuc")
            val etiket = "$kullanici/$sonuc"
            when (sonuc) {
                "tamam", "gecici" -> {
                    val c = FmKripto.girisCoz(kj, ej, kullanici, sifre, vBiber, vSimdi)
                    assertEquals(etiket, sonuc == "gecici", c.gecici)
                    val b = d["beklenen"] as? JsonObject
                    if (b != null) {
                        assertEquals(etiket, metin(b, "ad"), c.ad)
                        assertEquals(etiket, metin(b, "rol"), c.rol)
                        (b["gecici"] as? JsonPrimitive)?.booleanOrNull?.let { assertEquals(etiket, it, c.gecici) }
                    }
                    if (eb != null) {
                        assertEquals(etiket, metin(eb, "token"), c.erisim.token)
                        assertEquals(etiket, metin(eb, "veri_repo"), c.erisim.veriRepo)
                        (eb["ayar_repo"] as? JsonPrimitive)?.contentOrNull?.let { assertEquals(etiket, it, c.erisim.ayarRepo) }
                    }
                }
                "suresi_doldu" -> beklenenHata(etiket, KriptoHataTuru.SURESI_DOLDU) {
                    FmKripto.girisCoz(kj, ej, kullanici, sifre, vBiber, vSimdi)
                }
                "hatali_sifre" -> beklenenHata(etiket, KriptoHataTuru.HATALI_SIFRE) {
                    FmKripto.girisCoz(kj, ej, kullanici, sifre, vBiber, vSimdi)
                }
                else -> throw AssertionError("Bilinmeyen sonuç: $sonuc")
            }
        }
    }

    private fun beklenenHata(etiket: String, tur: KriptoHataTuru, blok: () -> Unit) {
        try {
            blok()
            fail("$etiket: hata bekleniyordu ($tur)")
        } catch (e: KriptoHatasi) {
            assertEquals(etiket, tur, e.tur)
        }
    }
}
