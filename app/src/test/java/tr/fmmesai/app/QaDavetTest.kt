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
class QaDavetTest {
    private val LISTE = "personel-hesaplari.json"

    @get:Rule
    val klasor = TemporaryFolder()

    /** Gradle günlüğü yalnız "Sınıf at dosya:satır" yazar; düşme iletisi ve gerçek satır dosya adı yerine konur. */
    @get:Rule
    val iletiyiGunlugeYaz = org.junit.rules.TestRule { taban, _ ->
        object : org.junit.runners.model.Statement() {
            override fun evaluate() = try {
                taban.evaluate()
            } catch (e: Throwable) {
                val satirlar = e.stackTrace.filter { it.className.startsWith("tr.fmmesai.app") }.take(4).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" }
                throw AssertionError(e.message, e).apply {
                    stackTrace = arrayOf(StackTraceElement("tr.fmmesai.app.QaDavetTest", "qa", "[${e.javaClass.simpleName}: ${e.message?.replace('\n', ' ')?.take(500)} | $satirlar]", 1))
                }
            }
        }
    }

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

    /** OkHttp 4.12, kopan havuz bağlantısında gövdesi bellekte olan PUT'u sessizce yeniden gönderir: sunucu iki kez işler. */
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

    // ---------------------------------------------------------------- yönetici tarafı

    @Test
    fun `B01 iki kez gonderilen liste yazmasi yeni daveti oldurmez`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        val s = calisanSatiri(y)
        ikiKezGonder { it.startsWith("PUT") && it.endsWith(LISTE) }
        val g = y.yonetim.sifreSifirla(s)
        val yeniPid = metalar().single().pid
        assertFalse("yeni davetin klasörü iptal işaretli", "s/$yeniPid" in kisDosyalari())
        y.kisisel.yayimla()
        assertTrue(Cihaz().davetle(g).oy.oturum!!.calisan)
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
    }

    @Test
    fun `B10 iki kez gonderilen yazmadan sonra gosterilen davet yayimdan sonra acilir`() = runBlocking {
        calisanAc()
        val y = yonetici()
        val s = calisanSatiri(y)
        ikiKezGonder { it.startsWith("PUT") && it.endsWith(LISTE) }
        val g = y.yonetim.sifreSifirla(s)
        y.kisisel.yayimla()
        assertTrue(Cihaz().davetle(g).oy.oturum!!.calisan)
    }

    /** Uygulamanın istemci ayarı (FmApp): havuzdaki bağlantı PUT alındıktan sonra kopunca istek bir kez mi gider? */
    @Test
    fun `B11 kopan havuz baglantisinda PUT yalniz bir kez gonderilir`() {
        val putlar = java.util.concurrent.atomic.AtomicInteger()
        val sunucu = java.net.ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        fun oku(g: java.io.InputStream): String? {
            val b = StringBuilder()
            while (!b.endsWith("\r\n\r\n")) { val c = g.read(); if (c < 0) return null; b.append(c.toChar()) }
            repeat(Regex("(?i)content-length: (\\d+)").find(b)?.groupValues?.get(1)?.toInt() ?: 0) { g.read() }
            return b.toString()
        }
        val is_ = Thread {
            try {
                while (true) {
                    val baglanti = sunucu.accept()
                    var ilk = true
                    while (true) {
                        val r = oku(baglanti.getInputStream()) ?: break
                        if (r.startsWith("PUT")) {
                            putlar.incrementAndGet()
                            if (!ilk) { baglanti.close(); break } // işlendi, yanıtı gitmeden bağlantı koptu
                        }
                        ilk = false
                        baglanti.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".toByteArray()); flush() }
                    }
                }
            } catch (e: IOException) {
            }
        }.apply { isDaemon = true; start() }
        val http = OkHttpClient.Builder().connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS).readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
        val url = "http://127.0.0.1:${sunucu.localPort}/x"
        http.newCall(Request.Builder().url(url).build()).execute().use { it.body!!.string() }
        try {
            http.newCall(Request.Builder().url(url).put(okhttp3.RequestBody.create("text/plain".toMediaType(), "govde")).build()).execute().close()
        } catch (e: IOException) {
        }
        sunucu.close()
        is_.join(1000)
        assertEquals(1, putlar.get())
    }

    @Test
    fun `B02 iki kez gonderilen ilk ekleme davet verir`() = runBlocking {
        val y = yonetici()
        ikiKezGonder { it.startsWith("PUT") && it.endsWith(LISTE) }
        assertNotNull(y.yonetim.ekle(kisi, "DENEME", "calisan").davet)
    }

    @Test
    fun `B03 yarida kalan davette calisan eski telefon guncel listeyi alir`() = runBlocking {
        val (c, a) = hazir()
        val y = yonetici()
        agiKes { it.startsWith("PATCH") && "/fm-kisisel/" in it }
        ileti { y.yonetim.sifreSifirla(calisanSatiri(y)) }
        kanca = null
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        a.kayitlar.kaydet(kayit("yeni", tarih = "2026-06-11"), "ekle")
        a.kisisel.yayimla()
        assertEquals(listOf("a", "yeni"), c.calisan.yil(2026).deger!!.kayitlar.map { it.id })
    }

    @Test
    fun `B04 yarida kalan davette eski telefondan giden talep amire ulasir`() = runBlocking {
        val (c, a) = hazir()
        val y = yonetici()
        agiKes { it.startsWith("PATCH") && "/fm-kisisel/" in it }
        ileti { y.yonetim.sifreSifirla(calisanSatiri(y)) }
        kanca = null
        c.calisan.gonder(duzeltme("a"))
        assertEquals("gönderildi denen talep", 1, a.kisisel.talepler().size)
    }

    @Test
    fun `B05 alti basarisiz davetten sonra eski telefon yine kapanir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        repeat(6) {
            agiKes { it.startsWith("PATCH") && "/fm-kisisel/" in it }
            ileti { y.yonetim.sifreSifirla(calisanSatiri(y)) }
            kanca = null
        }
        Cihaz().davetle(y.yonetim.sifreSifirla(calisanSatiri(y)))
        assertTrue("eski telefon kapanmalı", c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
    }

    @Test
    fun `B06 silme ve yeni davet ayni anda, silindi denen kisi kalmaz`() = runBlocking {
        calisanAc()
        val y = yonetici()
        val y2 = yonetici(yon2)
        val s = calisanSatiri(y)
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("GET") && "/fm-kisisel/git/ref/" in it }) {
                kanca = null
                runBlocking { y2.yonetim.sifreSifirla(s) }
            }
            null
        }
        val hata = try { y.yonetim.sil(s); null } catch (e: IslemHatasi) { e.message }
        assertTrue("sessizce 'silindi' denmez: kalan ${metalar().size}", hata != null || metalar().isEmpty())
    }

    @Test
    fun `B07 kisisel depo zaman asiminda amir satirlari yine gorunur`() = runBlocking {
        calisanAc()
        val y = yonetici()
        agiKes { "/fm-kisisel/" in it }
        assertEquals(4, y.yonetim.listele().count { !it.calisan })
    }

    @Test
    fun `B08 kisisel depo 404 verince herkese davet hazirlanamadi denmez`() = runBlocking {
        calisanAc()
        val y = yonetici()
        kanca = { z -> if ("/fm-kisisel/" in z.request().yolu()) yanit(z.request(), 404) else null }
        assertEquals(KullaniciDurumu.BILINMIYOR, calisanSatiri(y).durum)
    }

    @Test
    fun `B09 yarim degisimde yonetici yap denince ya yonetici olur ya hata verir`() = runBlocking {
        hazir()
        val y = yonetici()
        agiKes { it.startsWith("PUT") && it.endsWith(LISTE) }
        ileti { y.yonetim.rolDegistir(calisanSatiri(y), "personel") }
        kanca = null
        Cihaz().ilkGiris(kisi)
        val hata = try { y.yonetim.rolDegistir(calisanSatiri(y), "yonetici"); null } catch (e: IslemHatasi) { e.message }
        val kj = FmKripto.kullanicilarOku(depo("fm-ayar").oku("kullanicilar.json")!!)
        val rol = FmKripto.metaCoz(FmKripto.kaydiBul(kj, kisi)!!, k)!!.rol
        assertTrue("hata=$hata rol=$rol", hata != null || rol == "yonetici")
    }

    @Test
    fun `G01 davet yazildi yaniti kayboldu, yeni davet verilebilir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        yanitiKaybet { it.startsWith("PATCH") && "/fm-kisisel/" in it }
        assertTrue(ileti { y.yonetim.sifreSifirla(calisanSatiri(y)) }.contains("bağlantı koptu"))
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertTrue(Cihaz().davetle(y.yonetim.sifreSifirla(calisanSatiri(y))).oy.oturum!!.calisan)
    }

    @Test
    fun `G02 her adimda kopan ekleme, silme ve yetki degisimi yeniden denenince tamamlanir`() = runBlocking {
        val y = yonetici()
        val adimlar = listOf<(String) -> Boolean>(
            { it.startsWith("PUT") && it.endsWith(LISTE) },
            { it.startsWith("GET") && "/fm-kisisel/git/ref/" in it },
            { it.startsWith("POST") && "/fm-kisisel/git/trees" in it },
            { it.startsWith("POST") && "/fm-kisisel/git/commits" in it },
            { it.startsWith("PATCH") && "/fm-kisisel/" in it },
        )
        for ((n, adim) in adimlar.withIndex()) for (kayip in listOf(false, true)) {
            val sicil = "9010$n"
            if (kayip) yanitiKaybet(adim) else agiKes(adim)
            ileti { y.yonetim.ekle(sicil, "DENEME", "calisan") }
            kanca = null
            val g = if (y.yonetim.listele().any { it.calisan && it.meta?.kullanici == sicil }) y.yonetim.sifreSifirla(calisanSatiri(y, sicil))
            else y.yonetim.ekle(sicil, "DENEME", "calisan")
            val c = Cihaz().davetle(g)
            if (kayip) yanitiKaybet(adim) else agiKes(adim)
            try { y.yonetim.sil(calisanSatiri(y, sicil)) } catch (e: IslemHatasi) { }
            kanca = null
            if (y.yonetim.listele().any { it.calisan && it.meta?.kullanici == sicil }) y.yonetim.sil(calisanSatiri(y, sicil))
            assertTrue("$n $kayip", c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
            assertEquals("$n $kayip", 0, metalar().size)
            assertTrue("$n $kayip", kisDosyalari().none { it.startsWith("d/") || it.startsWith("k/") || it.startsWith("t/") })
        }
    }

    @Test
    fun `G03 amir personel yapilirken fm-ayar yaniti kaybolur`() = runBlocking {
        val y = yonetici()
        val a = Cihaz().gir(amirS)
        yanitiKaybet { it.startsWith("PATCH") && "/fm-ayar/" in it }
        ileti { y.yonetim.rolDegistir(y.yonetim.listele().first { it.meta?.kullanici == amirS }, "calisan") }
        assertTrue(a.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        val l = y.yonetim.listele().filter { it.meta?.kullanici == amirS }
        assertEquals(1, l.size)
        a.davetle(y.yonetim.sifreSifirla(l.single()))
        assertTrue(a.oy.oturum!!.calisan)
        assertEquals("", a.oy.oturum!!.k)
    }

    @Test
    fun `G04 silinen kisi ayni telefonda yeniden eklenir`() = runBlocking {
        val c = calisanAc()
        val eski = c.oy.oturum!!.pid
        val y = yonetici()
        y.yonetim.sil(calisanSatiri(y))
        val g = y.yonetim.ekle(kisi, "DENEME KİŞİ", "calisan")
        c.davetle(g, "Baskasi12")
        assertFalse(eski == c.oy.oturum!!.pid)
        y.kisisel.yayimla()
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        c.oy.tamCikis()
        ileti { c.oy.giris(kisi, sifre) }
        c.gir(kisi, "Baskasi12")
        Unit
    }

    // ---------------------------------------------------------------- personel tarafı

    @Test
    fun `C01 iptal edilmis telefonda acik kalan uygulama talebi gonderdi demez`() = runBlocking {
        val (c, _) = hazir()
        val sorumlu = c.calisan.profil().deger!!.sorumlular.first().id
        val y = yonetici()
        y.yonetim.sifreSifirla(calisanSatiri(y)) // uygulama açık; yeniden başlatılmadı
        val hata = try { c.calisan.gonder(hatirlatma(sorumlu)); null } catch (e: IslemHatasi) { e.message }
        y.kisisel.yayimla()
        assertTrue("gönderildi denen talep silindi", hata != null || kisDosyalari().any { it.startsWith("t/") })
    }

    @Test
    fun `C02 geri tusu yazma surerken basilirsa hesap yine telefona yazilir`() = runBlocking {
        val g = davetVer()
        val c = Cihaz()
        val d = c.oy.davetAc(g.davet!!, kisi, kisi)
        // Android 8-11: kök ekranda geri → Activity biter → viewModelScope iptal olur; istek sunucuda işlenir.
        var isi: kotlinx.coroutines.Job? = null
        kanca = { z ->
            if (z.request().yolu().let { it.startsWith("PUT") && "/contents/d/" in it }) {
                kanca = null
                z.proceed(z.request()).also { isi!!.cancel() }
            } else null
        }
        isi = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            c.oy.yeniSifreBelirle(d, sifre)
        }
        isi!!.start()
        isi!!.join()
        assertTrue("davet kullanılmış", ileti { Cihaz().oy.davetAc(g.davet!!, kisi, kisi) }.contains("daha önce kullanılmış"))
        assertTrue("hesap telefonda", c.kasa.icerik.keys.any { it.startsWith("personel-") })
    }

    @Test
    fun `C03 bas sifirli sicil ve sondaki bosluk daveti acar`() = runBlocking {
        val g = davetVer()
        val m = listOf("000$kisi" to kisi, kisi to "$kisi ").mapNotNull { (s, p) ->
            try { Cihaz().oy.davetAc(g.davet!!, s, p); null } catch (e: GirisHatasi) { "'$s'/'$p': ${e.message}" }
        }
        assertEquals(emptyList<String>(), m)
    }

    @Test
    fun `C04 davet beklerken yenilenen token ilk giriste alinir`() = runBlocking {
        val g = davetVer()
        gh.yetkiler["KIS2"] = gh.yetkiler.getValue("KIS")
        val m = metalar().single()
        val yol = "d/${m.pid}.json"
        val kp = FmKripto.b64Coz(m.kp)
        val dd = KisiselKurallari.davetOku(kp, yol, depo("fm-kisisel").oku(yol)!!)!!
        depo("fm-kisisel").yaz(yol, KisiselKurallari.davetZarfla(kp, yol, dd.copy(token = "KIS2"))) // PC: kisisel-token-yenile
        val c = Cihaz().davetle(g)
        assertEquals("KIS2", c.oy.oturum!!.kisisel!!.token)
    }

    @Test
    fun `G05 davet yazmasi iki kez gonderilirse hesap yine acilir`() = runBlocking {
        val g = davetVer()
        ikiKezGonder { it.startsWith("PUT") && "/contents/d/" in it }
        assertTrue(Cihaz().davetle(g).oy.oturum!!.calisan)
    }

    @Test
    fun `G06 davet adimlarinda kopma, yeniden denenince acilir`() = runBlocking {
        for (kayip in listOf(false, true)) {
            val sicil = if (kayip) kisi else baska
            val g = davetVer(sicil)
            val c = Cihaz()
            agiKes { "/fm-kisisel/" in it }
            assertTrue(ileti { c.oy.davetAc(g.davet!!, sicil, sicil) }.contains("İnternet"))
            kanca = null
            val d = c.oy.davetAc(g.davet!!, sicil, sicil)
            for (yontem in listOf("GET", "PUT")) {
                if (kayip) yanitiKaybet { it.startsWith(yontem) && "/contents/d/" in it } else agiKes { it.startsWith(yontem) && "/contents/d/" in it }
                assertTrue(ileti { c.oy.yeniSifreBelirle(d, sifre) }.contains("yeniden deneyin"))
                assertTrue(c.kasa.icerik.isEmpty())
                kanca = null
            }
            c.oy.yeniSifreBelirle(d, sifre)
            c.oy.tamCikis()
            c.gir(sicil)
        }
    }

    @Test
    fun `G07 sifre belirlerken suresi dolan davet reddedilir, kullanildi yazilmaz`() = runBlocking {
        val g = davetVer()
        val i = HesapKripto.davetCoz(g.davet!!, kisi, kisi, biber)
        val kisa = HesapKripto.davetOlustur(kisi, kisi, i.copy(son = OffsetDateTime.now().toEpochSecond() + 3), biber)
        val c = Cihaz()
        val d = c.oy.davetAc(kisa, kisi, kisi)
        Thread.sleep(5000)
        assertTrue(ileti { c.oy.yeniSifreBelirle(d, sifre) }.contains("süresi doldu"))
        assertTrue(c.kasa.icerik.isEmpty())
        assertEquals(KullaniciDurumu.ILK_GIRIS_BEKLENIYOR, calisanSatiri(yonetici()).durum)
    }

    @Test
    fun `G08 ayni telefonda iki personelden biri iptal edilince oteki etkilenmez`() = runBlocking {
        val c = calisanAc()
        c.oy.tamCikis()
        c.davetle(davetVer(baska), "Baskasi12")
        val y = yonetici()
        y.yonetim.sil(calisanSatiri(y))
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        c.oy.tamCikis()
        assertTrue(ileti { c.oy.giris(kisi, sifre) }.contains("kapatıldı"))
        assertNull(c.oy.oturum)
        c.gir(baska, "Baskasi12")
        assertEquals(1, c.kasa.icerik.keys.count { it.startsWith("personel-") })
    }

    @Test
    fun `G09 personelken amir olan kisinin telefonunda personel izi kalmaz`() = runBlocking {
        val (c, _) = hazir()
        c.calisan.yil(2026)
        val o = c.oy.oturum!!
        val y = yonetici()
        y.yonetim.rolDegistir(calisanSatiri(y), "personel")
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        c.ilkGiris(kisi)
        assertEquals("personel", c.oy.oturum!!.rol)
        assertNull(c.oy.oturum!!.kp)
        val iz = c.kasa.icerik.values.joinToString() + c.dizin.walk().filter { it.isFile }.joinToString { it.name + it.readText() }
        assertFalse(iz.contains(o.kp!!) || iz.contains(o.pid!!))
    }

    @Test
    fun `G10 amirin gonderilmemis kuyrugu personel girisinden sonra gonderilmez`() = runBlocking {
        val a = Cihaz().gir(amirS)
        gh.agYok = true
        a.kayitlar.kaydet(kayit("kuyruk"), "ekle")
        gh.agYok = false
        val y = yonetici()
        val g = y.yonetim.rolDegistir(y.yonetim.listele().first { it.meta?.kullanici == amirS }, "calisan")!!
        a.oy.baslangicKontrolu()
        a.davetle(g)
        a.kayitlar.yenidenYukle()
        assertTrue(a.kayitlar.kuyruk.value.isEmpty() && a.yerel.kuyrukOku().isEmpty())
        assertFalse(a.kasa.icerik.values.any { it.contains(FmKripto.b64(k)) || it.contains("\"ANA\"") })
    }

    // ---------------------------------------------------------------- eski sürüm ve mevcut akış

    @Test
    fun `G11 1_0_11 oturumu ve kuyrugu guncellemeden sonra durur`() = runBlocking {
        val a = Cihaz()
        a.kasa.yaz("oturum", """{"kullanici":"$amirS","ad":"DENEME AMİR","rol":"personel","k":"${FmKripto.b64(k)}","token":"ANA",
            "veriRepo":"s/fm-veri","h":"${FmKripto.kullaniciHash(amirS)}","ayarRepo":"s/fm-ayar","metaYerleske":"M2"}""")
        a.yerel.sonKullanici = amirS
        a.yerel.kuyrukYaz(listOf(tr.fmmesai.app.veri.KuyrukOgesi("ekle", kayit("eski"), amirS)))
        a.kayitlar.yenidenYukle()
        gh.agYok = true
        assertTrue((a.oy.baslangicKontrolu() as BaslangicSonucu.Hazir).cevrimdisi)
        gh.agYok = false
        assertTrue(a.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        a.oy.oturumuUnut()
        a.gir(amirS)
        assertEquals(1, a.yerel.kuyrukOku().size)
        assertEquals(1, a.kayitlar.kuyruguGonder().gonderilen)
        assertNotNull(depo("fm-veri").oku("kayitlar/2026-06/$amirS.json"))
    }

    @Test
    fun `G12 kisisel depo yokken amir girisi tek ek istek yapar`() = runBlocking {
        depo("fm-veri").yaz(LISTE, null)
        gh.istekler.clear()
        val a = Cihaz().gir(amirS)
        assertEquals(gh.istekler.toString(), 3, gh.istekler.size)
        gh.istekler.clear()
        a.oy.baslangicKontrolu()
        assertEquals(gh.istekler.toString(), 3, gh.istekler.size)
    }

    @Test
    fun `D01 hesap listesi istegine JSON olmayan 200 yaniti amiri disarida birakmaz`() = runBlocking {
        val a = Cihaz().gir(amirS)
        kanca = { z ->
            if (z.request().url.encodedPath.endsWith(LISTE)) Response.Builder().request(z.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("<html>vekil sunucu</html>".toResponseBody("text/html".toMediaType())).build() else null
        }
        assertTrue(a.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        Cihaz().gir(amirS)
        Unit
    }

    @Test
    fun `G13 hesap listesi her hata kodunda amir girisini durdurmaz`() = runBlocking {
        for (kod in listOf(401, 403, 404, 409, 500)) {
            kanca = { z -> if (z.request().url.encodedPath.endsWith(LISTE)) yanit(z.request(), kod) else null }
            val a = Cihaz().gir(amirS)
            assertTrue("$kod", a.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        }
        agiKes { it.endsWith(LISTE) }
        assertTrue(Cihaz().gir(amirS).oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
    }

    // ---------------------------------------------------------------- manifest

    /** Birleşik manifest (derlemenin ürettiği). Bulunamazsa düşer. */
    private fun manifest(): String = File("build/intermediates").walk()
        .filter { it.name == "AndroidManifest.xml" && "debug" in it.path && "merged_manifest" in it.path && "ndroidTest" !in it.path }
        .firstOrNull()?.readText()?.replace(Regex("(?s)<!--.*?-->"), "") ?: error("birleşik manifest yok: " + File("build/intermediates").list()?.joinToString())

    @Test
    fun `G14 manifest izinleri ve ozellikleri`() {
        val m = manifest()
        val izin = Regex("<uses-permission[^>]*name=\"([^\"]+)\"").findAll(m).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.CAMERA"),
            izin.filterNot { it.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }.toSet(),
        )
        for (f in Regex("<uses-feature[^>]*>").findAll(m)) assertTrue(f.value, "required=\"false\"" in f.value)
        val okuyucu = Regex("<activity[^>]*CaptureActivity[^>]*>").find(m)!!.value
        assertFalse(okuyucu, "exported=\"true\"" in okuyucu)
    }

    @Test
    fun `D02 cihazdan cihaza aktarim kapali`() {
        assertTrue("allowBackup=false Android 12+ aktarımını kapatmaz", "dataExtractionRules" in manifest())
    }
}
