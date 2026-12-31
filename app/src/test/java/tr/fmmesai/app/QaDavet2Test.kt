package tr.fmmesai.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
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
import java.io.File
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
class QaDavet2Test {
    private val LISTE = "personel-hesaplari.json"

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

    // ================================================================== QA: davetle giriş (bağımsız denetim)

    /** OkHttp 4.12, kopan havuz bağlantısında gövdesi bellekte olan PUT'u sessizce yeniden gönderir (QA gerçek soketle gösterdi): sunucu iki kez işler. */
    private fun ikiKezGonder(kosul: (String) -> Boolean) {
        kanca = { z ->
            if (kosul(z.request().yolu())) {
                kanca = null
                z.proceed(z.request()).close()
                z.proceed(z.request())
            } else null
        }
    }

    private fun calisanSatiri(y: Cihaz, sicil: String = kisi) = runBlocking { y.yonetim.listele().first { it.calisan && it.meta?.kullanici == sicil } }

    private fun kisDosyalari() = depo("fm-kisisel").dosyalar().keys

    private fun html(r: Request) = Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body("<html>vekil sunucu</html>".toResponseBody("text/html".toMediaType())).build()

    /** AnaViewModel.calisanYenile bu çağrıyı try dışında yapar: buradan çıkan hata uygulamayı çökertir. */
    @Test
    fun `R1 acik uygulamada bozuk yanit denetimi hataya dusurmez`() = runBlocking {
        val c = calisanAc()
        kanca = { z -> if ("/fm-kisisel/" in z.request().yolu()) html(z.request()) else null }
        assertNull(c.oy.calisanDenetle())
        assertNotNull(c.oy.oturum)
    }

    /** Bugun ne PC ne uygulama bas sifirli ad acar; yalniz cok eski/elle acilmis hesap icin. */
    @Test
    fun `R2 kullanici adi bas sifirli amir personel yapilinca davetini acar`() = runBlocking {
        val sifirli = "0090031"
        val dosya = FmKripto.kullanicilarOku(depo("fm-ayar").oku("kullanicilar.json")!!)
        val m = KullaniciMeta(sifirli, "DENEME SIFIRLI", "personel", "M2")
        val kayit = FmKripto.kaliciKayit(FmKripto.geciciKayit(sifirli, sifirli, k, m, biber, OffsetDateTime.now()), sifirli, k, sifre, OffsetDateTime.now())
        depo("fm-ayar").yaz("kullanicilar.json", FmKripto.yazJson.encodeToString(KullanicilarDosyasi.serializer(), dosya.copy(kullanicilar = dosya.kullanicilar + kayit)))
        val y = yonetici()
        val g = y.yonetim.rolDegistir(y.yonetim.listele().first { it.meta?.kullanici == sifirli }, "calisan")!!
        assertTrue(Cihaz().davetle(g).oy.oturum!!.calisan)
    }

    /** Amirin kabulu beklerken (kayit henuz gonderilmemis) kisiye ust uste iki yeni davet verilir. */
    @Test
    fun `R3 iki yeni davetten sonra bekleyen kabul talebi kapatir`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        val bir = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kisisel.kabulBeklet(g, bir)
        val y = yonetici()
        y.yonetim.sifreSifirla(calisanSatiri(y))
        val son = y.yonetim.sifreSifirla(calisanSatiri(y))
        a.kayitlar.kaydet(bir, "guncelle")
        a.kisisel.kabulleriIsle()
        assertEquals(listOf(TalepKurallari.KABUL), durum(Cihaz().davetle(son)))
    }

    @Test
    fun `R3b tek yeni davetten sonra bekleyen kabul talebi kapatir`() = runBlocking {
        val (c, a) = hazir()
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        val bir = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2026-06-11T10:00:00+03:00")
        a.kisisel.kabulBeklet(g, bir)
        val y = yonetici()
        val son = y.yonetim.sifreSifirla(calisanSatiri(y))
        a.kayitlar.kaydet(bir, "guncelle")
        a.kisisel.kabulleriIsle()
        assertEquals(listOf(TalepKurallari.KABUL), durum(Cihaz().davetle(son)))
    }

    /** y listeyi yazdiktan sonra, kisisel depoya yazmadan once y2 ayni kisiye davet verir. */
    @Test
    fun `R4 iki yonetici ayni anda davet verirse yalniz sonuncusu calisir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        val y2 = yonetici(yon2)
        val s = calisanSatiri(y)
        var g2: GeciciGiris? = null
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("GET") && "/fm-kisisel/git/ref/" in it }) {
                kanca = null
                g2 = runBlocking { y2.yonetim.sifreSifirla(s.copy(kayit = s.kayit.copy(h = metalar().single().pid))) }
            }
            null
        }
        assertTrue(ileti { y.yonetim.sifreSifirla(s) }.contains("başka bir davet"))
        y.kisisel.yayimla()
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertTrue(Cihaz().davetle(g2!!).oy.oturum!!.calisan)
        assertEquals(1, kisDosyalari().count { it.startsWith("d/") })
    }

    /** Yayim listeyi okuduktan sonra kisi silinir: klasoru yeniden dogmaz. */
    @Test
    fun `R5 yayim sirasinda silinen kisinin klasoru yeniden dogmaz`() = runBlocking {
        val (_, a) = hazir()
        val y = yonetici()
        agiKes { it.startsWith("PATCH") && "/fm-kisisel/" in it }
        ileti { y.yonetim.sifreSifirla(calisanSatiri(y)) }
        kanca = null
        val s = calisanSatiri(y)
        a.kayitlar.kaydet(kayit("yeni", tarih = "2026-06-11"), "ekle")
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("PATCH") && "/fm-kisisel/" in it }) {
                kanca = null
                runBlocking { y.yonetim.sil(s) }
            }
            null
        }
        a.kisisel.yayimla()
        assertEquals(emptyList<String>(), kisDosyalari().filter { it.startsWith("k/") || it.startsWith("d/") || it.startsWith("t/") })
        assertEquals(0, metalar().size)
    }

    /** Yarida kalan davetten sonra eski klasorde acik talep; davet tamamlaninca tek talep, karar dogru klasore. */
    @Test
    fun `R6 yarida kalan davet tamamlaninca talep cift gorunmez`() = runBlocking {
        val (c, a) = hazir()
        val y = yonetici()
        agiKes { it.startsWith("PATCH") && "/fm-kisisel/" in it }
        ileti { y.yonetim.sifreSifirla(calisanSatiri(y)) }
        kanca = null
        c.calisan.gonder(duzeltme("a"))
        assertEquals(1, a.kisisel.talepler().size)
        val son = y.yonetim.sifreSifirla(calisanSatiri(y))
        val g = a.kisisel.talepler().single()
        a.kisisel.reddet(g, "hayır")
        assertEquals(listOf(TalepKurallari.RET), durum(Cihaz().davetle(son)))
    }

    @Test
    fun `R7 iki kez gonderilen talep ve karar tek sayilir`() = runBlocking {
        val (c, a) = hazir()
        ikiKezGonder { it.startsWith("PUT") && "/contents/t/" in it }
        c.calisan.gonder(duzeltme("a"))
        val g = a.kisisel.talepler().single()
        ikiKezGonder { it.startsWith("PUT") && "/contents/t/" in it }
        a.kisisel.reddet(g, "hayır")
        assertEquals(listOf(TalepKurallari.RET), durum(c))
    }

    /** Gecici sorunlarin hicbiri acik uygulamada oturumu kapatmaz. */
    @Test
    fun `R8 acik uygulamada gecici sorun oturumu kapatmaz`() = runBlocking {
        val c = calisanAc()
        for (kod in listOf(401, 403, 404, 409, 500)) {
            kanca = { z -> if ("/fm-kisisel/" in z.request().yolu()) yanit(z.request(), kod) else null }
            assertNull("$kod", c.oy.calisanDenetle())
        }
        agiKes { "/fm-kisisel/" in it }
        assertNull(c.oy.calisanDenetle())
        kanca = null
        val yol = "d/${c.oy.oturum!!.pid}.json"
        depo("fm-kisisel").yaz(yol, "bozuk")
        assertNull(c.oy.calisanDenetle())
        assertNotNull(c.oy.oturum)
        assertTrue(c.kasa.icerik.keys.any { it.startsWith("personel-") })
    }

    /** Denetim surerken cikis yapilir: is iptal edilir, oturum geri gelmez. */
    @Test
    fun `R9 denetim surerken cikis oturumu geri getirmez`() = runBlocking {
        val c = calisanAc()
        val m = metalar().single()
        val yol = "d/${m.pid}.json"
        val kp = FmKripto.b64Coz(m.kp)
        val dd = KisiselKurallari.davetOku(kp, yol, depo("fm-kisisel").oku(yol)!!)!!
        depo("fm-kisisel").yaz(yol, KisiselKurallari.davetZarfla(kp, yol, dd.copy(token = "KIS2")))
        val ana = java.util.concurrent.Executors.newSingleThreadExecutor()
        val kapsam = kotlinx.coroutines.CoroutineScope(ana.asCoroutineDispatcher())
        val vardi = java.util.concurrent.CountDownLatch(1)
        val birak = java.util.concurrent.CountDownLatch(1)
        kanca = { _ -> kanca = null; vardi.countDown(); birak.await(); null }
        val isi = kapsam.launch { c.oy.calisanDenetle() }
        vardi.await()
        kapsam.launch { isi.cancel(); c.oy.tamCikis() }.join()
        birak.countDown()
        isi.join()
        assertNull(c.oy.oturum)
        assertNull(c.kasa.oku("oturum"))
        ana.shutdown()
    }

    // ================================================================== işlem notları (TASARIM §3.5)

    /** fm-ayar'a yazan her işlem yapılır; notların hepsi aynı sabit metindir. */
    @Test
    fun `ayar deposunun islem notlarinda kimlik ve islem turu yok`() = runBlocking {
        val yeni = "90031"
        val adi = "DENEME ÜÇ"
        val y = yonetici()
        fun satir(calisan: Boolean = false) = runBlocking { y.yonetim.listele().first { it.meta?.kullanici == yeni && it.calisan == calisan } }
        val once = depo("fm-ayar").commitler.size
        var yazma = 0
        suspend fun adim(blok: suspend () -> Unit) {
            val onceki = depo("fm-ayar").ana
            blok()
            assertTrue("${++yazma}. işlem fm-ayar'a yazmadı", depo("fm-ayar").ana != onceki)
        }
        adim { y.yonetim.ekle(yeni, adi, "personel", "M2") }
        val c = Cihaz()
        adim { c.ilkGiris(yeni) }
        adim { c.oy.sifreDegistir(sifre, "Baska1234") }
        adim { y.yonetim.yerleskeAta(satir(), "M7") }
        adim { y.yonetim.rolDegistir(satir(), "yonetici") }
        adim { y.yonetim.sifreSifirla(satir()) }
        adim { y.yonetim.rolDegistir(satir(), "calisan") } // amir kaydı silinir
        adim { y.yonetim.rolDegistir(satir(calisan = true), "personel") } // yeniden eklenir
        adim { y.yonetim.sil(satir().copy(meta = null)) } // bilgisi okunamayan kayıt
        adim { y.yonetim.ekle(yeni, adi, "personel") }
        adim { y.yonetim.sil(satir()) }

        val notlar = depo("fm-ayar").commitler.values.map { it.mesaj }
        assertEquals(once + yazma, notlar.size)
        assertEquals(setOf("dis", "ayar: guncelle"), notlar.toSet()) // "dis": testin kurulumu
        val hash = FmKripto.kullaniciHash(yeni).take(8)
        for (n in gh.depolar.values.flatMap { d -> d.commitler.values.map { it.mesaj } }) {
            assertFalse(n, yeni in n || adi in n || hash in n)
        }
    }
}
