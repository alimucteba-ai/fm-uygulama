package tr.fmmesai.app.ui.tema

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// TASARIM-V3 §4 — sistem Roboto'su; yeni yazı tipi yok.
private fun stil(boyut: Int, satir: Int, kalinlik: FontWeight) =
    TextStyle(fontSize = boyut.sp, lineHeight = satir.sp, fontWeight = kalinlik)

val FmTipografi = Typography(
    displaySmall = stil(34, 40, FontWeight.Bold),
    headlineMedium = stil(30, 36, FontWeight.ExtraBold),
    headlineSmall = stil(24, 30, FontWeight.ExtraBold),
    titleLarge = stil(22, 28, FontWeight.SemiBold),
    titleMedium = stil(20, 26, FontWeight.Bold),
    titleSmall = stil(18, 24, FontWeight.Bold),
    bodyLarge = stil(18, 26, FontWeight.Normal),
    bodyMedium = stil(16, 24, FontWeight.Normal),
    bodySmall = stil(15, 22, FontWeight.Normal),
    labelLarge = stil(19, 24, FontWeight.Bold),
    labelMedium = stil(16, 20, FontWeight.Bold),
    labelSmall = stil(14, 18, FontWeight.Bold),
)

/** Eşit genişlikli rakamlar (saatler alt alta hizalı). */
val RakamStili = TextStyle(fontFeatureSettings = "tnum")
