package tr.fmmesai.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import tr.fmmesai.app.ui.KullaniciEkleEkrani
import tr.fmmesai.app.ui.SaatSecici
import tr.fmmesai.app.ui.TarihSecici
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.veri.Personel
import java.io.File
import java.time.LocalDate

/** Bağımsız QA ölçümü: iddia etmez, ölçer ve olcum.txt'ye yazar. Tüm veriler uydurmadır. */
@RunWith(AndroidJUnit4::class)
class QaBagimsizTesti {
    @get:Rule(order = 0) val ad = TestName()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private val ens = InstrumentationRegistry.getInstrumentation()
    private val cihaz = UiDevice.getInstance(ens)
    private val kisiler = (1..30).map { Personel("9${100 + it}", "DENEME KİŞİ $it", if (it % 2 == 0) "M2" else "M7") }
    private val dizin: File
        get() = File(ens.targetContext.getExternalFilesDir(null), "ekran/" + (InstrumentationRegistry.getArguments().getString("etiket") ?: "yerel")).apply { mkdirs() }

    @Before
    fun tazele() {
        val o = ens.uiAutomation
        o.serviceInfo = o.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
    }

    /** Ekranı gerçekten yatay çevirir ve sonucu ölçer (ilk çalışmada ayarla çevirme etkisiz kaldı). */
    @Before
    fun yatayCevir() {
        cihaz.setOrientationLeft()
        Thread.sleep(2500)
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        yaz("yön | ${if (v.width > v.height) "YATAY" else "DİKEY!"} ${v.width}x${v.height}")
    }

    private fun yaz(s: String) { File(dizin, "olcum.txt").appendText("${ad.methodName} | $s\n") }
    private fun dene(ne: String, b: () -> Unit) {
        try { b() } catch (e: Throwable) { yaz("$ne | İSTİSNA ${e.javaClass.simpleName}: ${e.message?.lineSequence()?.first()?.take(160)}") }
    }
    private fun resim(ek: String) { bekle(400); cihaz.takeScreenshot(File(dizin, "${ad.methodName}_$ek.png")) }
    private fun bekle(ms: Long) { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }

    private fun goster(c: @Composable () -> Unit) {
        rule.runOnUiThread { rule.activity.setContent { FmTema { c() } } }
        bekle(700)
    }

    private fun klavyeUstu(): Int? {
        tazele()
        return ens.uiAutomation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?.let { w -> Rect().also { w.getBoundsInScreen(it) } }?.takeIf { it.height() > 0 }?.top
    }

    private fun alan(): Rect {
        val v = rule.activity.window.decorView
        val i = ViewCompat.getRootWindowInsets(v)!!
        val s = i.getInsets(WindowInsetsCompat.Type.systemBars())
        val ime = i.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val r = Rect(s.left, s.top, v.width - s.right, v.height - maxOf(s.bottom, ime))
        klavyeUstu()?.let { r.bottom = minOf(r.bottom, it) }
        return r
    }

    /** Öğenin kaydırma kabıyla kırpılmış, çubuk ve klavye dışındaki görünen kısmı. */
    private fun olc(d: SemanticsNodeInteraction, isim: String): Rect {
        rule.waitForIdle()
        val k = d.fetchSemanticsNode().layoutInfo.coordinates
        val (tam, kirp) = rule.runOnUiThread<Pair<Rect, Rect>> {
            val p = k.positionOnScreen()
            val w = k.positionInWindow()
            val b = k.boundsInWindow()
            val dx = p.x - w.x
            val dy = p.y - w.y
            Pair(
                Rect(p.x.toInt(), p.y.toInt(), p.x.toInt() + k.size.width, p.y.toInt() + k.size.height),
                Rect((b.left + dx).toInt(), (b.top + dy).toInt(), (b.right + dx).toInt(), (b.bottom + dy).toInt()),
            )
        }
        val a = alan()
        val g = Rect(kirp)
        if (!g.intersect(a)) g.setEmpty()
        val den = rule.activity.resources.displayMetrics.density
        val tamAlan = tam.height().toLong() * tam.width()
        val oran = if (tamAlan == 0L) 0 else (100L * g.height() * g.width() / tamAlan).toInt()
        val s = when { oran >= 97 -> "TAM"; oran == 0 -> "GÖRÜNMÜYOR"; else -> "KISMİ" }
        yaz("$isim | $s %$oran | öğe=${tam.toShortString()} (${(tam.height() / den).toInt()}dp) görünen=${g.toShortString()} alan=${a.toShortString()} klavye=${klavyeUstu()}")
        return if (g.isEmpty) tam else g
    }

    private fun bas(d: SemanticsNodeInteraction, isim: String) {
        val r = olc(d, isim)
        cihaz.click(r.centerX(), r.centerY())
        bekle(500)
    }

    private fun dugme(m: String) = rule.onNode((hasText(m) or hasContentDescription(m)) and hasClickAction() and !hasSetTextAction())
    private fun giris(i: Int) = rule.onAllNodes(hasSetTextAction())[i]

    @Test
    fun ekle_kapali() {
        var sonuc: String? = null
        var kapandi = 0
        goster { KullaniciEkleEkrani(kisiler, kapat = { kapandi++ }) { s, a, r, y -> sonuc = "$s|$a|$r|$y" } }
        resim("acilis")
        dene("doldur") {
            giris(1).performScrollTo().performTextInput("9999")
            giris(2).performScrollTo().performTextInput("DENEME YENİ")
            bekle(800)
            if (klavyeUstu() != null) {
                cihaz.pressBack()
                bekle(1000)
            }
        }
        dene("Vazgeç") { bas(dugme("Vazgeç"), "Vazgeç") }
        yaz("Vazgeç basıldı mı | ${if (kapandi > 0) "EVET" else "HAYIR"}")
        dene("Ekle") { bas(dugme("Ekle"), "Ekle") }
        yaz("Ekle basıldı mı | ${if (sonuc != null) "EVET $sonuc" else "HAYIR"}")
        resim("son")
    }

    @Test
    fun ekle_klavye() {
        var sonuc: String? = null
        goster { KullaniciEkleEkrani(kisiler, kapat = {}) { s, a, _, _ -> sonuc = "$s|$a" } }
        dene("doldur") {
            giris(1).performScrollTo().performTextInput("9999")
            giris(2).performScrollTo()
            bas(giris(2), "Ad soyad (dokunma)")
            bekle(1500)
            giris(2).performTextInput("DENEME YENİ")
            bekle(500)
        }
        resim("klavye")
        dene("odaktaki alan") { olc(giris(2), "Ad soyad (yazarken)") }
        dene("Vazgeç") { olc(dugme("Vazgeç"), "Vazgeç") }
        dene("Ekle") { bas(dugme("Ekle"), "Ekle") }
        yaz("Ekle basıldı mı | ${if (sonuc != null) "EVET $sonuc" else "HAYIR"}")
    }

    @Test
    fun ekle_arama() {
        var sonuc: String? = null
        goster { KullaniciEkleEkrani(kisiler, kapat = {}) { s, a, _, _ -> sonuc = "$s|$a" } }
        dene("ara") {
            giris(0).performScrollTo()
            bas(giris(0), "Arama (dokunma)")
            bekle(1500)
            giris(0).performTextInput("DENEME")
            bekle(500)
        }
        resim("sonuclar")
        dene("arama alanı") { olc(giris(0), "Arama (yazarken)") }
        dene("kişi 7") {
            val k = rule.onNode(hasText("DENEME KİŞİ 7") and hasClickAction())
            k.performScrollTo()
            bas(k, "Kişi 7")
        }
        resim("secildi")
        dene("Ekle") { bas(dugme("Ekle"), "Ekle") }
        yaz("Ekle basıldı mı | ${if (sonuc != null) "EVET $sonuc" else "HAYIR"}")
    }

    @Test
    fun d_silme() {
        var b = ""
        goster {
            FmDiyalog(
                baslik = "Kullanıcı silinsin mi?",
                onKapat = {},
                ikon = R.drawable.ik_sil,
                icerik = { DiyalogMetni("DENEME KİŞİ silinecek.\n\n" + "Kişinin cihazındaki oturum kapanır; token yenilenmeli. ".repeat(5)) },
                butonlar = {
                    FmButon("Sil", onClick = { b += "S" }, tur = ButonTuru.TEHLIKE, ikon = R.drawable.ik_sil)
                    FmButon("Vazgeç", onClick = { b += "V" }, tur = ButonTuru.IKINCIL)
                },
            )
        }
        resim("acilis")
        dene("Sil") { bas(dugme("Sil"), "Sil") }
        dene("Vazgeç") { bas(dugme("Vazgeç"), "Vazgeç") }
        yaz("basılanlar | $b")
    }

    @Test
    fun d_saat_kadran() {
        var s: String? = null
        goster { SaatSecici("Başlangıç saati", "16:30", kapat = {}) { s = it } }
        resim("acilis")
        dene("Klavyeyle gir") { olc(dugme("Klavyeyle gir"), "Klavyeyle gir (kaydırmadan)") }
        dene("İptal") { olc(dugme("İptal"), "İptal") }
        dene("Tamam") { bas(dugme("Tamam"), "Tamam") }
        yaz("Tamam basıldı mı | $s")
    }

    @Test
    fun d_saat_klavye() {
        var s: String? = null
        goster { SaatSecici("Başlangıç saati", "16:30", kapat = {}) { s = it } }
        dene("klavye modu") {
            dugme("Klavyeyle gir").performScrollTo()
            bas(dugme("Klavyeyle gir"), "Klavyeyle gir")
            giris(0).performScrollTo()
            bas(giris(0), "saat alanı (dokunma)")
            bekle(1500)
        }
        resim("klavye")
        dene("saat alanı") { olc(giris(0), "saat alanı (yazarken)") }
        dene("İptal") { olc(dugme("İptal"), "İptal") }
        dene("Tamam") { bas(dugme("Tamam"), "Tamam") }
        yaz("Tamam basıldı mı | $s")
    }

    @Test
    fun d_tarih() {
        var s: LocalDate? = null
        goster { TarihSecici(LocalDate.of(2026, 8, 31), kapat = {}) { s = it } }
        resim("acilis")
        dene("İptal") { olc(dugme("İptal"), "İptal") }
        dene("Tamam") { bas(dugme("Tamam"), "Tamam") }
        yaz("Tamam basıldı mı | $s")
    }

    @Test
    fun d_guncelleme() {
        var b = ""
        goster {
            FmDiyalog(
                baslik = "Yeni sürüm var",
                onKapat = {},
                ikon = R.drawable.ik_indir,
                tehlikeSeridi = true,
                icerik = { DiyalogMetni("Yeni sürüm var (1.0.99). Güncel uygulamayı indirin.") },
                butonlar = {
                    FmButon("İndir", onClick = { b += "I" }, ikon = R.drawable.ik_indir)
                    FmButon("Sonra", onClick = { b += "S" }, tur = ButonTuru.IKINCIL)
                    DiyalogMetni("“Sonra” derseniz bu sürüm 24 saat tekrar sorulmaz.")
                },
            )
        }
        resim("acilis")
        dene("İndir") { bas(dugme("İndir"), "İndir") }
        dene("Sonra") { bas(dugme("Sonra"), "Sonra") }
        yaz("basılanlar | $b")
    }
}
