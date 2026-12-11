package tr.fmmesai.app.ui.tema

import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// TASARIM-V3 §3 — yalnız Yön B (Hat ve enerji).

// ---------- Ortak ----------
val Hata = Color(0xFFB3261E)
val HataKap = Color(0xFFFAD9D5)
val HataKapUst = Color(0xFF5C0B05)
val Basari = Color(0xFF1B6E3A)
val BasariKap = Color(0xFFD3EEDB)
val BasariKapUst = Color(0xFF0F4D27)
val UyariKap = Color(0xFFFFE8A3)
val UyariKapUst = Color(0xFF4A3300)
/** Yıllık raporda "ortalamanın üstünde" metni + yukarı ok (beyazda 6,5:1, zeminde 5,3:1) — TASARIM-V3 §11. */
val Bakir = Color(0xFF9A4500)

// Hat renkleri — kaynak: metro.istanbul/Hatlarimiz/TumHatlarimiz (TASARIM-V3 §3.3)
val HatM2 = Color(0xFF009944)
val HatM7 = Color(0xFFF89ABA)

// ---------- Yön B ----------
object RenkB {
    val Zemin = Color(0xFFE4E7EB)
    val Yuzey = Color(0xFFFFFFFF)
    val Yuzey2 = Color(0xFFD5DAE1)
    val Metin = Color(0xFF0E1116)
    val Metin2 = Color(0xFF394250)
    val Cizgi = Color(0xFF1C2330)
    val CizgiHafif = Color(0xFFCDD3DB)
    val KartKenar = Color(0xFFAEB7C3)
    val Ana = Color(0xFF1C2330)
    val AnaKap = Color(0xFFE1E6EE)
    val AnaKapUst = Color(0xFF0E1116)
    val AnaKoyu2 = Color(0xFF2B3547)
    val Vurgu = Color(0xFFFFC20E)
    val VurguUst = Color(0xFF111111)
    val Desen = Color(0xFF8FA3BF)
}

val renklerB = lightColorScheme(
    primary = RenkB.Ana, onPrimary = Color.White,
    primaryContainer = RenkB.AnaKap, onPrimaryContainer = RenkB.AnaKapUst,
    secondary = RenkB.Vurgu, onSecondary = RenkB.VurguUst,
    background = RenkB.Zemin, onBackground = RenkB.Metin,
    surface = RenkB.Yuzey, onSurface = RenkB.Metin,
    surfaceVariant = RenkB.Yuzey2, onSurfaceVariant = RenkB.Metin2,
    surfaceContainer = RenkB.Yuzey, surfaceContainerHigh = RenkB.Yuzey,
    surfaceContainerLow = RenkB.Yuzey, surfaceContainerHighest = RenkB.Yuzey,
    outline = RenkB.Cizgi, outlineVariant = RenkB.CizgiHafif,
    error = Hata, onError = Color.White, errorContainer = HataKap, onErrorContainer = HataKapUst,
    inverseSurface = RenkB.Ana, inverseOnSurface = Color.White, inversePrimary = RenkB.Vurgu,
)

/** Material şemasında olmayan roller (TASARIM-V3 §3.2). */
@Immutable
data class FmEkRenkler(
    val basari: Color,
    val basariKap: Color,
    val basariKapUst: Color,
    val uyariKap: Color,
    val uyariKapUst: Color,
    val uyariSerit: Color,
    val vurgu: Color,
    val anaButon: Color,
    val anaButonUst: Color,
    val anaButonKenar: Color?,
    val kartKenar: Color,
    val hatM2: Color,
    val hatM7: Color,
    val desen: Color,
)

val ekRenklerB = FmEkRenkler(
    basari = Basari, basariKap = BasariKap, basariKapUst = BasariKapUst,
    uyariKap = UyariKap, uyariKapUst = UyariKapUst, uyariSerit = RenkB.Cizgi,
    vurgu = RenkB.Vurgu, anaButon = RenkB.Vurgu, anaButonUst = RenkB.VurguUst, anaButonKenar = RenkB.Cizgi,
    kartKenar = RenkB.KartKenar, hatM2 = HatM2, hatM7 = HatM7, desen = RenkB.Desen,
)

val LocalFmEkRenkler = staticCompositionLocalOf<FmEkRenkler> { error("FmTema dışında") }

/** Yerleşkenin hat rengi (M2 / M7); bilinmiyorsa null. */
fun hatRengi(yerleske: String?): Color? = when (yerleske?.trim()?.uppercase()) {
    "M2" -> HatM2
    "M7" -> HatM7
    else -> null
}
