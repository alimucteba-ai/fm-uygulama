package tr.fmmesai.app

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tr.fmmesai.app.kripto.CihazKasasi
import tr.fmmesai.app.veri.AyarDeposu
import tr.fmmesai.app.veri.BaslangicSonucu
import tr.fmmesai.app.veri.GirisSonucu
import tr.fmmesai.app.veri.GitHubIstemci
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.KayitDeposu
import tr.fmmesai.app.veri.KuyrukOgesi
import tr.fmmesai.app.veri.YerelDepo
import tr.fmmesai.app.veri.fmJson
import java.io.File
import java.io.IOException

/** Yayınlanmış her sürümün kendi koduyla: ayar deposu değişirken / okunamazken bekleyen kayıt durur ve gönderilir. */
class GecisTesti {
    @get:Rule
    val klasor = TemporaryFolder()

    private val f = fmJson.parseToJsonElement(File(System.getenv("GECIS_JSON")!!).readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
    private val gh = SahteGitHub()

    /** fm-ayar isteklerine verilecek hata kodu; -1: ağ yok. */
    private var ayarKodu = 0
    private val istemci = gh.istemci.newBuilder().apply {
        interceptors().add(0, Interceptor { z ->
            if (ayarKodu != 0 && "/fm-ayar/" in z.request().url.encodedPath) {
                if (ayarKodu < 0) throw IOException("ağ yok")
                Response.Builder().request(z.request()).protocol(Protocol.HTTP_1_1).code(ayarKodu).message("x")
                    .body("{}".toResponseBody("application/json".toMediaType())).build()
            } else z.proceed(z.request())
        })
    }.build()

    private inner class Telefon {
        val context = SahteContext(klasor.newFolder())
        val yerel = YerelDepo(context)
        val kasa = CihazKasasi(context)

        /** Uygulamanın kapanıp yeniden açılması: yalnız diskteki kalır. */
        inner class Uygulama {
            val github = GitHubIstemci(istemci)
            val oy = oturumYoneticisi(github, AyarDeposu(github, yerel), kasa, yerel)
            val kayitlar = KayitDeposu(github, yerel) { oy.oturum }
        }

        fun girisli() = apply { runBlocking { assertTrue(Uygulama().oy.giris("90002", "Deneme123") is GirisSonucu.Tamam) } }
        fun bekleyenli() = apply { girisli(); yerel.kuyrukYaz(listOf(KuyrukOgesi("ekle", kayit, "90002"))) }
        fun bekleyen() = yerel.kuyrukOku().size
    }

    private val kayit = Kayit(
        "deneme-1", "M2", "90011", "DENEME", "2026-06-10", "16:30", "20:30", false, 240, "Ücret", "uydurma",
        "90002", "DENEME AMİR", "2026-06-10T21:00:00+03:00", "2026-06-10T21:00:00+03:00", "90002",
    )

    private fun ayarDeposu(kullanicilar: String?, erisim: String?) = gh.Depo(true).apply {
        yaz("README.md", "x${System.nanoTime()}")
        kullanicilar?.let { yaz("kullanicilar.json", it) }
        erisim?.let { yaz("erisim.enc", it) }
    }

    private fun gonderildi() = gh.depolar.getValue("s/fm-veri").oku("kayitlar/2026-06/90002.json")?.contains("deneme-1") == true

    @Before
    fun kur() {
        gh.depolar["s/fm-veri"] = gh.Depo(false).apply { yaz("README.md", "x") }
        gh.depolar["s/fm-ayar"] = ayarDeposu(f["tam"], f["erisim"])
        gh.yetkiler["ANA"] = setOf("s/fm-ayar", "s/fm-veri")
    }

    /** Sorun sürerken: oturum açık, kayıt duruyor ve gönderilebiliyor. */
    private fun oturumVeKayitDurur(ad: String, telefon: Telefon) = runBlocking {
        val u = telefon.Uygulama()
        assertTrue("$ad: oturum kapandı", u.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        assertEquals("$ad: bekleyen", 1, telefon.bekleyen())
        u.kayitlar.yenidenYukle()
        u.kayitlar.kuyruguGonder()
        assertEquals("$ad: gönderim", 0, telefon.bekleyen())
        assertTrue("$ad: fm-veri'de yok", gonderildi())
    }

    @Test
    fun `depo yokken`() {
        val t = Telefon().bekleyenli()
        gh.depolar.remove("s/fm-ayar")
        oturumVeKayitDurur("404", t)
    }

    @Test
    fun `depo bosken`() {
        val t = Telefon().bekleyenli()
        gh.depolar["s/fm-ayar"] = ayarDeposu(null, null)
        oturumVeKayitDurur("boş depo", t)
    }

    @Test fun `401`() = kodlu(401)
    @Test fun `403`() = kodlu(403)
    @Test fun `409`() = kodlu(409)
    @Test fun `429`() = kodlu(429)
    @Test fun `500`() = kodlu(500)
    @Test fun `ag yok`() = kodlu(-1)

    private fun kodlu(kod: Int) {
        val t = Telefon().bekleyenli()
        ayarKodu = kod
        oturumVeKayitDurur("kod $kod", t)
    }

    @Test
    fun `kullanici dosyasi bos ya da bozuk`() {
        for (metin in listOf("", "{bozuk")) {
            kur()
            val t = Telefon().bekleyenli()
            gh.depolar["s/fm-ayar"] = ayarDeposu(metin, f["erisim"])
            oturumVeKayitDurur("kullanicilar '$metin'", t)
        }
    }

    @Test
    fun `token yeni depoya yazamiyorken`() {
        val t = Telefon().bekleyenli()
        gh.yetkiler["ANA"] = setOf("s/fm-veri")
        oturumVeKayitDurur("yazma yetkisi yok", t)
    }

    /** Aynı dosyalarla yeni depo: açık oturum, bekleyen kayıt ve başka telefonda yeni giriş. */
    @Test
    fun `ayni dosyalarla yeni depo`() {
        val t = Telefon().bekleyenli()
        gh.depolar["s/fm-ayar"] = ayarDeposu(f["tam"], f["erisim"])
        oturumVeKayitDurur("yeni depo", t)
        Telefon().girisli()
    }

    /** Oturum kapanır ama kayıt silinmez; aynı kişi girince gönderilir. */
    @Test
    fun `erisim dosyasi bozuksa oturum kapanir kayit kalir`() = runBlocking {
        val t = Telefon().bekleyenli()
        gh.depolar["s/fm-ayar"] = ayarDeposu(f["tam"], "{bozuk")
        assertTrue(t.Uygulama().oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertEquals(1, t.bekleyen())
        kur()
        t.girisli()
        oturumVeKayitDurur("yeniden giriş", t)
    }

    /** Bilinen TEK silme yolu: geçerli listede kişinin kaydı yok. Geçişte böyle bir liste hiç yayımlanmamalı. */
    @Test
    fun `gecerli listede kisi yoksa kayit silinir`() = runBlocking {
        val t = Telefon().bekleyenli()
        gh.depolar["s/fm-ayar"] = ayarDeposu(f["kisisiz"], f["erisim"])
        assertTrue(t.Uygulama().oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertEquals(0, t.bekleyen())
    }
}
