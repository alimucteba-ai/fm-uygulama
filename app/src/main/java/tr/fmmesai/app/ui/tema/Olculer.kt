package tr.fmmesai.app.ui.tema

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// TASARIM-V3 §5
object Olcu {
    val Bosluk1 = 4.dp
    val Bosluk2 = 8.dp
    val Bosluk3 = 12.dp
    val Bosluk4 = 16.dp
    val Bosluk5 = 24.dp
    val Bosluk6 = 32.dp
    val EkranKenar = 16.dp
    val ListeKenar = 14.dp
    val DokunmaEnAz = 56.dp
    val ButonYukseklik = 64.dp
    val AlanYukseklik = 64.dp
    val SecimYukseklik = 60.dp
    val SatirYukseklik = 64.dp
    val KisiSatiri = 70.dp
    val IkonButon = 56.dp
    val KartIkonButon = 48.dp
    val Ikon = 24.dp
    val IkonBuyuk = 28.dp
    val UstCubuk = 64.dp
    val Serit = 6.dp
}

// Yön B köşeleri: kart/alan/bant 6 dp, buton 8 dp, diyalog 10 dp, çip 14 dp
object Kose {
    val Kart = RoundedCornerShape(6.dp)
    val Buton = RoundedCornerShape(8.dp)
    val Diyalog = RoundedCornerShape(10.dp)
    val Cip = RoundedCornerShape(14.dp)
}

val FmSekiller = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(10.dp),
)
