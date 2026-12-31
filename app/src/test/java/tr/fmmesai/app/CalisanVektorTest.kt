package tr.fmmesai.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.HesapErisimi
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.KisiselErisim
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.KisiselKurallari
import tr.fmmesai.app.veri.PersonelDosyasi
import tr.fmmesai.app.veri.ProfilDosyasi
import tr.fmmesai.app.veri.YilDosyasi
import tr.fmmesai.app.veri.fmJson
import java.time.OffsetDateTime

/** PC script'inin (fm_hesap.py) ürettiği uydurma vektör: iki taraf aynı biçimi üretip açmalı (TASARIM §12.3-12.5). */
class CalisanVektorTest {
    private val v = Json.parseToJsonElement(javaClass.getResource("/test-vektor-calisan.json")!!.readText()).jsonObject
    private fun JsonObject.m(ad: String) = getValue(ad).jsonPrimitive.content
    private val biber = v.m("biber")
    private val k = FmKripto.b64Coz(v.m("K"))
    private val simdi: OffsetDateTime = OffsetDateTime.parse(v.m("simdi"))
    private val dosya = HesapKripto.oku(v.m("hesaplar_json"))

    @Test
    fun `hesaplar acilir`() {
        val beklenenler = v.getValue("hesaplar").jsonArray.map { it.jsonObject }
        assertEquals(2, beklenenler.size)
        for (b in beklenenler) {
            assertEquals(b.m("h"), HesapKripto.hesapHash(biber, b.m("kullanici")))
            val kayit = HesapKripto.bul(dosya, b.m("h"))!!
            assertEquals(b.m("gecici").toBoolean(), kayit.gecici)
            val c = HesapKripto.coz(kayit, b.m("sifre"), biber, simdi)
            assertEquals(b.m("kullanici"), c.kullanici)
            assertEquals(b.m("Kp"), FmKripto.b64(c.kp))
            assertEquals(HesapKripto.json.decodeFromJsonElement(HesapErisimi.serializer(), b.getValue("erisim")), c.erisim)
            assertEquals(HesapKripto.json.decodeFromJsonElement(HesapMeta.serializer(), b.getValue("meta")), HesapKripto.metaCoz(kayit, k))
        }
        for (o in v.getValue("h_ornekleri").jsonArray.map { it.jsonObject }) assertEquals(o.m("h"), HesapKripto.hesapHash(biber, o.m("kullanici")))
        for (o in v.getValue("sorumlu_ornekleri").jsonArray.map { it.jsonObject }) assertEquals(o.m("id"), HesapKripto.sorumluKimligi(k, o.m("kullanici")))
    }

    @Test
    fun `erisim kisisel alani okunur`() {
        val e = FmKripto.erisimCoz(FmKripto.erisimDosyasiOku(v.getValue("erisim_enc").toString()), k)
        val b = v.getValue("erisim_beklenen").jsonObject
        assertEquals(b.m("token"), e.token)
        assertEquals(HesapKripto.json.decodeFromJsonElement(KisiselErisim.serializer(), b.getValue("kisisel")), e.kisisel)
    }

    @Test
    fun `kisisel dosyalar acilir ve uygulama ayni icerigi uretir`() {
        val fmVeri = v.getValue("fm_veri").jsonObject
        val personel = fmJson.decodeFromJsonElement(PersonelDosyasi.serializer(), fmVeri.getValue("personel.json")).personel
        val kayitlar = fmVeri.filterKeys { it.startsWith("kayitlar/") }.values.flatMap { FmKurallari.kayitlariOku(it.toString()) }
        val girebilenler = FmKripto.kullanicilarOku(v.m("kullanicilar_json")).kullanicilar.filter { !it.gecici }.mapNotNull { FmKripto.metaCoz(it, k) }
        val dosyalar = v.getValue("dosyalar").jsonArray.map { it.jsonObject }
        assertEquals(2, dosyalar.size)
        for (d in dosyalar) {
            val kp = FmKripto.b64Coz(d.m("Kp"))
            val yol = d.m("yol")
            val duz = HesapKripto.zarfAc(kp, yol, d.m("zarf"))!!
            assertEquals(0, duz.toByteArray().size % 2048)
            assertEquals(sirasiz(d.getValue("beklenen")), sirasiz(Json.parseToJsonElement(duz)))
            assertNull(HesapKripto.zarfAc(kp, "$yol.x", d.m("zarf")))
            val meta = dosya.hesaplar.mapNotNull { HesapKripto.metaCoz(it, k) }.first { it.kullanici == d.m("kullanici") }
            if (yol.endsWith("profil.json")) {
                val beklenen = KisiselKurallari.profilOku(kp, yol, d.m("zarf"))!!
                val benim = KisiselKurallari.profil(meta, girebilenler, personel, k, beklenen.guncelleme)
                assertTrue(beklenen.sorumlular.isNotEmpty())
                assertEquals(beklenen, benim)
                assertEquals(sirasiz(d.getValue("beklenen")), sirasiz(HesapKripto.json.encodeToJsonElement(ProfilDosyasi.serializer(), benim)))
            } else {
                val beklenen = KisiselKurallari.yilOku(kp, yol, d.m("zarf"))!!
                val benim = KisiselKurallari.yilDosyasi(meta.kullanici, beklenen.yil, kayitlar, beklenen.guncelleme)
                assertEquals(beklenen, benim)
                assertEquals(sirasiz(d.getValue("beklenen")), sirasiz(HesapKripto.json.encodeToJsonElement(YilDosyasi.serializer(), benim)))
                // PC'nin yazdığını uygulama değişmiş saymaz (iki taraf birbirini sürekli yeniden yazmasın)
                val profil = dosyalar.first { it.m("yol").endsWith("profil.json") }
                if (profil.m("kullanici") == meta.kullanici) {
                    val p = KisiselKurallari.profil(meta, girebilenler, personel, k, "başka zaman")
                    val zarflar = dosyalar.associate { it.m("yol") to it.m("zarf") }
                    assertEquals(emptyMap<String, String>(), KisiselKurallari.farklar(kp, p, meta.pid, listOf(benim.copy(guncelleme = "başka")), zarflar::get))
                }
            }
        }
        assertNotNull(dosyalar.firstOrNull { it.m("yol").endsWith("profil.json") })
    }

    /** Alan sırasından bağımsız karşılaştırma. */
    private fun sirasiz(e: JsonElement): Any? = when (e) {
        is JsonObject -> e.mapValues { sirasiz(it.value) }
        is JsonArray -> e.map { sirasiz(it) }
        is JsonPrimitive -> e.content
    }
}
