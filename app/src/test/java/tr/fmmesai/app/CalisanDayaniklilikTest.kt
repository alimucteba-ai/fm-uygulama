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
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.HesaplarDosyasi
import tr.fmmesai.app.kripto.KisiselErisim
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.kripto.KullanicilarDosyasi
import tr.fmmesai.app.ui.davetMesaji
import tr.fmmesai.app.veri.AyarDeposu
import tr.fmmesai.app.veri.AyarKurallari.KullaniciDurumu
import tr.fmmesai.app.veri.BaslangicSonucu
import tr.fmmesai.app.veri.CalisanDepo
import tr.fmmesai.app.veri.DavetDurumu
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.GeciciGiris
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
        val hesaplar = HesapDeposu(github)
        val oy = OturumYoneticisi(github, ayar, kasa, yerel, hesaplar, sahip = "s", biber = biber)
        val kayitlar = KayitDeposu(github, yerel) { oy.oturum }
        val kisisel = KisiselDepo(github, yerel, ayar, hesaplar, kayitlar, oy::ayarRepo, { oy.oturum }, { bugun })
        val calisan = CalisanDepo(github, yerel, { oy.oturum }, { bugun })
        val yonetim = KullaniciYonetimi(ayar, oy, hesaplar, kisisel)

        fun gir(sicil: String, s: String = sifre) = apply { runBlocking { assertTrue(oy.giris(sicil, s) is GirisSonucu.Tamam) } }
        fun ilkGiris(sicil: String) = apply {
            runBlocking { oy.yeniSifreBelirle((oy.giris(sicil, sicil) as GirisSonucu.SifreBelirle).cozum, sifre) }
        }

        /** Personel: davet mesajını yapıştırır, ilk şifreyle açar, kendi şifresini belirler. */
        fun davetle(g: GeciciGiris, s: String = sifre) = apply {
            runBlocking { oy.yeniSifreBelirle(oy.davetAc(davetMesaji(g.davet!!, "https://ornek"), g.kullanici, g.geciciSifre), s) }
        }
    }

    private fun bosListe() = HesapKripto.yaz(HesaplarDosyasi(erisim = HesapKripto.erisimSifrele(k, KisiselErisim("KIS", "s/fm-kisisel"))))

    private fun listeMetni() = depo("fm-veri").oku(LISTE)!!

    private fun metalar() = HesapKripto.oku(listeMetni()).hesaplar.mapNotNull { HesapKripto.metaCoz(it, k) }

    private fun depo(ad: String) = gh.depolar.getValue("s/$ad")

    @Before
    fun kur() {
        for ((ad, acik) in listOf("fm-ayar" to true, "fm-veri" to false, "fm-kisisel" to false)) {
            gh.depolar["s/$ad"] = gh.Depo(acik).apply { yaz("README.md", "x") }
        }
        gh.yetkiler["ANA"] = setOf("s/fm-ayar", "s/fm-veri")
        gh.yetkiler["KIS"] = setOf("s/fm-kisisel")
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
        }
        val (iv, ct) = FmKripto.sifrele(k, duz.toString())
        depo("fm-ayar").yaz("erisim.enc", buildJsonObject { put("surum", 1); put("iv", iv); put("ct", ct) }.toString())
        depo("fm-veri").yaz(LISTE, bosListe())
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

    private fun davetVer(sicil: String = kisi, y: Cihaz = yonetici()): GeciciGiris = runBlocking { y.yonetim.ekle(sicil, "DENEME KİŞİ", "calisan") }

    private fun calisanAc(sicil: String = kisi): Cihaz = Cihaz().davetle(davetVer(sicil))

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
        val saglam = listeMetni()
        depo("fm-veri").yaz(LISTE, "bozuk")
        a.kisisel.kabulleriIsle()
        depo("fm-veri").yaz(LISTE, saglam)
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

    @Test
    fun `bozuk hesap listesi yonetici ekranini ve amir eklemeyi durdurmaz`() = runBlocking {
        calisanAc()
        val y = yonetici()
        depo("fm-veri").yaz(LISTE, """{"surum":1,"hesaplar":[{"pid":"00"}]}""")
        assertEquals(4, y.yonetim.listele().count { !it.calisan })
        assertNotNull(y.yonetim.personelUyarisi)
        assertEquals("90030", y.yonetim.ekle("90030", "DENEME YENİ", "personel").kullanici)
        assertTrue(Cihaz().gir(yon).oy.oturum!!.yonetici)
    }

    /** Çıkışta personelYenile/yillikYukle işleri iptal edilmiyor (AnaViewModel.cikis): yanıt çıkıştan sonra gelir. */
    @Test
    fun `cikistan sonra gelen personel listesi personelin telefonunda kalmaz`() = runBlocking {
        val g = davetVer()
        val tel = Cihaz().gir(amirS)
        kanca = { z ->
            if (z.request().yolu().endsWith("/fm-veri/contents/personel.json")) {
                kanca = null
                z.proceed(z.request()).also { tel.oy.tamCikis() }
            } else null
        }
        tel.kayitlar.personelGetir()
        assertNull(tel.oy.oturum)
        tel.davetle(g)
        assertTrue(tel.oy.oturum!!.calisan)
        val iz = tel.dizin.walk().filter { it.isFile }.joinToString { it.readText() }
        assertFalse("calisan telefonunda başkasının adı/sicili var", iz.contains("GİZLİ BAŞKASI") || iz.contains(baska))
    }

    @Test
    fun `cikistan sonra gelen yillik kayitlar personelin telefonunda kalmaz`() = runBlocking {
        val g = davetVer()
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
        tel.davetle(g)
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
        // İşaret konduktan sonra, kayıt listeden çıkmadan bağlantı kopar
        agiKes { it.startsWith("PUT") && it.endsWith(LISTE) }
        ileti { y.yonetim.sil(satir) }
        kanca = null
        assertEquals(KullaniciDurumu.KAPATILIYOR, y.yonetim.listele().single { it.calisan }.durum)
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        a.kisisel.yayimla()
        assertEquals("yayım kapatılan hesaba yazmaz", listOf("s/$pid"), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
        y.yonetim.sil(satir)
        assertEquals(0, y.yonetim.listele().count { it.calisan })
        // eski telefon gecikmiş bir talep yazmış olsa bile temizlenir
        depo("fm-kisisel").yaz("t/$pid/2026-06/d-x.json", "{}")
        a.kisisel.yayimla()
        assertEquals(listOf("s/$pid"), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
    }

    /** Hesap listesi boşaltılırsa kimsenin dosyası ve talebi silinmez. */
    @Test
    fun `isaretsiz klasorler hesap listesi bosalsa da silinmez`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val once = depo("fm-kisisel").dosyalar().keys
        depo("fm-veri").yaz(LISTE, bosListe())
        assertEquals(0, a.kisisel.yayimla())
        assertEquals(once, depo("fm-kisisel").dosyalar().keys)
    }

    @Test
    fun `bozuk hesap kaydi korunur, digerleri calisir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        depo("fm-veri").yaz(LISTE, listeMetni().replace("\"hesaplar\":[", "\"hesaplar\":[{\"h\":\"00\"},"))
        assertEquals(1, y.yonetim.listele().count { it.calisan })
        assertNotNull(y.yonetim.personelUyarisi)
        y.yonetim.yerleskeAta(y.yonetim.listele().first { it.calisan }, "M7")
        assertEquals("M7", metalar().single().yerleske)
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        assertEquals(1, HesapKripto.oku(listeMetni()).okunamayan.size)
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
        assertEquals(listOf("s/$pid"), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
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

    @Test
    fun `ayni anda eklenen iki personelden biri kaybolmaz`() = runBlocking {
        val y = yonetici()
        val y2 = yonetici(yon2)
        gh.yazmadanOnce = { depo("fm-veri").yaz(LISTE, HesapKripto.oku(listeMetni()).let { d ->
            HesapKripto.yaz(d.copy(hesaplar = d.hesaplar + HesapKripto.metaSifrele(k, HesapMeta(baska, "DENEME BAŞKA", kp = FmKripto.b64(HesapKripto.yeniKp()), pid = "ff00"))))
        }) }
        Cihaz().davetle(davetVer(kisi, y))
        assertEquals(setOf(kisi, baska), metalar().map { it.kullanici }.toSet())
        Cihaz().davetle(y2.yonetim.sifreSifirla(y2.yonetim.listele().first { it.meta?.kullanici == baska }))
        Unit
    }

    /** İki yönetici aynı kişiye aynı anda davet verir: yalnız sonuncusu geçerlidir, ötekine davet gösterilmez. */
    @Test
    fun `ayni anda verilen iki davetten biri gecerlidir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        val y2 = yonetici(yon2)
        val s = y.yonetim.listele().first { it.calisan }
        var ikinci: GeciciGiris? = null
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("GET") && "/fm-kisisel/git/ref/" in it }) {
                kanca = null
                ikinci = runBlocking { y2.yonetim.sifreSifirla(s) }
            }
            null
        }
        assertTrue(ileti { y.yonetim.sifreSifirla(s) }.contains("başka bir davet"))
        assertTrue(Cihaz().davetle(ikinci!!).oy.oturum!!.calisan)
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertEquals(1, metalar().size)
    }

    /** Liste yazıldı, kişisel depo yazılamadı: davet gösterilmez, eski telefon çalışır; yeni davet talepleri de taşır. */
    @Test
    fun `yarida kalan davet yeniden verilince tamamlanir`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val y = yonetici()
        repeat(2) {
            agiKes { it.startsWith("PATCH") && "/fm-kisisel/" in it }
            assertTrue(ileti { y.yonetim.sifreSifirla(y.yonetim.listele().first { it.calisan }) }.contains("hazırlanamadı"))
            kanca = null
            assertEquals(KullaniciDurumu.DAVET_GEREKLI, y.yonetim.listele().single { it.calisan }.durum)
            assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
            a.kisisel.yayimla()
        }
        val yeni = Cihaz().davetle(y.yonetim.sifreSifirla(y.yonetim.listele().first { it.calisan }))
        assertEquals(listOf(TalepKurallari.ACIK), durum(yeni))
        assertEquals(1, a.kisisel.talepler().count { it.bekliyor })
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        val eski = metalar().single().eski
        assertEquals(3, eski.size)
    }

    /** Amirin cihazında bekleyen kabul, talep yeni klasöre taşındıktan sonra da işlenir. */
    @Test
    fun `yeni davetten once bekletilen kabul kaybolmaz`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        val bir = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kisisel.kabulBeklet(g, bir)
        val y = yonetici()
        val yeni = Cihaz().davetle(y.yonetim.sifreSifirla(y.yonetim.listele().first { it.calisan }))
        assertTrue(a.kisisel.talepler().single().kabulBekliyor)
        a.kayitlar.kaydet(bir, "guncelle")
        assertEquals(emptyList<String>(), a.kisisel.kabulleriIsle())
        assertEquals(listOf(TalepKurallari.KABUL), durum(yeni))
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
    fun `istek siniri ve ag hatasi davet gecersiz diye gosterilmez`() = runBlocking {
        val g = davetVer()
        kanca = { z -> if ("/fm-kisisel/" in z.request().yolu()) yanit(z.request(), 403) else null }
        assertTrue(ileti { Cihaz().oy.davetAc(g.davet!!, kisi, kisi) }.contains("yeniden deneyin"))
        gh.agYok = true
        kanca = null
        assertTrue(ileti { Cihaz().oy.davetAc(g.davet!!, kisi, kisi) }.contains("İnternet"))
        gh.agYok = false
        kanca = { z -> if ("/fm-kisisel/" in z.request().yolu()) yanit(z.request(), 401) else null }
        assertTrue(ileti { Cihaz().oy.davetAc(g.davet!!, kisi, kisi) }.contains("artık geçerli değil"))
        kanca = null
        Cihaz().davetle(g)
        Unit
    }

    /** Depo sorunu (silinmiş dosya, 404, bozuk içerik) kimsenin telefonundaki hesabı silmez; yalnız iptal işareti siler. */
    @Test
    fun `iptal isareti olmadan telefondaki hesap silinmez`() = runBlocking {
        val c = calisanAc()
        val yol = "d/${c.oy.oturum!!.pid}.json"
        for (kod in listOf(404, 401, 409, 500)) {
            kanca = { z -> if ("/fm-kisisel/" in z.request().yolu()) yanit(z.request(), kod) else null }
            assertTrue("$kod", c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        }
        kanca = null
        for (icerik in listOf("bozuk", null)) {
            depo("fm-kisisel").yaz(yol, icerik)
            assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        }
        c.oy.tamCikis()
        c.gir(kisi)
        Unit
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
        assertTrue(ileti { y.yonetim.rolDegistir(s, "calisan") }.isNotEmpty())
        kanca = null
        val a = Cihaz().gir(amirS)
        assertEquals("yarıda: hâlâ amir", "personel", a.oy.oturum!!.rol)
        val g = y.yonetim.rolDegistir(y.yonetim.listele().first { !it.calisan && it.meta?.kullanici == amirS }, "calisan")!!
        assertEquals("tek hesap", 1, metalar().size)
        assertTrue(a.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertTrue(Cihaz().davetle(g).oy.oturum!!.calisan)
    }

    @Test
    fun `personelden amire gecis yarida kalir, yeniden denenir`() = runBlocking {
        val (c, _) = hazir()
        val pid = c.oy.oturum!!.pid!!
        val y = yonetici()
        agiKes { it.startsWith("PUT") && it.endsWith(LISTE) }
        ileti { y.yonetim.rolDegistir(y.yonetim.listele().first { it.calisan }, "personel") }
        kanca = null
        assertEquals(2, y.yonetim.listele().count { it.meta?.kullanici == kisi })
        val yeni = Cihaz().ilkGiris(kisi)
        assertEquals("iki dosyada da varsa kullanicilar.json", "personel", yeni.oy.oturum!!.rol)
        y.yonetim.rolDegistir(y.yonetim.listele().first { it.calisan }, "personel")
        assertEquals(1, y.yonetim.listele().count { it.meta?.kullanici == kisi })
        assertEquals(listOf("s/$pid"), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
    }

    @Test
    fun `ayni telefonda baska personel oncekinin verisini gormez`() = runBlocking {
        val (c, _) = hazir()
        c.calisan.yil(2026)
        val eskiPid = c.oy.oturum!!.pid!!
        c.oy.oturumuUnut()
        c.davetle(davetVer(baska), "Baskasi12")
        assertFalse(eskiPid == c.oy.oturum!!.pid)
        assertTrue(c.dizin.walk().filter { it.isFile }.none { eskiPid in it.name })
        assertTrue(c.calisan.talepler().deger.isEmpty())
        // ilk kişi kendi şifresiyle aynı telefona dönebilir; ötekinin verisi kalmaz
        val baskaPid = c.oy.oturum!!.pid!!
        c.oy.tamCikis()
        ileti { c.oy.giris(kisi, "Baskasi12") }
        c.gir(kisi)
        assertEquals(eskiPid, c.oy.oturum!!.pid)
        assertTrue(c.dizin.walk().filter { it.isFile }.none { baskaPid in it.name })
    }

    @Test
    fun `suresi dolan davet listede gorunur`() = runBlocking {
        val y = yonetici()
        davetVer(y = y)
        val m = metalar().single()
        val yol = KisiselKurallari.davetYolu(m.pid)
        depo("fm-kisisel").yaz(yol, KisiselKurallari.davetZarfla(FmKripto.b64Coz(m.kp), yol, DavetDurumu(ad = m.ad, sonGecerlilik = "2020-01-01T00:00:00+03:00")))
        assertEquals(KullaniciDurumu.SURESI_DOLDU, y.yonetim.listele().single { it.calisan }.durum)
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
            kanca = { z -> if ("/fm-kisisel/" in z.request().yolu() || z.request().yolu().endsWith(LISTE)) yanit(z.request(), kod) else null }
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
    fun `davet tamamlama yaniti kaybolursa ayni telefonda yeniden denenir`() = runBlocking {
        val g = davetVer()
        val c = Cihaz()
        val cozum = c.oy.davetAc(g.davet!!, kisi, kisi)
        yanitiKaybet { it.startsWith("PUT") && "/fm-kisisel/contents/d/" in it }
        assertTrue(ileti { c.oy.yeniSifreBelirle(cozum, sifre) }.contains("yeniden deneyin"))
        assertNull(c.oy.oturum)
        assertTrue("başka telefon bu arada açamaz", ileti { Cihaz().oy.davetAc(g.davet!!, kisi, kisi) }.contains("kullanılmış"))
        c.oy.yeniSifreBelirle(cozum, sifre)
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

    private companion object {
        const val LISTE = "personel-hesaplari.json"
    }
}
