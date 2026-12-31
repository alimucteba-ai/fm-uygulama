package tr.fmmesai.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.kripto.KullanicilarDosyasi
import tr.fmmesai.app.veri.AyarDeposu
import tr.fmmesai.app.veri.BaslangicSonucu
import tr.fmmesai.app.veri.CalisanDepo
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.GirisHatasi
import tr.fmmesai.app.veri.GirisSonucu
import tr.fmmesai.app.veri.GitHubIstemci
import tr.fmmesai.app.veri.HesapDeposu
import tr.fmmesai.app.veri.HttpHatasi
import tr.fmmesai.app.veri.IslemHatasi
import tr.fmmesai.app.veri.KaydetDurumu
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.KayitDeposu
import tr.fmmesai.app.veri.KisiselDepo
import tr.fmmesai.app.veri.KisiselKurallari
import tr.fmmesai.app.veri.KullaniciYonetimi
import tr.fmmesai.app.veri.OturumYoneticisi
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.PersonelDosyasi
import tr.fmmesai.app.veri.Talep
import tr.fmmesai.app.veri.TalepDosyasi
import tr.fmmesai.app.veri.TalepKurallari
import tr.fmmesai.app.veri.YerelDepo
import tr.fmmesai.app.veri.fmJson
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * Yarıda kalan işlemler, kaybolan yanıtlar, bozuk dosyalar ve yarışlar (TASARIM §12; bağımsız QA'nın yazdığı testler).
 * Bütün kişi, sicil ve anahtarlar uydurmadır.
 */
@Suppress("TestFunctionName", "ktlint")
class CalisanDayaniklilikTest {

    @get:Rule
    val klasor = TemporaryFolder()

    private val gh = SahteGitHub()
    private val biber = "sahte-biber"
    private val k = ByteArray(32) { (it + 7).toByte() }
    private var bugun: LocalDate = LocalDate.of(2026, 6, 15)

    private val yon = "90001"
    private val yon2 = "90005"
    private val amirS = "90002"
    private val amirB = "90004"
    private val kisi = "90011"
    private val baska = "90012"
    private val sifre = "Deneme123"

    /** İstek sahte GitHub'a varmadan önce; null dönerse istek normal işlenir. */
    @Volatile
    private var kanca: ((Interceptor.Chain) -> Response?)? = null

    private val istemci: OkHttpClient = gh.istemci.newBuilder().apply {
        interceptors().add(0, Interceptor { z -> kanca?.invoke(z) ?: z.proceed(z.request()) })
    }.build()

    private fun yanit(r: Request, kod: Int) = Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(kod).message("x")
        .body("{}".toResponseBody("application/json".toMediaType())).build()

    private fun Request.yolu() = method + " " + url.host + url.encodedPath

    /** Koşula uyan ilk istek sunucuda işlenir ama yanıtı kaybolur. */
    private fun yanitiKaybet(kosul: (String) -> Boolean) {
        kanca = { z ->
            if (kosul(z.request().yolu())) {
                kanca = null
                z.proceed(z.request()).close()
                throw IOException("yanıt kayboldu")
            } else null
        }
    }

    /** Koşula uyan istekler sunucuya hiç varmaz (kanca kaldırılana kadar). */
    private fun agiKes(kosul: (String) -> Boolean) {
        kanca = { z -> if (kosul(z.request().yolu())) throw IOException("ağ koptu") else null }
    }

    private inner class Cihaz {
        val dizin = klasor.newFolder()
        val yerel = YerelDepo(SahteContext(dizin))
        val kasa = BellekKasa()
        val github = GitHubIstemci(istemci)
        val ayar = AyarDeposu(github, yerel)
        val hesaplar = HesapDeposu(github, ayar)
        val oy = OturumYoneticisi(github, ayar, kasa, yerel, hesaplar, sahip = "s", biber = biber)
        val kayitlar = KayitDeposu(github, yerel) { oy.oturum }
        val kisisel = KisiselDepo(github, yerel, ayar, hesaplar, kayitlar, oy::ayarRepo, { oy.oturum }, { bugun })
        val calisan = CalisanDepo(github, yerel, { oy.oturum }, { bugun })
        val yonetim = KullaniciYonetimi(ayar, oy, hesaplar, kisisel)

        fun gir(sicil: String, s: String = sifre) = apply { runBlocking { assertTrue(oy.giris(sicil, s) is GirisSonucu.Tamam) } }
        fun ilkGiris(sicil: String) = apply {
            runBlocking { oy.yeniSifreBelirle((oy.giris(sicil, sicil) as GirisSonucu.SifreBelirle).cozum, sifre) }
        }
    }

    private fun depo(ad: String) = gh.depolar.getValue("s/$ad")

    @Before
    fun kur() {
        for ((ad, acik) in listOf("fm-ayar" to true, "fm-hesap" to true, "fm-veri" to false, "fm-kisisel" to false)) {
            gh.depolar["s/$ad"] = gh.Depo(acik).apply { yaz("README.md", "x") }
        }
        gh.yetkiler["ANA"] = setOf("s/fm-ayar", "s/fm-veri")
        gh.yetkiler["KIS"] = setOf("s/fm-hesap", "s/fm-kisisel")
        val l = listOf(
            KullaniciMeta(yon, "DENEME YÖNETİCİ", "yonetici", null),
            KullaniciMeta(yon2, "DENEME YÖNETİCİ İKİ", "yonetici", null),
            KullaniciMeta(amirS, "DENEME AMİR", "personel", "M2"),
            KullaniciMeta(amirB, "DENEME AMİR B", "personel", "M2"),
        ).map { m ->
            FmKripto.kaliciKayit(FmKripto.geciciKayit(m.kullanici, m.kullanici, k, m, biber, OffsetDateTime.now()), m.kullanici, k, sifre, OffsetDateTime.now())
        }
        depo("fm-ayar").yaz("kullanicilar.json", FmKripto.yazJson.encodeToString(KullanicilarDosyasi.serializer(), KullanicilarDosyasi(2, l)))
        val duz = buildJsonObject {
            put("token", "ANA"); put("veri_repo", "s/fm-veri"); put("ayar_repo", "s/fm-ayar")
            put("kisisel", buildJsonObject { put("token", "KIS"); put("kisisel_repo", "s/fm-kisisel"); put("hesap_repo", "s/fm-hesap") })
        }
        val (iv, ct) = FmKripto.sifrele(k, duz.toString())
        depo("fm-ayar").yaz("erisim.enc", buildJsonObject { put("surum", 1); put("iv", iv); put("ct", ct) }.toString())
        depo("fm-hesap").yaz("hesaplar.json", """{"surum":1,"hesaplar":[]}""")
        depo("fm-veri").yaz(
            "personel.json",
            fmJson.encodeToString(PersonelDosyasi.serializer(), PersonelDosyasi(personel = listOf(
                Personel(kisi, "DENEME KİŞİ", "M2"), Personel(baska, "GİZLİ BAŞKASI", "M2"), Personel(amirS, "DENEME AMİR", "M2"),
            ))),
        )
    }

    private fun kayit(id: String, sicil: String = kisi, tarih: String = "2026-06-10", bas: String = "16:30", bit: String = "21:00", giren: String = amirS, gz: String = FmKurallari.simdi()) = Kayit(
        id, "M2", sicil, "DENEME", tarih, bas, bit, FmKurallari.ertesiGun(bas, bit), FmKurallari.sureDk(bas, bit),
        "Ücret", "arıza", giren, "DENEME AMİR", gz, gz, giren,
    )

    private fun duzeltme(id: String, tarih: String = "2026-06-10", bas: String = "16:30", bit: String = "20:30") = Talep(
        id = TalepKurallari.duzeltmeKimligi(id), tur = TalepKurallari.DUZELTME, kayitId = id, tarih = tarih,
        baslangic = bas, bitis = bit, aciklama = "erken çıktım", olusturma = FmKurallari.simdi(),
    )

    private fun hatirlatma(sorumlu: String, no: String = "1", tarih: String = "2026-06-12", bas: String = "17:00", bit: String = "19:00") = Talep(
        id = "h-$no", tur = TalepKurallari.HATIRLATMA, tarih = tarih, baslangic = bas, bitis = bit, aciklama = "listede yok",
        sorumluId = sorumlu, sorumluAd = "x", olusturma = FmKurallari.simdi(),
    )

    private fun ileti(blok: suspend () -> Unit): String {
        try {
            runBlocking { blok() }
        } catch (e: Exception) {
            assertTrue("beklenmeyen tür ${e.javaClass}: ${e.message}", e is IslemHatasi || e is GirisHatasi || e is HttpHatasi || e is IOException)
            return e.message.orEmpty()
        }
        fail("hata bekleniyordu")
        return ""
    }

    private fun yonetici(s: String = yon) = Cihaz().gir(s)

    private fun calisanAc(sicil: String = kisi): Cihaz {
        runBlocking { yonetici().yonetim.ekle(sicil, "DENEME KİŞİ", "calisan") }
        return Cihaz().ilkGiris(sicil)
    }

    private fun hazir(): Pair<Cihaz, Cihaz> = runBlocking {
        val c = calisanAc()
        val a = Cihaz().gir(amirS)
        a.kayitlar.kaydet(kayit("a", gz = "2026-06-10T21:05:00+03:00"), "ekle")
        a.kisisel.yayimla()
        c to a
    }

    private fun sakla(c: Cihaz, t: Talep) {
        val o = c.oy.oturum!!
        val yol = "t/${o.pid}/2026-06/${t.id}.json"
        depo("fm-kisisel").yaz(yol, KisiselKurallari.talepZarfla(FmKripto.b64Coz(o.kp!!), yol, TalepDosyasi(talepler = listOf(t))))
    }

    private fun durum(c: Cihaz) = runBlocking { c.calisan.talepler().deger.map { it.durum } }

    /** Amir çevrimdışı "Düzelt" ile kaydeder, bağlantı gelmeden aynı kaydı Kayıtlarım'dan bir daha düzenler. */
    @Test
    fun `kabul bekleyen kayit yeniden duzenlenince talep yine kabul olur`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        gh.agYok = true
        val bir = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        assertEquals(KaydetDurumu.SIRADA, a.kayitlar.kaydet(bir, "guncelle").durum)
        a.kisisel.kabulBeklet(g, bir)
        a.kayitlar.kaydet(bir.copy(aciklama = "açıklama eklendi", guncellemeZamani = "2026-06-11T10:02:00+03:00"), "guncelle")
        gh.agYok = false
        a.kayitlar.kuyruguGonder()
        val uyari = a.kisisel.kabulleriIsle()
        a.kisisel.yayimla()
        assertEquals("kayıt düzeltildi", "20:30", c.calisan.yil(2026).deger!!.kayitlar.single().bitis)
        assertEquals("uyarı: $uyari", listOf(TalepKurallari.KABUL), durum(c))
    }

    @Test
    fun `kabul yaniti kaybolursa yanlis uyari verilmez`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        val yeni = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kayitlar.kaydet(yeni, "guncelle")
        a.kisisel.kabulBeklet(g, yeni)
        yanitiKaybet { it.startsWith("PUT") && "/fm-kisisel/contents/t/" in it }
        a.kisisel.kabulleriIsle()
        assertEquals(listOf(TalepKurallari.KABUL), durum(c))
        assertEquals("kabul yazılmışken uyarı", emptyList<String>(), a.kisisel.kabulleriIsle())
    }

    @Test
    fun `hesap listesi gecici okunamazsa bekleyen kabul kaybolmaz`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        val yeni = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kayitlar.kaydet(yeni, "guncelle")
        a.kisisel.kabulBeklet(g, yeni)
        val saglam = depo("fm-hesap").oku("hesaplar.json")!!
        depo("fm-hesap").yaz("hesaplar.json", "bozuk")
        a.kisisel.kabulleriIsle()
        depo("fm-hesap").yaz("hesaplar.json", saglam)
        a.kisisel.kabulleriIsle()
        assertEquals(listOf(TalepKurallari.KABUL), durum(c))
    }

    /** Yeni ay klasörü yazıldıktan hemen sonraki okumada henüz görünmüyor (GitHub okuma gecikmesi varsayımı). */
    @Test
    fun `kayit henuz gorunmuyorsa kabul sonra yeniden denenir`() = runBlocking {
        val (c, a) = hazir()
        val id = c.calisan.profil().deger!!.sorumlular.first { it.ad == "DENEME AMİR" }.id
        c.calisan.gonder(hatirlatma(id))
        val g = a.kisisel.talepler().single()
        val yeni = kayit("h", tarih = "2026-06-12", bas = "17:00", bit = "19:00")
        a.kayitlar.kaydet(yeni, "ekle")
        a.kisisel.kabulBeklet(g, yeni)
        kanca = { z -> if (z.request().yolu().endsWith("/contents/kayitlar/2026-06")) { kanca = null; yanit(z.request(), 404) } else null }
        a.kisisel.kabulleriIsle()
        a.kisisel.kabulleriIsle()
        assertEquals(listOf(TalepKurallari.KABUL), durum(c))
    }

    /** fm-hesap herkesçe (calisan token'ı) yazılabilir; bozulması amir/yönetici hesap yönetimini durdurmamalı (§12.9). */
    @Test
    fun `bozuk hesaplar json yonetici kullanici listesini durdurmaz`() = runBlocking {
        calisanAc()
        val y = yonetici()
        depo("fm-hesap").yaz("hesaplar.json", """{"surum":1,"hesaplar":[{"h":"00"}]}""")
        assertEquals(4, y.yonetim.listele().count { !it.calisan })
    }

    @Test
    fun `bozuk hesaplar json amir eklemeyi durdurmaz`() = runBlocking {
        val y = yonetici()
        depo("fm-hesap").yaz("hesaplar.json", """{"surum":1,"hesaplar":[{"h":"00"}]}""")
        assertEquals("90030", y.yonetim.ekle("90030", "DENEME YENİ", "personel").kullanici)
    }

    /** Çıkışta personelYenile/yillikYukle işleri iptal edilmiyor (AnaViewModel.cikis): yanıt çıkıştan sonra gelir. */
    @Test
    fun `cikistan sonra gelen personel listesi personelin telefonunda kalmaz`() = runBlocking {
        calisanAc()
        val tel = Cihaz().gir(amirS)
        kanca = { z ->
            if (z.request().yolu().endsWith("/fm-veri/contents/personel.json")) {
                kanca = null
                z.proceed(z.request()).also { tel.oy.tamCikis() }
            } else null
        }
        tel.kayitlar.personelGetir()
        assertNull(tel.oy.oturum)
        tel.gir(kisi)
        assertTrue(tel.oy.oturum!!.calisan)
        val iz = tel.dizin.walk().filter { it.isFile }.joinToString { it.readText() }
        assertFalse("calisan telefonunda başkasının adı/sicili var", iz.contains("GİZLİ BAŞKASI") || iz.contains(baska))
    }

    @Test
    fun `cikistan sonra gelen yillik kayitlar personelin telefonunda kalmaz`() = runBlocking {
        calisanAc()
        Cihaz().gir(amirS).kayitlar.kaydet(kayit("b", sicil = baska), "ekle")
        val tel = yonetici()
        kanca = { z ->
            if ("/fm-veri/git/blobs/" in z.request().yolu()) {
                kanca = null
                z.proceed(z.request()).also { tel.oy.tamCikis() }
            } else null
        }
        try {
            tel.kayitlar.yilKayitlari(2026) { _, _ -> }
        } catch (e: Exception) {
            // önemli olan diskte kalan
        }
        tel.gir(kisi)
        val iz = tel.dizin.walk().filter { it.isFile }.joinToString { it.readText() }
        assertFalse("calisan telefonunda başkasının FM kaydı var", iz.contains(baska))
    }

    @Test
    fun `silme yarida kalinca kisisel dosyalar sonradan temizlenir`() = runBlocking {
        val (c, a) = hazir()
        val pid = c.oy.oturum!!.pid!!
        val y = yonetici()
        val satir = y.yonetim.listele().first { it.calisan }
        agiKes { "/fm-kisisel/" in it }
        ileti { y.yonetim.sil(satir) }
        kanca = null
        assertEquals("hiçbir şey silinmedi, yeniden denenebilir", 1, y.yonetim.listele().count { it.calisan })
        // İşaret yazıldıktan ve hesap silindikten sonra bağlantı kopar
        agiKes { it.startsWith("GET") && "/fm-kisisel/git/ref/" in it && depo("fm-hesap").oku("hesaplar.json")!!.contains("\"hesaplar\": []") }
        y.yonetim.sil(satir)
        kanca = null
        assertEquals(0, y.yonetim.listele().count { it.calisan })
        assertTrue("dosyalar henüz duruyor", depo("fm-kisisel").dosyalar().keys.any { pid in it })
        a.kisisel.yayimla()
        assertEquals(emptyList<String>(), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
    }

    /** Hesap listesi boşaltılırsa (ortak token) kimsenin dosyası ve talebi silinmez. */
    @Test
    fun `isaretsiz klasorler hesap listesi bosalsa da silinmez`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val once = depo("fm-kisisel").dosyalar().keys
        depo("fm-hesap").yaz("hesaplar.json", """{"surum":1,"hesaplar":[]}""")
        assertEquals(0, a.kisisel.yayimla())
        assertEquals(once, depo("fm-kisisel").dosyalar().keys)
    }

    @Test
    fun `bozuk hesap kaydi korunur, digerleri calisir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        val d = HesapKripto.oku(depo("fm-hesap").oku("hesaplar.json")!!)
        depo("fm-hesap").yaz("hesaplar.json", HesapKripto.yaz(d).replace("\"hesaplar\": [", "\"hesaplar\": [{\"h\":\"00\"},"))
        assertEquals(1, y.yonetim.listele().count { it.calisan })
        assertNotNull(y.yonetim.personelUyarisi)
        c.oy.sifreDegistir(sifre, "Yenisi456")
        Cihaz().gir(kisi, "Yenisi456")
        assertEquals(1, HesapKripto.oku(depo("fm-hesap").oku("hesaplar.json")!!).okunamayan.size)
    }

    @Test
    fun `kayit baskasi tarafindan baska saate cevrilirse talep kabul edilmez`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        assertEquals(true, a.kisisel.acikMi(g))
        val bir = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kisisel.kabulBeklet(g, bir)
        a.kisisel.kabulleriIsle()
        assertEquals("kayıt henüz eski: beklenir", listOf(TalepKurallari.ACIK), durum(c))
        a.kayitlar.kaydet(bir, "guncelle")
        val y = yonetici()
        y.kayitlar.kaydet(bir.copy(bitis = "19:00", sureDk = 150, guncelleyen = yon, guncellemeZamani = "2026-06-11T11:00:00+03:00"), "guncelle")
        assertEquals(1, a.kisisel.kabulleriIsle().size)
        assertEquals(listOf(TalepKurallari.ACIK), durum(c))
        c.calisan.geriCek(g.talep)
        assertEquals(false, a.kisisel.acikMi(g))
    }

    @Test
    fun `yayim surerken silinen hesabin dosyalari sahipsiz kalmaz`() = runBlocking {
        val c = calisanAc()
        val pid = c.oy.oturum!!.pid!!
        val y = yonetici()
        val satir = y.yonetim.listele().first { it.calisan }
        val a = Cihaz().gir(amirS)
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("POST") && it.endsWith("/fm-kisisel/git/trees") }) {
                kanca = null
                runBlocking { y.yonetim.sil(satir) }
            }
            null
        }
        a.kisisel.yayimla()
        a.kisisel.yayimla()
        assertEquals(emptyList<String>(), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
    }

    @Test
    fun `bozuk tek talep butun amirlerin talep ekranini durdurmaz`() = runBlocking {
        val (c, a) = hazir()
        val d = calisanAc(baska)
        c.calisan.gonder(duzeltme("a"))
        sakla(d, duzeltme("a", tarih = "").copy(id = "d-x"))
        assertEquals(1, a.kisisel.talepler().count { it.talep.tarih.isNotEmpty() })
    }

    /** TalepKarti saatAraligi() çağırır; istisna Compose içinde uygulamayı kapatır. */
    @Test
    fun `gecersiz saatli talep ekrani cokertmez`() = runBlocking {
        val (c, a) = hazir()
        sakla(c, duzeltme("a", bas = "99:99"))
        for (g in a.kisisel.talepler()) tr.fmmesai.app.ui.saatAraligi(g.talep.baslangic, g.talep.bitis)
    }

    @Test
    fun `okunamayan kayit dosyasi yuzunden bos liste yayimlanmaz`() = runBlocking {
        val (c, a) = hazir()
        depo("fm-veri").yaz("kayitlar/2026-06/$amirS.json", "{\"surum\":1,\"kayitlar\":[{\"id\":\"a\"")
        try {
            a.kisisel.yayimla()
        } catch (e: Exception) {
            // hata vermesi kabul
        }
        assertEquals(1, c.calisan.yil(2026).deger!!.kayitlar.size)
    }

    @Test
    fun `listede olan mesai icin hatirlatma reddedilir`() = runBlocking {
        val (c, _) = hazir()
        val id = c.calisan.profil().deger!!.sorumlular.first { it.ad == "DENEME AMİR B" }.id
        assertTrue(ileti { c.calisan.gonder(hatirlatma(id, tarih = "2026-06-10", bas = "16:30", bit = "21:00")) }.isNotEmpty())
    }

    @Test
    fun `ikinci amir ayni mesaiyi girerken uyarilir`() = runBlocking {
        hazir()
        val b = Cihaz().gir(amirB)
        assertEquals(1, b.kayitlar.cakismaKontrolu(kayit("a2", giren = amirB), tumGirenler = true).size)
    }

    /** ref denetimi ile zorlamalı PATCH arasına giren yazma kaybolur (hesaplar.json'u artık çok kişi yazıyor). */
    @Test
    fun `ayni anda sifre belirleyen iki kisiden biri kaybolmaz`() = runBlocking {
        val y = yonetici()
        y.yonetim.ekle(kisi, "DENEME KİŞİ", "calisan")
        y.yonetim.ekle(baska, "DENEME BAŞKA", "calisan")
        val c = Cihaz()
        val d = Cihaz()
        val cozum = (c.oy.giris(kisi, kisi) as GirisSonucu.SifreBelirle).cozum
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("PATCH") && "/fm-hesap/" in it }) {
                kanca = null
                d.ilkGiris(baska)
            }
            null
        }
        c.oy.yeniSifreBelirle(cozum, sifre)
        assertTrue("ikinci kişinin şifresi duruyor", d.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
    }

    /** Yarıda kalmış yönetici→personel geçişinden sonra kişi listede kendi "personel" satırını kullanır. */
    @Test
    fun `yonetici kendi cift satiriyla yetkisini dusuremez`() = runBlocking {
        val y2 = yonetici(yon2)
        val s = y2.yonetim.listele().first { it.meta?.kullanici == yon }
        agiKes { it.startsWith("POST") && "/fm-ayar/" in it }
        ileti { y2.yonetim.rolDegistir(s, "calisan") }
        kanca = null
        val y = yonetici(yon)
        val benim = y.yonetim.listele().first { it.calisan && it.meta?.kullanici == yon }
        try {
            y.yonetim.rolDegistir(benim, "personel")
        } catch (e: IslemHatasi) {
            // beklenen koruma
        }
        val kj = FmKripto.kullanicilarOku(depo("fm-ayar").oku("kullanicilar.json")!!)
        assertEquals("yonetici", FmKripto.metaCoz(FmKripto.kaydiBul(kj, yon)!!, k)!!.rol)
    }

    @Test
    fun `istek siniri sifre hatali diye gosterilmez`() = runBlocking {
        calisanAc()
        kanca = { z -> if ("/fm-hesap/" in z.request().yolu()) yanit(z.request(), 403) else null }
        val m = ileti { Cihaz().oy.giris(kisi, sifre) }
        assertFalse("ileti: $m", m.contains("şifre hatalı"))
    }

    @Test
    fun `talep yazilip yaniti kaybolursa islem yapilmadi denmez`() = runBlocking {
        val (c, _) = hazir()
        yanitiKaybet { it.startsWith("PUT") && "/fm-kisisel/contents/t/" in it }
        val m = ileti { c.calisan.gonder(duzeltme("a")) }
        assertEquals("talep depoda", listOf(TalepKurallari.ACIK), durum(c))
        assertFalse("ileti: $m", m.contains("İşlem yapılmadı"))
    }

    @Test
    fun `amirden personele gecis yarida kalir, yeniden denenir`() = runBlocking {
        val y = yonetici()
        val s = y.yonetim.listele().first { it.meta?.kullanici == amirS }
        agiKes { it.startsWith("POST") && "/fm-ayar/" in it }
        ileti { y.yonetim.rolDegistir(s, "calisan") }
        kanca = null
        val a = Cihaz().gir(amirS)
        assertEquals("yarıda: hâlâ amir", "personel", a.oy.oturum!!.rol)
        val ilk = HesapKripto.metaCoz(HesapKripto.oku(depo("fm-hesap").oku("hesaplar.json")!!).hesaplar.single(), k)!!
        y.yonetim.rolDegistir(y.yonetim.listele().first { !it.calisan && it.meta?.kullanici == amirS }, "calisan")
        val son = HesapKripto.metaCoz(HesapKripto.oku(depo("fm-hesap").oku("hesaplar.json")!!).hesaplar.single(), k)!!
        assertEquals("aynı klasör", ilk.pid, son.pid)
        assertTrue(a.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertTrue(Cihaz().ilkGiris(amirS).oy.oturum!!.calisan)
    }

    @Test
    fun `personelden amire gecis yarida kalir, yeniden denenir`() = runBlocking {
        val (c, _) = hazir()
        val pid = c.oy.oturum!!.pid!!
        val y = yonetici()
        agiKes { it.startsWith("POST") && "/fm-hesap/" in it }
        ileti { y.yonetim.rolDegistir(y.yonetim.listele().first { it.calisan }, "personel") }
        kanca = null
        assertEquals(2, y.yonetim.listele().count { it.meta?.kullanici == kisi })
        val yeni = Cihaz().ilkGiris(kisi)
        assertEquals("iki dosyada da varsa kullanicilar.json", "personel", yeni.oy.oturum!!.rol)
        y.yonetim.rolDegistir(y.yonetim.listele().first { it.calisan }, "personel")
        assertEquals(1, y.yonetim.listele().count { it.meta?.kullanici == kisi })
        assertTrue(depo("fm-kisisel").dosyalar().keys.none { pid in it })
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
    }

    @Test
    fun `ayni telefonda baska personel oncekinin verisini gormez`() = runBlocking {
        val (c, _) = hazir()
        val d = calisanAc(baska)
        c.calisan.yil(2026)
        val eskiPid = c.oy.oturum!!.pid!!
        c.oy.oturumuUnut()
        c.gir(baska)
        assertEquals(d.oy.oturum!!.pid, c.oy.oturum!!.pid)
        assertTrue(c.dizin.walk().filter { it.isFile }.none { eskiPid in it.name })
        assertTrue(c.calisan.talepler().deger.isEmpty())
    }

    @Test
    fun `suresi dolmus gecici sifre`() = runBlocking {
        val y = yonetici()
        y.yonetim.ekle(kisi, "DENEME KİŞİ", "calisan")
        val h = HesapKripto.hesapHash(biber, kisi)
        y.hesaplar.guncelle("KIS", "s/fm-hesap", "hesap: test", h) { it!!.copy(sonGecerlilik = "2020-01-01T00:00:00+03:00") }
        assertTrue(ileti { Cihaz().oy.giris(kisi, kisi) }.contains("süresi doldu"))
        assertTrue(ileti { Cihaz().oy.giris(kisi, "yanlis1234") }.contains("hatalı"))
    }

    @Test
    fun `ayni id iki dosyada, en yenisi silinmis`() = runBlocking {
        val (c, a) = hazir()
        val yeni = kayit("a", tarih = "2026-05-20", giren = yon, gz = "2026-06-12T10:00:00+03:00").copy(silindi = true)
        depo("fm-veri").yaz("kayitlar/2026-05/$yon.json", FmKurallari.birlestir(null, yon, yeni).json)
        a.kisisel.yayimla()
        assertEquals(0, c.calisan.yil(2026).deger!!.kayitlar.size)
    }

    @Test
    fun `kisisel depo 404 veya token 401 iken amir FM girebilir`() = runBlocking {
        val a = Cihaz().gir(amirS)
        for (kod in listOf(404, 401, 409, 500)) {
            kanca = { z -> if ("/fm-kisisel/" in z.request().yolu() || "/fm-hesap/" in z.request().yolu()) yanit(z.request(), kod) else null }
            assertEquals(KaydetDurumu.GONDERILDI, a.kayitlar.kaydet(kayit("k$kod", bas = "0${kod % 7}:00", bit = "08:00"), "ekle").durum)
            assertTrue(a.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
            try {
                a.kisisel.yayimla()
            } catch (e: HttpHatasi) {
                // ekranda uyarı olur
            } catch (e: IslemHatasi) {
                // ekranda uyarı olur
            }
        }
        kanca = null
        assertEquals(4, a.kayitlar.kullaniciAyKayitlari("2026-06", amirS).deger.size)
    }

    @Test
    fun `sifre sifirlaninca acik oturum yeni sifre yazamaz, sonraki acilista kapanir`() = runBlocking {
        val (c, _) = hazir()
        val y = yonetici()
        y.yonetim.sifreSifirla(y.yonetim.listele().first { it.calisan })
        assertTrue(ileti { c.oy.sifreDegistir(sifre, "Baska12345") }.contains("sıfırlanmış"))
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertNull(c.kasa.oku("oturum"))
    }

    @Test
    fun `iptal edilen yayim kilidi birakir`() = runBlocking {
        val c = calisanAc()
        val a = Cihaz().gir(amirS)
        a.kayitlar.kaydet(kayit("a"), "ekle")
        var isi: Job? = null
        kanca = { z ->
            if (z.request().yolu().endsWith("/fm-kisisel/git/trees")) {
                kanca = null
                isi!!.cancel()
            }
            null
        }
        isi = launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) { a.kisisel.yayimla() }
        isi.join()
        assertTrue(isi.isCancelled)
        assertNull("iptal edilen yayım dalı ilerletmez", depo("fm-kisisel").oku("k/${c.oy.oturum!!.pid}/2026.json"))
        assertEquals(3, a.kisisel.yayimla())
    }

    @Test
    fun `sifre belirleme yaniti kaybolursa yeni sifreyle girilir`() = runBlocking {
        val y = yonetici()
        y.yonetim.ekle(kisi, "DENEME KİŞİ", "calisan")
        val c = Cihaz()
        val cozum = (c.oy.giris(kisi, kisi) as GirisSonucu.SifreBelirle).cozum
        yanitiKaybet { it.startsWith("PATCH") && "/fm-hesap/" in it }
        ileti { c.oy.yeniSifreBelirle(cozum, sifre) }
        assertTrue(ileti { c.oy.yeniSifreBelirle(cozum, sifre) }.contains("yeniden giriş"))
        c.gir(kisi)
        assertNotNull(c.oy.oturum!!.pid)
    }

    @Test
    fun `geri cekilmis talep icin kayit yazilirsa uyari verilir`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        c.calisan.geriCek(g.talep)
        val yeni = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kayitlar.kaydet(yeni, "guncelle")
        a.kisisel.kabulBeklet(g, yeni)
        assertEquals(1, a.kisisel.kabulleriIsle().size)
        assertEquals(listOf(TalepKurallari.GERI), durum(c))
    }

    @Test
    fun `gun siniri Istanbul saatine gore, cihaz dilimi etkilemez`() {
        val eski = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Pacific/Kiritimati"))
            assertEquals(LocalDate.now(java.time.ZoneId.of("Europe/Istanbul")), TalepKurallari.bugun())
            assertNotNull(TalepKurallari.ayHatasi("2026-08-31", LocalDate.of(2026, 9, 1)))
        } finally {
            java.util.TimeZone.setDefault(eski)
        }
    }
}
