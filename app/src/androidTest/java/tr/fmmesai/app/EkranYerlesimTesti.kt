package tr.fmmesai.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import tr.fmmesai.app.kripto.KullaniciKaydi
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.ui.AnaViewModel
import tr.fmmesai.app.ui.FmGirisEkrani
import tr.fmmesai.app.ui.KullaniciEkleEkrani
import tr.fmmesai.app.ui.KullanicilarEkrani
import tr.fmmesai.app.ui.SaatSecici
import tr.fmmesai.app.ui.SifreDegistirEkrani
import tr.fmmesai.app.ui.TarihSecici
import tr.fmmesai.app.ui.TelafiSecici
import tr.fmmesai.app.ui.YeniSifreEkrani
import tr.fmmesai.app.ui.YerleskeAtaDiyalogu
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.veri.AyarKurallari.KullaniciDurumu
import tr.fmmesai.app.veri.AyarKurallari.KullaniciSatiri
import tr.fmmesai.app.veri.Oturum
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.TelafiVarsayilan
import java.io.File
import java.time.LocalDate

/**
 * Düğmeler gezinme çubuğunun veya klavyenin altında kalmasın (hata: 1.0.10 "Kullanıcı ekle").
 * Emülatörde, gerçek MainActivity penceresinde çalışır; düğmelere ekran koordinatından gerçek dokunuş yapılır.
 * Ekran boyutu, yazı ölçeği ve gezinme türünü arayuz-test.sh ayarlar. Tüm veriler uydurmadır; sunucuya bağlanılmaz.
 */
@RunWith(AndroidJUnit4::class)
class EkranYerlesimTesti {

    @get:Rule(order = 0)
    val ad = TestName()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val enstruman = InstrumentationRegistry.getInstrumentation()
    private val cihaz = UiDevice.getInstance(enstruman)
    private val yatay = InstrumentationRegistry.getArguments().getString("yatay") == "1"
    private val ornekPersonel = (1..30).map { Personel("9${100 + it}", "DENEME KİŞİ $it", if (it % 2 == 0) "M2" else "M7") }

    /** Pencere listesini okumaya izin verir; her atama önbelleği de temizler (kapanan klavye listede kalmasın). */
    @Before
    fun pencereleriTazele() {
        val otomasyon = enstruman.uiAutomation
        otomasyon.serviceInfo = otomasyon.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    /** etiket "yatay" ayarında ekran gerçekten çevrilir. */
    @Before
    fun ekraniCevir() {
        if (yatay) cihaz.setOrientationLeft() else cihaz.setOrientationNatural()
        bekle("ekran dönmedi") {
            rule.waitForIdle()
            rule.activity.window.decorView.let { it.width > 0 && (it.width > it.height) == yatay }
        }
        Thread.sleep(700)
    }

    @After
    fun goruntuAl() = goruntu("son")

    // ---------------------------------------------------------------- Kullanıcı ekle

    @Test
    fun kullaniciEkle_klavyeKapali() {
        var eklenen: String? = null
        var kapandi = 0
        goster { KullaniciEkleEkrani(ornekPersonel, kapat = { kapandi++ }) { s, a, r, y -> eklenen = "$s|$a|$r|$y" } }
        goruntu("acilis")
        tamGorunur("Vazgeç")
        tamGorunur("Ekle")
        alan("Sicil no").performScrollTo().performTextInput("9999")
        alan("Ad soyad").performTextInput("DENEME YENİ")
        klavyeyiKapat()
        sonIcerikCubugunUstunde()
        dokun("Ekle")
        assertEquals("9999|DENEME YENİ|personel|null", eklenen)
        dokun("Vazgeç")
        assertEquals(1, kapandi)
    }

    @Test
    fun kullaniciEkle_klavyeAcik() {
        var eklenen: String? = null
        goster { KullaniciEkleEkrani(ornekPersonel, kapat = {}) { s, a, _, _ -> eklenen = "$s|$a" } }
        // Önce klavye tam açılsın; yoksa sonraki dokunuş klavye açılmadan önceki konuma gider
        alan("Sicil no").performScrollTo()
        klavyeyiAc("Sicil no")
        alan("Sicil no").performTextInput("9999")
        alan("Ad soyad").performScrollTo()
        klavyeyiAc("Ad soyad")
        alan("Ad soyad").performTextInput("DENEME YENİ")
        rule.waitForIdle()
        goruntu("klavye")
        // Yazılan alan üst çubuk, alt çubuk ve klavye arasında tam görünür
        icerikGorunur(alan("Ad soyad"), "Ad soyad")
        if (yatay) {
            dugme("Vazgeç").performScrollTo()
            tamGorunur("Vazgeç")
            dugme("Ekle").performScrollTo()
        } else {
            tamGorunur("Vazgeç")
            sonIcerikCubugunUstunde()
        }
        dokun("Ekle")
        assertEquals("9999|DENEME YENİ", eklenen)
    }

    @Test
    fun kullaniciEkle_uzunAramaSonucu() {
        var eklenen: String? = null
        goster { KullaniciEkleEkrani(ornekPersonel, kapat = {}) { s, a, _, _ -> eklenen = "$s|$a" } }
        klavyeyiAc("Personel listesinde ara")
        alan("Personel listesinde ara").performTextInput("DENEME")
        rule.waitForIdle()
        goruntu("sonuclar_klavye")
        icerikGorunur(alan("Personel listesinde ara"), "Arama")
        if (!yatay) {
            tamGorunur("Vazgeç")
            tamGorunur("Ekle")
        }
        rule.onNode(hasText("DENEME KİŞİ 7") and hasClickAction()).performScrollTo()
        dokunDugum(rule.onNode(hasText("DENEME KİŞİ 7") and hasClickAction()), "DENEME KİŞİ 7")
        goruntu("secildi")
        // Sonuç listesi kapandı; dolan alanlar ve rol kaydırmadan görünür
        assertEquals(0, rule.onAllNodes(hasText("DENEME KİŞİ 8")).fetchSemanticsNodes().size)
        tamGorunurDugum(alan("Ad soyad"), "Ad soyad")
        sonIcerikCubugunUstunde()
        dokun("Ekle")
        assertEquals("9107|DENEME KİŞİ 7", eklenen)
    }

    /** Gerçek Kullanıcılar ekranı, gezinme içinde: aç, geri tuşuyla kapat (ekrandan çıkmadan), yeniden aç, Vazgeç. */
    @Test
    fun kullanicilar_ekleEkrani_geriTusu() {
        val vm = vm()
        val yonetici = Oturum("9001", "DENEME YÖNETİCİ", "yonetici", "", "", "", "00")
        goster {
            val nav = rememberNavController()
            NavHost(nav, startDestination = "ana") {
                composable("ana") { Box(Modifier.safeDrawingPadding()) { FmButon("Kullanıcılara git", onClick = { nav.navigate("k") }) } }
                composable("k") { KullanicilarEkrani(vm, yonetici, geri = { nav.popBackStack() }) }
            }
        }
        dokun("Kullanıcılara git")
        bekle("Kullanıcılar açılmadı") { rule.onAllNodesWithContentDescription("Kullanıcı ekle").fetchSemanticsNodes().isNotEmpty() }
        dokun("Kullanıcı ekle")
        tamGorunur("Ekle")
        tamGorunur("Vazgeç")
        cihaz.pressBack()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("Vazgeç").fetchSemanticsNodes().size)
        dokun("Kullanıcı ekle")
        dokun("Vazgeç")
        assertEquals(0, rule.onAllNodesWithText("Vazgeç").fetchSemanticsNodes().size)
        tamGorunur("Kullanıcı ekle")
    }

    // ---------------------------------------------------------------- Diğer pencereler

    @Test
    fun diyalog_uzunMetin() {
        var basildi = ""
        goster {
            FmDiyalog(
                baslik = "Kullanıcı silinsin mi?",
                onKapat = {},
                ikon = R.drawable.ik_sil,
                icerik = { DiyalogMetni("DENEME KİŞİ silinecek.\n\n" + "Kişinin cihazındaki oturum kapanır; tam iptal için token yenilenmeli. ".repeat(8)) },
                butonlar = {
                    FmButon("Sil", onClick = { basildi += "S" }, tur = ButonTuru.TEHLIKE, ikon = R.drawable.ik_sil)
                    FmButon("Vazgeç", onClick = { basildi += "V" }, tur = ButonTuru.IKINCIL)
                },
            )
        }
        dokun("Sil")
        dokun("Vazgeç")
        assertEquals("SV", basildi)
    }

    @Test
    fun saatSecici_kadran() {
        var secilen: String? = null
        goster { SaatSecici("Başlangıç saati", "16:30", kapat = {}) { secilen = it } }
        tamGorunur("İptal")
        dokun("Tamam")
        assertEquals("16:30", secilen)
    }

    @Test
    fun saatSecici_klavyeGirisi() {
        var secilen: String? = null
        goster { SaatSecici("Başlangıç saati", "16:30", kapat = {}) { secilen = it } }
        dugme("Klavyeyle gir").performScrollTo()
        dokun("Klavyeyle gir")
        val saat = rule.onAllNodes(hasSetTextAction())[0]
        saat.performScrollTo()
        dokunDugum(saat, "saat alanı")
        klavyeBekle()
        goruntu("klavye")
        icerikGorunur(rule.onAllNodes(hasSetTextAction())[0], "saat alanı")
        if (yatay) dugme("Tamam").performScrollTo()
        tamGorunur("İptal")
        dokun("Tamam")
        assertEquals("16:30", secilen)
    }

    @Test
    fun tarihSecici() {
        dikeyde() // takvim yatay ekrana sığmıyor (Material bileşeni; eskiden de böyle)
        var secilen: LocalDate? = null
        goster { TarihSecici(LocalDate.of(2026, 8, 31), kapat = {}) { secilen = it } }
        tamGorunur("İptal")
        dokun("Tamam")
        assertEquals(LocalDate.of(2026, 8, 31), secilen)
    }

    @Test
    fun yerleskeAta() {
        var atanan: String? = null
        val satir = KullaniciSatiri(
            KullaniciKaydi(h = "00", salt = "", iv = "", ct = ""),
            KullaniciMeta("9999", "DENEME KİŞİ", "personel"),
            KullaniciDurumu.AKTIF,
        )
        goster { YerleskeAtaDiyalogu(satir, "M2", kapat = {}, kaydet = { atanan = it }) }
        tamGorunur("Vazgeç")
        val m7 = rule.onAllNodes(hasClickAction() and hasText("M7"))[0]
        m7.performScrollTo()
        dokunDugum(m7, "M7", tamOlmali = false)
        dokun("Kaydet")
        assertEquals("M7", atanan)
    }

    @Test
    fun telafiSecici() {
        var kapandi = 0
        goster { TelafiSecici(TelafiVarsayilan.VARSAYILAN, "", kapat = { kapandi++ }, secildi = {}) }
        dokun("Kapat")
        assertEquals(1, kapandi)
    }

    // ---------------------------------------------------------------- Formlu ekranlar

    /** Klavye açıkken saat seçiciye dokunma: klavye kapanır, diyalog tam boy açılır. */
    @Test
    fun fmGirisi_klavyedenSaatSecici() {
        dikeyde()
        val vm = vm()
        rule.runOnUiThread { vm.yeniKayitBaslat(ornekPersonel[0]) }
        goster { FmGirisEkrani(vm, geri = {}, bitti = {}) }
        val aciklama = rule.onNode(hasSetTextAction())
        aciklama.performScrollTo()
        dokunDugum(aciklama, "açıklama", tamOlmali = false)
        klavyeBekle()
        dugme("BAŞLANGIÇ").performScrollTo()
        dokunDugum(dugme("BAŞLANGIÇ"), "Başlangıç", tamOlmali = false)
        Thread.sleep(1500)
        goruntu("saat")
        val ust = kullanilabilirAlan().top
        val iptal = tamGorunur("İptal")
        val dp = (iptal.top - ust) / rule.activity.resources.displayMetrics.density
        assertTrue("saat diyaloğu ezilmiş: düğme üstü $dp dp", dp > 300)
        dokun("Tamam")
    }

    @Test
    fun fmGirisi_klavyeAcikKapali() {
        dikeyde()
        val vm = vm()
        rule.runOnUiThread { vm.yeniKayitBaslat(ornekPersonel[0]) }
        goster { FmGirisEkrani(vm, geri = {}, bitti = {}) }
        tamGorunur("Kaydet")
        val aciklama = rule.onNode(hasSetTextAction())
        aciklama.performScrollTo()
        dokunDugum(aciklama, "açıklama", tamOlmali = false)
        klavyeBekle()
        goruntu("klavye")
        tamGorunur("Kaydet")
    }

    @Test
    fun yeniSifre_klavyeAcik() {
        dikeyde()
        val vm = vm()
        goster { YeniSifreEkrani(vm, "9999", "DENEME KİŞİ") }
        sifreEkrani("Şifreyi kaydet ve devam et")
    }

    @Test
    fun sifreDegistir_klavyeAcik() {
        dikeyde()
        val vm = vm()
        goster { SifreDegistirEkrani(vm, "9999", geri = {}) }
        sifreEkrani("Şifreyi değiştir")
    }

    private fun sifreEkrani(metin: String) {
        val alanlar = rule.onAllNodes(hasSetTextAction())
        val son = alanlar[alanlar.fetchSemanticsNodes().size - 1]
        son.performScrollTo()
        dokunDugum(son, "şifre alanı", tamOlmali = false)
        klavyeBekle()
        dugme(metin).performScrollTo()
        goruntu("klavye")
        tamGorunur(metin)
        klavyeyiKapat()
        dugme(metin).performScrollTo()
        tamGorunur(metin)
    }

    // ---------------------------------------------------------------- Yardımcılar

    private fun goster(icerik: @Composable () -> Unit) {
        rule.runOnUiThread { rule.activity.setContent { FmTema { icerik() } } }
        rule.waitForIdle()
        cihaz.waitForIdle()
    }

    private fun vm(): AnaViewModel = ViewModelProvider(rule.activity)[AnaViewModel::class.java]

    private fun dugme(metin: String) = rule.onNode((hasText(metin) or hasContentDescription(metin)) and hasClickAction() and !hasSetTextAction())

    /** FmAlan: etiket alanın üstünde ayrı metindir; sıraya göre bulunur. */
    private fun alan(etiket: String): SemanticsNodeInteraction =
        rule.onAllNodes(hasSetTextAction())[listOf("Personel listesinde ara", "Sicil no", "Ad soyad").indexOf(etiket)]

    /** Öğenin fiziksel ekrandaki yeri (diyalog penceresi dahil, kırpılmadan). */
    private fun kutu(d: SemanticsNodeInteraction): Rect {
        rule.waitForIdle()
        val k = d.fetchSemanticsNode().layoutInfo.coordinates
        return rule.runOnUiThread<Rect> {
            val p = k.positionOnScreen()
            Rect(p.x.toInt(), p.y.toInt(), p.x.toInt() + k.size.width, p.y.toInt() + k.size.height)
        }
    }

    private fun klavyeKutusu(): Rect? {
        pencereleriTazele()
        return enstruman.uiAutomation.windows
            .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?.let { w -> Rect().also { w.getBoundsInScreen(it) } }
            ?.takeIf { it.height() > 0 }
    }

    /** Sistem çubukları ve klavye dışında kalan ekran alanı. */
    private fun kullanilabilirAlan(): Rect {
        val pencere = rule.activity.window.decorView // kenardan kenara: tüm ekran
        val c = ViewCompat.getRootWindowInsets(pencere)!!.getInsets(WindowInsetsCompat.Type.systemBars())
        val alan = Rect(c.left, c.top, pencere.width - c.right, pencere.height - c.bottom)
        klavyeKutusu()?.let { alan.bottom = minOf(alan.bottom, it.top) }
        return alan
    }

    private fun dikeyde() = assumeTrue("yalnız dikey", !yatay)

    /** Kaydırılan alandaki öğe, kaydırma kabıyla kırpılmadan ve sistem alanlarının dışında görünür. */
    private fun icerikGorunur(d: SemanticsNodeInteraction, metin: String) {
        val r = kutu(d)
        val k = d.fetchSemanticsNode().layoutInfo.coordinates
        val gorunen = rule.runOnUiThread<Float> { k.boundsInWindow().height }
        val alan = Rect(kullanilabilirAlan()).apply { inset(-2, -2) }
        assertTrue("'$metin' $r alanın $alan dışında", alan.contains(r))
        assertTrue("'$metin' kırpılmış: $gorunen / ${r.height()} px", gorunen >= r.height() * 0.95f)
    }

    private fun tamGorunur(metin: String) = tamGorunurDugum(dugme(metin), metin)

    private fun tamGorunurDugum(d: SemanticsNodeInteraction, metin: String): Rect {
        val r = kutu(d)
        val alan = kullanilabilirAlan()
        val yogunluk = rule.activity.resources.displayMetrics.density
        assertTrue("'$metin' $r kullanılabilir alanın $alan dışında", Rect(alan).apply { inset(-2, -2) }.contains(r)) // 2 px yuvarlama payı
        assertTrue("'$metin' ezilmiş: ${r.height() / yogunluk} dp", r.height() >= 40 * yogunluk)
        return r
    }

    private fun dokun(metin: String) = dokunDugum(dugme(metin), metin)

    /** Ekran koordinatına gerçek dokunuş; düğme sistem çubuğunun altındaysa uygulamaya ulaşmaz. */
    private fun dokunDugum(d: SemanticsNodeInteraction, metin: String, tamOlmali: Boolean = true) {
        val r = if (tamOlmali) tamGorunurDugum(d, metin) else kutu(d).apply { assertTrue(intersect(kullanilabilirAlan())) }
        cihaz.click(r.centerX(), r.centerY())
        cihaz.waitForIdle()
        rule.waitForIdle()
    }

    /** Kaydırılan içeriğin son öğesi (bilgi bandı) alt çubuğun arkasında kalmaz. */
    private fun sonIcerikCubugunUstunde() {
        val bant = rule.onNode(SemanticsMatcher("bilgi bandı") { n ->
            n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }
                ?.any { it.text.startsWith("Kullanıcı adı sicil") } == true
        })
        // Gerçek kaydırma hareketiyle en alta in (üst çubuk ile alt çubuk arasında)
        repeat(12) {
            val ust = kutu(dugme("Kapat")).bottom + 40
            val alt = kutu(dugme("Ekle")).top - 60
            cihaz.swipe(cihaz.displayWidth / 2, alt, cihaz.displayWidth / 2, ust, 12)
            rule.waitForIdle()
        }
        val b = kutu(bant)
        val e = kutu(dugme("Ekle"))
        assertTrue("Bilgi bandı $b, Ekle $e", b.bottom <= e.top)
    }

    private fun klavyeyiAc(etiket: String) {
        dokunDugum(alan(etiket), etiket, tamOlmali = false)
        klavyeBekle()
    }

    private fun klavyeBekle() {
        bekle("klavye açılmadı") { klavyeKutusu() != null }
        Thread.sleep(800) // açılma animasyonu
        rule.waitForIdle()
    }

    private fun klavyeyiKapat() {
        Thread.sleep(800)
        if (klavyeKutusu() != null) {
            cihaz.pressBack()
            bekle("klavye kapanmadı") { klavyeKutusu() == null }
            Thread.sleep(500)
        }
        rule.waitForIdle()
    }

    private fun bekle(mesaj: String, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + 10_000
        while (!kosul()) {
            assertTrue(mesaj, System.currentTimeMillis() < son)
            Thread.sleep(100)
        }
    }

    private fun goruntu(ek: String) {
        rule.waitForIdle()
        Thread.sleep(300) // son kare ekrana çizilsin
        val etiket = InstrumentationRegistry.getArguments().getString("etiket") ?: "yerel"
        val dizin = File(enstruman.targetContext.getExternalFilesDir(null), "ekran/$etiket").apply { mkdirs() }
        cihaz.takeScreenshot(File(dizin, "${ad.methodName}_$ek.png"))
    }
}
