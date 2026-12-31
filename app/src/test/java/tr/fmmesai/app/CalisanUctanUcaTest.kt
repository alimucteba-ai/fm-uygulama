package tr.fmmesai.app

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
import tr.fmmesai.app.kripto.DavetIcerigi
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesaplarDosyasi
import tr.fmmesai.app.kripto.KisiselErisim
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.kripto.KullanicilarDosyasi
import tr.fmmesai.app.ui.davetMesaji
import tr.fmmesai.app.veri.AyarDeposu
import tr.fmmesai.app.veri.AyarKurallari
import tr.fmmesai.app.veri.AyarKurallari.KullaniciDurumu
import tr.fmmesai.app.veri.BaslangicSonucu
import tr.fmmesai.app.veri.CalisanDepo
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.GeciciGiris
import tr.fmmesai.app.veri.GelenTalep
import tr.fmmesai.app.veri.GirisHatasi
import tr.fmmesai.app.veri.GirisSonucu
import tr.fmmesai.app.veri.GitHubIstemci
import tr.fmmesai.app.veri.HesapDeposu
import tr.fmmesai.app.veri.IslemHatasi
import tr.fmmesai.app.veri.KayitDeposu
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.KaydetDurumu
import tr.fmmesai.app.veri.KisiselDepo
import tr.fmmesai.app.veri.KisiselKurallari
import tr.fmmesai.app.veri.KullaniciYonetimi
import tr.fmmesai.app.veri.OturumYoneticisi
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.PersonelDosyasi
import tr.fmmesai.app.veri.Talep
import tr.fmmesai.app.veri.TalepKurallari
import tr.fmmesai.app.veri.YerelDepo
import tr.fmmesai.app.veri.fmJson
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * TASARIM §12 uçtan uca: gerçek veri katmanı + bellek içi GitHub. Bütün kişiler, siciller ve anahtarlar uydurmadır.
 * Cihaz = bir telefon (ayrı kasa ve ayrı klasör).
 */
class CalisanUctanUcaTest {

    @get:Rule
    val klasor = TemporaryFolder()

    private val gh = SahteGitHub()
    private val biber = "sahte-biber"
    private val k = ByteArray(32) { it.toByte() }
    private var bugun: LocalDate = LocalDate.of(2026, 6, 15)

    private val yoneticiSicil = "90001"
    private val amirSicil = "90002"
    private val amir7Sicil = "90003"
    private val kisi = "90011"
    private val baska = "90012"
    private val sifre = "Deneme123"

    private inner class Cihaz {
        val dizin = klasor.newFolder()
        val yerel = YerelDepo(SahteContext(dizin))
        val kasa = BellekKasa()
        val github = GitHubIstemci(gh.istemci)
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

    private fun amirKaydi(sicil: String, ad: String, rol: String, hat: String?): Pair<String, KullaniciMeta> = sicil to KullaniciMeta(sicil, ad, rol, hat)

    /** PC'nin kisisel-kur / kisisel-token-yenile işi. */
    private fun kisiselKur(token: String = "KIS") {
        val yeni = HesapKripto.erisimSifrele(k, KisiselErisim(token, "s/fm-kisisel"))
        val eski = depo("fm-veri").oku("personel-hesaplari.json")?.let { HesapKripto.oku(it) }
        depo("fm-veri").yaz("personel-hesaplari.json", HesapKripto.yaz(eski?.copy(erisim = yeni) ?: HesaplarDosyasi(erisim = yeni)))
    }

    private fun hesapListesi() = HesapKripto.oku(depo("fm-veri").oku("personel-hesaplari.json")!!)

    private fun erisimYaz() {
        val duz = buildJsonObject {
            put("token", "ANA")
            put("veri_repo", "s/fm-veri")
            put("ayar_repo", "s/fm-ayar")
        }
        val (iv, ct) = FmKripto.sifrele(k, duz.toString())
        depo("fm-ayar").yaz("erisim.enc", buildJsonObject { put("surum", 1); put("iv", iv); put("ct", ct) }.toString())
    }

    private fun depo(ad: String) = gh.depolar.getValue("s/$ad")

    @Before
    fun kur() {
        for ((ad, acik) in listOf("fm-ayar" to true, "fm-veri" to false, "fm-kisisel" to false)) {
            gh.depolar["s/$ad"] = gh.Depo(acik).apply { yaz("README.md", "x") }
        }
        gh.yetkiler["ANA"] = setOf("s/fm-ayar", "s/fm-veri")
        gh.yetkiler["KIS"] = setOf("s/fm-kisisel")
        val kayitlar = listOf(
            amirKaydi(yoneticiSicil, "DENEME YÖNETİCİ", "yonetici", null),
            amirKaydi(amirSicil, "DENEME AMİR İKİ", "personel", "M2"),
            amirKaydi(amir7Sicil, "DENEME AMİR YEDİ", "personel", "M7"),
        ).map { (s, m) ->
            val gecici = FmKripto.geciciKayit(s, s, k, m, biber, OffsetDateTime.now())
            FmKripto.kaliciKayit(gecici, s, k, sifre, OffsetDateTime.now())
        }
        depo("fm-ayar").yaz("kullanicilar.json", FmKripto.yazJson.encodeToString(KullanicilarDosyasi.serializer(), KullanicilarDosyasi(2, kayitlar)))
        erisimYaz()
        kisiselKur()
        depo("fm-veri").yaz(
            "personel.json",
            fmJson.encodeToString(PersonelDosyasi.serializer(), PersonelDosyasi(personel = listOf(
                Personel(kisi, "DENEME KİŞİ", "M2"), Personel(baska, "DENEME BAŞKA", "M2"), Personel(amirSicil, "DENEME AMİR İKİ", "M2"),
            ))),
        )
    }

    private fun kayit(id: String, sicil: String = kisi, tarih: String = "2026-06-10", bas: String = "16:30", bit: String = "21:00", giren: String = amirSicil) = Kayit(
        id, "M2", sicil, "DENEME", tarih, bas, bit, FmKurallari.ertesiGun(bas, bit), FmKurallari.sureDk(bas, bit),
        "Ücret", "arıza", giren, "DENEME AMİR İKİ", FmKurallari.simdi(), FmKurallari.simdi(), giren,
    )

    private fun duzeltme(kayitId: String, tarih: String = "2026-06-10", bit: String = "20:30") = Talep(
        id = TalepKurallari.duzeltmeKimligi(kayitId), tur = TalepKurallari.DUZELTME, kayitId = kayitId, tarih = tarih,
        baslangic = "16:30", bitis = bit, aciklama = "erken çıktım", olusturma = FmKurallari.simdi(),
    )

    private fun hatirlatma(sorumlu: String, no: Int = 1, tarih: String = "2026-06-12", bas: String = "17:00", bit: String = "19:00") = Talep(
        id = "h-$no", tur = TalepKurallari.HATIRLATMA, tarih = tarih, baslangic = bas, bitis = bit, aciklama = "listede yok",
        sorumluId = sorumlu, sorumluAd = "x", olusturma = FmKurallari.simdi(),
    )

    private fun hataBekle(parca: String, blok: suspend () -> Unit) {
        try {
            runBlocking { blok() }
        } catch (e: Exception) {
            assertTrue("${e.message} içinde '$parca' yok", (e is IslemHatasi || e is GirisHatasi) && e.message!!.contains(parca))
            return
        }
        fail("hata bekleniyordu: $parca")
    }

    private fun yonetici() = Cihaz().gir(yoneticiSicil)

    private fun davetVer(sicil: String = kisi, y: Cihaz = yonetici()): GeciciGiris = runBlocking {
        y.yonetim.ekle(sicil, "DENEME KİŞİ", "calisan").also { assertEquals(sicil, it.geciciSifre) }
    }

    private fun yeniDavet(y: Cihaz, sicil: String = kisi): GeciciGiris = runBlocking {
        y.yonetim.sifreSifirla(y.yonetim.listele().first { it.calisan && it.meta?.kullanici == sicil })
    }

    /** Yönetici davet verir, personel kendi telefonunda açar. */
    private fun calisanAc(sicil: String = kisi): Cihaz = Cihaz().davetle(davetVer(sicil))

    // ------------------------------------------------------------------ giriş ve gizlilik

    @Test
    fun `ilk giris, sifre belirleme, kendi kayitlari`() = runBlocking {
        val c = calisanAc()
        val amir = Cihaz().gir(amirSicil)
        amir.kayitlar.kaydet(kayit("a"), "ekle")
        amir.kayitlar.kaydet(kayit("b", sicil = baska), "ekle")
        assertEquals(2, amir.kisisel.yayimla() - 1) // profil + iki yıl
        assertEquals(listOf("a"), c.calisan.yil(2026).deger!!.kayitlar.map { it.id })
        assertEquals(emptyList<String>(), c.calisan.yil(2025).deger!!.kayitlar.map { it.id })
        assertEquals("değişiklik yoksa yazma yok", 0, amir.kisisel.yayimla())
        // sıra: önce hattın amiri, sonra yönetici; M7 amiri yok
        assertEquals(listOf("DENEME AMİR İKİ", "DENEME YÖNETİCİ"), c.calisan.profil().deger!!.sorumlular.map { it.ad })
        // çıkıştan sonra aynı telefonda kendi şifresiyle, internet olmadan da girilir; sicil artık şifre değil
        c.oy.tamCikis()
        assertTrue(c.dizin.walk().none { it.isFile && "2026.json" in it.name })
        gh.agYok = true
        hataBekle("şifre hatalı") { c.oy.giris(kisi, kisi) }
        c.gir(kisi)
        c.oy.sifreDegistir(sifre, "Yenisi456")
        c.oy.tamCikis()
        hataBekle("şifre hatalı") { c.oy.giris(kisi, sifre) }
        c.gir(kisi, "Yenisi456")
        gh.agYok = false
        // hesap yalnız kendi telefonundadır
        hataBekle("şifre hatalı") { Cihaz().oy.giris(kisi, "Yenisi456") }
        Unit
    }

    @Test
    fun `calisan cihazindaki sirlar baska hicbir seyi acmaz`() = runBlocking {
        val c = calisanAc()
        val d = calisanAc(baska)
        val amir = Cihaz().gir(amirSicil)
        amir.kayitlar.kaydet(kayit("b", sicil = baska), "ekle")
        amir.kisisel.yayimla()
        gh.istekler.clear()
        c.oy.baslangicKontrolu()
        c.calisan.profil(); c.calisan.yil(2026); c.calisan.talepler()
        val o = c.oy.oturum!!
        // ağ: yalnız kendi klasörü ve davet dosyası; ana token ve fm-veri/erisim.enc hiç istenmez
        assertTrue(gh.istekler.isNotEmpty())
        for (i in gh.istekler) {
            assertTrue("$i", i.token == "KIS" || i.token == null)
            assertTrue("$i", i.repo == "s/fm-kisisel" && o.pid!! in i.yol)
        }
        assertEquals("", o.k); assertEquals("", o.token); assertEquals("", o.veriRepo)
        // cihazda duran her şey (kasa + dosyalar): K, ana token, başkasının bilgisi yok
        val dosyalar = c.dizin.walk().filter { it.isFile }.toList()
        assertTrue("önbellek yazılmış olmalı", dosyalar.any { "2026.json" in it.name })
        val iz = c.kasa.icerik.values.joinToString() + dosyalar.joinToString { it.name + it.readText() }
        for (gizli in listOf(FmKripto.b64(k), "\"ANA\"", baska, "DENEME BAŞKA", d.oy.oturum!!.pid!!)) assertFalse(gizli, iz.contains(gizli))
        // şifreli dosyalar kişinin anahtarıyla açılmaz
        val kp = FmKripto.b64Coz(o.kp!!)
        val kis = depo("fm-kisisel")
        val baskaPid = d.oy.oturum!!.pid!!
        for (yol in kis.dosyalar().keys.filter { baskaPid in it }) assertNull(yol, HesapKripto.zarfAc(kp, yol, kis.oku(yol)!!))
        val kendiYolu = "k/${o.pid}/2026.json"
        assertNotNull(HesapKripto.zarfAc(kp, kendiYolu, kis.oku(kendiYolu)!!))
        assertNull("başka yola taşınan dosya açılmaz", HesapKripto.zarfAc(kp, "k/${o.pid}/2025.json", kis.oku(kendiYolu)!!))
        for (h in hesapListesi().hesaplar) assertNull(HesapKripto.metaCoz(h, kp))
        assertNull(HesapKripto.erisimCoz(hesapListesi().erisim, kp))
        try {
            FmKripto.erisimCoz(FmKripto.erisimDosyasiOku(depo("fm-ayar").oku("erisim.enc")!!), kp)
            fail("erisim.enc açıldı")
        } catch (e: Exception) {
            // beklenen
        }
        // token fm-veri'ye erişemez; veri katmanı calisan'ı reddeder
        for (y in listOf("personel.json", "personel-hesaplari.json")) assertNull(c.github.dosyaOku(o.kisisel!!.token, "s/fm-veri", y))
        hataBekle("yetkiniz yok") { c.kayitlar.personelGetir() }
        hataBekle("yetkiniz yok") { c.kayitlar.kaydet(kayit("z"), "ekle") }
        hataBekle("yöneticiler") { c.yonetim.listele() }
        assertEquals(0, c.kisisel.yayimla())
        // kişisel depoda açık metin yok: içerik, dosya adları ve commit iletileri
        val acik = kis.bloblar.values.joinToString() + kis.commitler.values.joinToString { it.mesaj } + kis.dosyalar().keys.joinToString()
        for (g in listOf(kisi, baska, "DENEME")) assertFalse(acik.contains(g))
    }

    @Test
    fun `eski surum ve web personel hesabini gormez`() = runBlocking {
        val ayarOnce = depo("fm-ayar").let { it.ana to it.dosyalar() }
        val veriOnce = depo("fm-veri").dosyalar().keys
        calisanAc()
        yonetici().kisisel.yayimla()
        // açık depoya hiçbir şey yazılmaz; fm-veri'de eski sürümlerin okuduğu yollara yeni dosya girmez
        assertEquals(ayarOnce, depo("fm-ayar").let { it.ana to it.dosyalar() })
        assertEquals(veriOnce, depo("fm-veri").dosyalar().keys)
        assertTrue(gh.istekler.none { it.token == null && it.repo != "s/fm-ayar" })
        // 1.0.11 ve web yalnız fm-ayar'a bakar: kayıt yok → giriş hatalı, amir yetkisi yok
        val kj = depo("fm-ayar").oku("kullanicilar.json")!!
        assertNull(FmKripto.kaydiBul(FmKripto.kullanicilarOku(kj), kisi))
        for (s in listOf(kisi, sifre)) try {
            FmKripto.girisCoz(kj, depo("fm-ayar").oku("erisim.enc")!!, kisi, s, biber, OffsetDateTime.now())
            fail("eski giriş açıldı")
        } catch (e: tr.fmmesai.app.kripto.KriptoHatasi) {
            assertEquals(tr.fmmesai.app.kripto.KriptoHataTuru.HATALI_SIFRE, e.tur)
        }
    }

    @Test
    fun `kisisel depo kurulmadan mevcut kullanicilar etkilenmez`() = runBlocking {
        depo("fm-veri").yaz("personel-hesaplari.json", null)
        gh.depolar.remove("s/fm-kisisel")
        val y = yonetici()
        assertNull(y.oy.oturum!!.kisisel)
        assertEquals(3, y.yonetim.listele().size)
        hataBekle("Kişisel depo kurulmadı") { y.yonetim.ekle(kisi, "DENEME", "calisan") }
        y.yonetim.ekle("90020", "DENEME YENİ", "personel")
        assertEquals(KaydetDurumu.GONDERILDI, y.kayitlar.kaydet(kayit("a"), "ekle").durum)
        gh.istekler.clear()
        assertEquals(0, y.kisisel.yayimla())
        assertTrue(y.kisisel.talepler().isEmpty())
        assertTrue(gh.istekler.isEmpty())
        hataBekle("şifre hatalı") { Cihaz().oy.giris("99999", "x") }
        // kurulum sonradan yapılınca açık oturum yeni erişimi alır
        gh.depolar["s/fm-kisisel"] = gh.Depo(false).apply { yaz("README.md", "x") }
        kisiselKur()
        assertNotNull(y.yonetim.ekle(kisi, "DENEME", "calisan").davet)
        assertNotNull(y.oy.oturum!!.kisisel)
    }

    // ------------------------------------------------------------------ hesap yönetimi

    @Test
    fun `yeni davet eski daveti ve telefonu gecersiz kilar, talepler tasinir`() = runBlocking {
        val (c, amir, y) = kur1()
        c.calisan.gonder(duzeltme("a"))
        val once = c.oy.oturum!!
        val g = yeniDavet(y)
        assertEquals(KullaniciDurumu.ILK_GIRIS_BEKLENIYOR, y.yonetim.listele().single { it.calisan }.durum)
        // eski telefon: oturum, hesap ve veri kalkar; eski şifre de açmaz
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertNull(c.oy.oturum)
        assertTrue(c.kasa.icerik.isEmpty())
        assertTrue(c.dizin.walk().none { it.isFile && once.pid!! in it.name })
        hataBekle("şifre hatalı") { c.oy.giris(kisi, sifre) }
        // yeni telefon: yeni anahtar ve klasör, talep duruyor
        val yeni = Cihaz().davetle(g)
        assertFalse(once.kp == yeni.oy.oturum!!.kp || once.pid == yeni.oy.oturum!!.pid)
        assertEquals(TalepKurallari.ACIK, yeni.calisan.talepler().deger.single().durum)
        assertEquals(1, amir.kisisel.talepler().count { it.bekliyor })
        assertEquals(listOf("s/${once.pid}"), depo("fm-kisisel").dosyalar().keys.filter { once.pid!! in it })
        val satir = y.yonetim.listele().single { it.calisan }
        assertEquals(KullaniciDurumu.AKTIF, satir.durum)
        y.yonetim.yerleskeAta(satir, "M7")
        y.kisisel.yayimla()
        assertEquals(listOf("DENEME AMİR YEDİ", "DENEME YÖNETİCİ"), yeni.calisan.profil().deger!!.sorumlular.map { it.ad })
        // yerleşke üçüncü davette de kalır
        Cihaz().davetle(yeniDavet(y))
        assertEquals("M7", y.yonetim.listele().single { it.calisan }.meta!!.yerleske)
    }

    @Test
    fun `davet yalniz bir kez ve yalniz sahibince acilir`() = runBlocking {
        val g = davetVer()
        val b = davetVer(baska)
        val c = Cihaz()
        hataBekle("size ait değil") { c.oy.davetAc(b.davet!!, kisi, kisi) }
        hataBekle("size ait değil") { c.oy.davetAc(g.davet!!, kisi, "90099") }
        hataBekle("size ait değil") { c.oy.davetAc(g.davet!!, "90099", kisi) }
        hataBekle("eksik veya bozuk") { c.oy.davetAc(g.davet!!.dropLast(1), kisi, kisi) }
        hataBekle("eksik veya bozuk") { c.oy.davetAc("merhaba", kisi, kisi) }
        val bozuk = g.davet!!.let { it.take(60) + (if (it[60] == 'A') 'B' else 'A') + it.drop(61) }
        hataBekle("size ait değil") { c.oy.davetAc(bozuk, kisi, kisi) }
        assertTrue("başarısız deneme iz bırakmaz", c.kasa.icerik.isEmpty() && c.dizin.walk().none { it.isFile })
        // mesajlaşma uygulaması satırları bölmüş olabilir
        val bolunmus = "Selam\n" + g.davet!!.chunked(40).joinToString("\n") + "\nkolay gelsin"
        c.oy.yeniSifreBelirle(c.oy.davetAc(bolunmus, kisi, kisi), sifre)
        assertEquals(kisi, c.oy.oturum!!.kullanici)
        hataBekle("daha önce kullanılmış") { Cihaz().oy.davetAc(g.davet!!, kisi, kisi) }
        hataBekle("daha önce kullanılmış") { c.oy.davetAc(g.davet!!, kisi, kisi) }
        c.gir(kisi)
        Unit
    }

    @Test
    fun `iki telefon ayni daveti acarsa yalniz ilki tamamlar`() = runBlocking {
        val g = davetVer()
        val c = Cihaz(); val d = Cihaz()
        val c1 = c.oy.davetAc(g.davet!!, kisi, kisi)
        val d1 = d.oy.davetAc(g.davet!!, kisi, kisi)
        c.oy.yeniSifreBelirle(c1, sifre)
        hataBekle("daha önce kullanılmış") { d.oy.yeniSifreBelirle(d1, sifre) }
        assertNull(d.oy.oturum)
        assertTrue(d.kasa.icerik.isEmpty())
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
    }

    @Test
    fun `eski, iptal edilmis ve suresi dolmus davet`() = runBlocking {
        val y = yonetici()
        val g1 = davetVer(y = y)
        val acik = Cihaz()
        val yarim = acik.oy.davetAc(g1.davet!!, kisi, kisi)
        val g2 = yeniDavet(y)
        hataBekle("iptal edilmiş") { Cihaz().oy.davetAc(g1.davet!!, kisi, kisi) }
        hataBekle("iptal edilmiş") { acik.oy.yeniSifreBelirle(yarim, sifre) }
        y.yonetim.sil(y.yonetim.listele().single { it.calisan })
        hataBekle("iptal edilmiş") { Cihaz().oy.davetAc(g2.davet!!, kisi, kisi) }
        val o = y.oy.oturum!!.kisisel!!
        val eski = HesapKripto.davetOlustur(kisi, kisi, DavetIcerigi("p", FmKripto.b64(HesapKripto.yeniKp()), o.token, o.kisiselRepo, 1), biber)
        hataBekle("süresi dolmuş") { Cihaz().oy.davetAc(eski, kisi, kisi) }
    }

    @Test
    fun `davet ve ilk sifre hicbir yerde kalmaz`() = runBlocking {
        val y = yonetici()
        val g = davetVer(y = y)
        val c = Cihaz().davetle(g)
        val govde = g.davet!!.removePrefix("FMDAVET1.").removeSuffix(".")
        for (x in listOf(y, c)) {
            val iz = x.kasa.icerik.values.joinToString() + x.dizin.walk().filter { it.isFile }.joinToString { it.name + it.readText() }
            assertFalse(iz.contains(govde))
        }
        for (r in gh.depolar.values) assertTrue(r.bloblar.values.none { it.contains(govde) } && r.commitler.values.none { it.mesaj.contains(govde) })
        // davetin içinde kimin olduğu yazmaz; mesaj da söylemez
        val i = HesapKripto.davetCoz(g.davet!!, kisi, kisi, biber)
        assertFalse(HesapKripto.json.encodeToString(DavetIcerigi.serializer(), i).contains(kisi))
        assertFalse(davetMesaji(g.davet!!, "https://ornek").replace(g.davet!!, "").contains(kisi))
        // kişinin şifresi ve K telefonda yok
        assertFalse(c.kasa.icerik.values.any { it.contains(sifre) || it.contains(FmKripto.b64(k)) })
    }

    @Test
    fun `kare kod davetin aynisini verir`() {
        val davet = davetVer().davet!!
        val m = tr.fmmesai.app.ui.kareKodMatrisi(davet)
        val piksel = IntArray(m.width * 4 * m.height * 4) { n ->
            val x = n % (m.width * 4) / 4
            val y = n / (m.width * 4) / 4
            if (m[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val kaynak = com.google.zxing.RGBLuminanceSource(m.width * 4, m.height * 4, piksel)
        val okunan = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(kaynak)))
        assertEquals(davet, okunan.text)
    }

    @Test
    fun `yenilenen kisisel token acilista alinir`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        gh.yetkiler["KIS2"] = gh.yetkiler.getValue("KIS")
        // PC'nin kisisel-token-yenile işi: liste ve her davet dosyası; sonra eski token GitHub'da silinir
        kisiselKur("KIS2")
        val o = c.oy.oturum!!
        val yol = KisiselKurallari.davetYolu(o.pid!!)
        val kp = FmKripto.b64Coz(o.kp!!)
        val dd = KisiselKurallari.davetOku(kp, yol, depo("fm-kisisel").oku(yol)!!)!!
        depo("fm-kisisel").yaz(yol, KisiselKurallari.davetZarfla(kp, yol, dd.copy(token = "KIS2")))
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.Hazir)
        gh.yetkiler.remove("KIS")
        assertEquals("KIS2", c.oy.oturum!!.kisisel!!.token)
        c.oy.tamCikis()
        c.gir(kisi)
        assertEquals("yerel hesapta da yeni token", "KIS2", c.oy.oturum!!.kisisel!!.token)
        // açık yönetici oturumu yeni davete yeni token'ı koyar
        val g = davetVer(baska, y)
        assertEquals("KIS2", HesapKripto.davetCoz(g.davet!!, baska, baska, biber).token)
    }

    @Test
    fun `amirden personele ve geri`() = runBlocking {
        val amir = Cihaz().gir(amirSicil)
        amir.kayitlar.personelGetir()
        assertNotNull(amir.yerel.onbellekOku("personel.json"))
        val y = yonetici()
        val satir = y.yonetim.listele().first { it.meta?.kullanici == amirSicil }
        val g = y.yonetim.rolDegistir(satir, "calisan")!!
        assertTrue(amir.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        // aynı telefonda personel olarak: K ve eski önbellek kalmaz
        amir.davetle(g)
        assertTrue(amir.oy.oturum!!.calisan)
        assertNull(amir.yerel.onbellekOku("personel.json"))
        assertFalse(amir.kasa.icerik.values.joinToString().contains(FmKripto.b64(k)))
        // geri
        val s2 = y.yonetim.listele().single { it.meta?.kullanici == amirSicil }
        assertTrue(s2.calisan)
        val pid = amir.oy.oturum!!.pid!!
        y.kisisel.yayimla()
        assertTrue(depo("fm-kisisel").dosyalar().keys.any { pid in it })
        y.yonetim.rolDegistir(s2, "personel")
        assertEquals(listOf("s/$pid"), depo("fm-kisisel").dosyalar().keys.filter { pid in it })
        assertTrue(amir.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        amir.ilkGiris(amirSicil)
        assertEquals("personel", amir.oy.oturum!!.rol)
        assertEquals(1, y.yonetim.listele().count { it.meta?.kullanici == amirSicil })
    }

    @Test
    fun `rol korumalari ve cift hesap`() = runBlocking {
        calisanAc()
        val y = yonetici()
        hataBekle("zaten var") { y.yonetim.ekle(kisi, "DENEME", "calisan") }
        hataBekle("personel hesabı var") { y.yonetim.ekle(kisi, "DENEME", "personel") }
        hataBekle("zaten var") { y.yonetim.ekle(amirSicil, "DENEME", "calisan") }
        val ben = y.yonetim.listele().first { it.meta?.kullanici == yoneticiSicil }
        hataBekle("Kendi rolünüzü") { y.yonetim.rolDegistir(ben, "calisan") }
        assertEquals("reddedilen değişim hesap açmaz", 1, hesapListesi().hesaplar.size)
        val a = Cihaz().gir(amirSicil)
        hataBekle("yöneticiler") { a.yonetim.listele() }
    }

    @Test
    fun `silinen hesap kapanir, dosyalari kalkar`() = runBlocking {
        val c = calisanAc()
        val y = yonetici()
        y.kisisel.yayimla()
        y.yonetim.sil(y.yonetim.listele().first { it.calisan })
        assertEquals(setOf("README.md", "s/${c.oy.oturum!!.pid}"), depo("fm-kisisel").dosyalar().keys)
        assertTrue(c.oy.baslangicKontrolu() is BaslangicSonucu.GirisGerekli)
        assertTrue(c.kasa.icerik.isEmpty())
        hataBekle("şifre hatalı") { c.oy.giris(kisi, sifre) }
    }

    // ------------------------------------------------------------------ eşitleme

    @Test
    fun `esitleme duzenleme, silme, dis kayit, bozuk dosya, cakisma`() = runBlocking {
        val c = calisanAc()
        val amir = Cihaz().gir(amirSicil)
        val a = kayit("a")
        amir.kayitlar.kaydet(a, "ekle")
        amir.kisisel.yayimla()
        amir.kayitlar.kaydet(a.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2099-01-01T00:00:00+03:00"), "guncelle")
        amir.kisisel.yayimla()
        assertEquals("20:30", c.calisan.yil(2026).deger!!.kayitlar.single().bitis)
        // web / eski sürüm / PC aktarımı: doğrudan depoya yazılan kayıt
        val dis = kayit("d", tarih = "2025-12-31", bas = "22:00", bit = "02:00", giren = "sap-zhr093")
        depo("fm-veri").yaz("kayitlar/2025-12/sap-zhr093.json", FmKurallari.birlestir(null, "sap-zhr093", dis).json)
        amir.kisisel.yayimla()
        assertEquals(listOf("d"), c.calisan.yil(2025).deger!!.kayitlar.map { it.id })
        // bozulan dosya onarılır
        val yol = "k/${c.oy.oturum!!.pid}/2026.json"
        depo("fm-kisisel").yaz(yol, "bozuk")
        assertNotNull(c.calisan.yil(2026).hata)
        assertEquals(1, amir.kisisel.yayimla())
        assertEquals(1, c.calisan.yil(2026).deger!!.kayitlar.size)
        // yayım sırasında başka cihaz yeni kaydı yayımlar: eski veri üstüne yazılmaz
        amir.kayitlar.kaydet(a.copy(silindi = true, guncellemeZamani = "2099-02-01T00:00:00+03:00"), "sil")
        gh.yazmadanOnce = {
            depo("fm-veri").yaz("kayitlar/2026-06/$amir7Sicil.json", FmKurallari.birlestir(null, amir7Sicil, kayit("yeni", giren = amir7Sicil)).json)
            depo("fm-kisisel").yaz("t/baska/x.json", "{}")
        }
        amir.kisisel.yayimla()
        assertEquals(listOf("yeni"), c.calisan.yil(2026).deger!!.kayitlar.map { it.id })
        assertNotNull("başka yazma korunur", depo("fm-kisisel").oku("t/baska/x.json"))
        // fm-veri okunamazsa boş liste yayımlanmaz
        depo("fm-veri").yaz("personel.json", null)
        hataBekle("okunamadı") { amir.kisisel.yayimla() }
        assertEquals(1, c.calisan.yil(2026).deger!!.kayitlar.size)
    }

    @Test
    fun `cevrimdisi personel son listeyi gorur, talep gonderemez`() = runBlocking {
        val c = calisanAc()
        val amir = Cihaz().gir(amirSicil)
        amir.kayitlar.kaydet(kayit("a"), "ekle")
        amir.kisisel.yayimla()
        c.calisan.yil(2026)
        gh.agYok = true
        val v = c.calisan.yil(2026)
        assertTrue(v.cevrimdisi)
        assertEquals(1, v.deger!!.kayitlar.size)
        hataBekle("İnternet bağlantısı yok") { c.calisan.gonder(duzeltme("a")) }
        assertTrue((c.oy.baslangicKontrolu() as BaslangicSonucu.Hazir).cevrimdisi)
        gh.agYok = false
        assertTrue(c.calisan.talepler().deger.isEmpty())
    }

    // ------------------------------------------------------------------ talepler

    private fun kur1(): Triple<Cihaz, Cihaz, Cihaz> = runBlocking {
        val c = calisanAc()
        val amir = Cihaz().gir(amirSicil)
        amir.kayitlar.kaydet(kayit("a"), "ekle")
        amir.kisisel.yayimla()
        Triple(c, amir, yonetici())
    }

    @Test
    fun `duzeltme girene gider, kayit ancak amir kaydedince degisir`() = runBlocking {
        val (c, amir, y) = kur1()
        c.calisan.gonder(duzeltme("a"))
        hataBekle("açık bir talebiniz") { c.calisan.gonder(duzeltme("a", bit = "20:00")) }
        assertEquals(1, amir.kisisel.talepler().size)
        assertEquals(1, amir.kisisel.acikTalep.value)
        assertEquals(1, y.kisisel.talepler().size)
        assertEquals("M7 amiri görmez", 0, Cihaz().gir(amir7Sicil).kisisel.talepler().size)
        val g = amir.kisisel.talepler().single()
        assertEquals("21:00", g.talep.eskiBitis)
        assertEquals("21:00", g.kayit!!.bitis)
        // kaydet + çevrimdışı: kabul bekler
        gh.agYok = true
        val yeni = g.kayit!!.copy(bitis = "20:30", sureDk = 240, guncellemeZamani = "2099-01-01T00:00:00+03:00")
        assertEquals(KaydetDurumu.SIRADA, amir.kayitlar.kaydet(yeni, "guncelle").durum)
        amir.kisisel.kabulBeklet(g, yeni)
        amir.kisisel.kabulleriIsle()
        gh.agYok = false
        assertTrue(amir.kisisel.talepler().single().kabulBekliyor)
        assertEquals("açık", TalepKurallari.ACIK, c.calisan.talepler().deger.single().durum)
        amir.kisisel.kabulleriIsle()
        assertEquals("kayıt gitmeden kabul yok", TalepKurallari.ACIK, c.calisan.talepler().deger.single().durum)
        amir.kayitlar.kuyruguGonder()
        assertEquals(emptyList<String>(), amir.kisisel.kabulleriIsle())
        amir.kisisel.yayimla()
        c.calisan.talepler().deger.single().let {
            assertEquals(TalepKurallari.KABUL, it.durum)
            assertEquals("DENEME AMİR İKİ", it.kararVeren)
        }
        assertEquals("20:30", c.calisan.yil(2026).deger!!.kayitlar.single().bitis)
        assertEquals(0, amir.kisisel.talepler().count { it.bekliyor })
    }

    @Test
    fun `ret, geri cekme ve yaris`() = runBlocking {
        val (c, amir, _) = kur1()
        c.calisan.gonder(duzeltme("a"))
        val g = amir.kisisel.talepler().single()
        hataBekle("gerekçesi") { amir.kisisel.reddet(g, " ") }
        amir.kisisel.reddet(g, "liste doğru")
        val t = c.calisan.talepler().deger.single()
        assertEquals("liste doğru", t.gerekce)
        hataBekle("kapanmış") { c.calisan.geriCek(t) }
        // ret sonrası yeni talep; amir reddederken personel aynı anda geri çeker
        val t2 = duzeltme("a", bit = "20:00").copy(olusturma = "2099-01-01T00:00:00+03:00")
        c.calisan.gonder(t2)
        val g2 = amir.kisisel.talepler().first { it.bekliyor }
        gh.yazmadanOnce = { cakisanGeriCekme(c, t2) }
        hataBekle("geri çekilmiş") { amir.kisisel.reddet(g2, "x") }
        assertEquals(listOf(TalepKurallari.RET, TalepKurallari.GERI), c.calisan.talepler().deger.map { it.durum }.sortedDescending())
    }

    /** Amirin yazmasından hemen önce personelin geri çekmesi (doğrudan depoya; istek kilidi içindeyiz). */
    private fun cakisanGeriCekme(c: Cihaz, t: Talep) {
        val o = c.oy.oturum!!
        val yol = TalepKurallari.yol(o.pid!!, t)
        val kp = FmKripto.b64Coz(o.kp!!)
        val d = tr.fmmesai.app.veri.KisiselKurallari.talepOku(kp, yol, depo("fm-kisisel").oku(yol)!!)
        val yeni = TalepKurallari.kapat(d, t.olusturma, TalepKurallari.GERI, null, null, FmKurallari.simdi())
        depo("fm-kisisel").yaz(yol, tr.fmmesai.app.veri.KisiselKurallari.talepZarfla(kp, yol, yeni))
    }

    @Test
    fun `hatirlatma secilen kisiye gider`() = runBlocking {
        val (c, amir, y) = kur1()
        val amirId = c.calisan.profil().deger!!.sorumlular.first { it.rol == "personel" }.id
        assertFalse(amirId.contains(amirSicil))
        hataBekle("kişiyi seçin") { c.calisan.gonder(hatirlatma("yok")) }
        c.calisan.gonder(hatirlatma(amirId))
        hataBekle("açık bir hatırlatmanız") { c.calisan.gonder(hatirlatma(amirId, no = 2, bas = "18:00", bit = "20:00")) }
        val g: GelenTalep = amir.kisisel.talepler().single()
        val yeni = kayit("h", tarih = "2026-06-12", bas = "17:00", bit = "19:00")
        amir.kayitlar.kaydet(yeni, "ekle")
        amir.kisisel.kabulBeklet(g, yeni)
        amir.kisisel.kabulleriIsle()
        assertEquals(TalepKurallari.KABUL, c.calisan.talepler().deger.single().durum)
        val yId = c.calisan.profil().deger!!.sorumlular.first { it.rol == "yonetici" }.id
        c.calisan.gonder(hatirlatma(yId, no = 3, tarih = "2026-06-14"))
        assertEquals("yöneticiye giden amire görünmez", 1, amir.kisisel.talepler().size)
        assertEquals(1, y.kisisel.talepler().count { it.bekliyor })
    }

    @Test
    fun `silinen kayda talep reddedilebilir`() = runBlocking {
        val (c, amir, y) = kur1()
        c.calisan.gonder(duzeltme("a"))
        val g = amir.kisisel.talepler().single()
        amir.kayitlar.kaydet(g.kayit!!.copy(silindi = true, guncellemeZamani = "2099-01-01T00:00:00+03:00"), "sil")
        assertNull(amir.kisisel.talepler().single().kayit)
        assertNull(y.kisisel.talepler().single().kayit)
        amir.kisisel.reddet(amir.kisisel.talepler().single(), "kayıt silindi")
        amir.kisisel.yayimla()
        hataBekle("artık listenizde yok") { c.calisan.gonder(duzeltme("a", bit = "20:00")) }
    }

    @Test
    fun `ay kurali gonderimde de denetlenir`() = runBlocking {
        val (c, amir, _) = kur1()
        amir.kayitlar.kaydet(kayit("gece", tarih = "2026-06-30", bas = "22:00", bit = "02:00"), "ekle")
        amir.kisisel.yayimla()
        val gece = duzeltme("gece", tarih = "2026-06-30").copy(baslangic = "22:00", bitis = "01:00")
        hataBekle("İleri tarihli") { c.calisan.gonder(gece) }
        bugun = LocalDate.of(2026, 7, 1)
        hataBekle("içinde bulunulan ay") { c.calisan.gonder(gece) }
        hataBekle("içinde bulunulan ay") { c.calisan.gonder(duzeltme("a")) }
        bugun = LocalDate.of(2026, 6, 30)
        c.calisan.gonder(gece)
        // geçen ay açılmış talep yeni ayda da görülür ve sonuçlandırılır
        bugun = LocalDate.of(2026, 7, 1)
        amir.kisisel.reddet(amir.kisisel.talepler().single(), "doğru")
        assertEquals(TalepKurallari.RET, c.calisan.talepler().deger.single().durum)
    }

    @Test
    fun `sahte kayit kimligiyle baskasinin kaydina talep`() = runBlocking {
        val (c, amir, y) = kur1()
        amir.kayitlar.kaydet(kayit("b", sicil = baska), "ekle")
        hataBekle("listenizde yok") { c.calisan.gonder(duzeltme("b")) }
        // denetimi atlayan bir istemci doğrudan yazarsa: amire gitmez, yönetici kayıt görmez
        val o = c.oy.oturum!!
        val t = duzeltme("b")
        val yol = TalepKurallari.yol(o.pid!!, t)
        depo("fm-kisisel").yaz(yol, tr.fmmesai.app.veri.KisiselKurallari.talepZarfla(FmKripto.b64Coz(o.kp!!), yol, TalepKurallari.ekle(null, t)))
        assertEquals(0, amir.kisisel.talepler().size)
        assertNull(y.kisisel.talepler().single().kayit)
    }

    @Test
    fun `yonetici korumasi personel satirlarini yonetici saymaz`() = runBlocking {
        calisanAc()
        val satirlar = yonetici().yonetim.listele()
        assertEquals(1, satirlar.count { it.yonetici })
        assertEquals(1, satirlar.count { it.calisan })
        assertNotNull(AyarKurallari.yetkiKorumasi(satirlar, satirlar.first { it.yonetici }.kayit.h, "baska", null))
    }
}
