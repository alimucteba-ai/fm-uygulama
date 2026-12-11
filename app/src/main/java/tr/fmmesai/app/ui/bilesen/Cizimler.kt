package tr.fmmesai.app.ui.bilesen

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import tr.fmmesai.app.ui.tema.RenkB

/*
 * Yön B süs çizimleri (TASARIM-V3 §6 "Cizimler"). Hepsi dekoratif; TalkBack okumaz.
 * Özgün, basit Canvas çizimleri: katener (taşıyıcı tel + kontak teli + direkler), metro aracı, gerilim şeridi.
 */

/** Üst çubuk ve başlık bandı için katener deseni. */
@Composable
fun KatenerDeseni(modifier: Modifier = Modifier, renk: Color = RenkB.Desen) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val kalin = 1.6f * density
        val aralik = 84f * density
        val ustY = h * 0.22f
        val telY = h * 0.42f
        val kontakY = telY + 9f * density
        var x = aralik * 0.35f
        val direkler = mutableListOf<Float>()
        while (x < w + aralik) {
            direkler += x
            x += aralik
        }
        for (d in direkler) {
            drawLine(renk, Offset(d, ustY), Offset(d, h), kalin, StrokeCap.Round)
            drawLine(renk, Offset(d - 12f * density, ustY + 4f * density), Offset(d, ustY + 4f * density), kalin, StrokeCap.Round)
        }
        val tasiyici = Path().apply {
            moveTo(0f, telY)
            var onceki = 0f
            for (d in direkler) {
                quadraticBezierTo((onceki + d) / 2f, telY + 8f * density, d, telY)
                onceki = d
            }
        }
        drawPath(tasiyici, renk, style = Stroke(width = kalin))
        drawLine(renk, Offset(0f, kontakY), Offset(w, kontakY), kalin)
        // askı telleri
        for (i in 0 until direkler.size - 1) {
            val orta = (direkler[i] + direkler[i + 1]) / 2f
            drawLine(renk, Offset(orta, telY + 6f * density), Offset(orta, kontakY), kalin * 0.7f)
        }
    }
}

/** Ana ekran / giriş başlığı: katener + ray + basit metro aracı silüeti (sarı pantograf). */
@Composable
fun HatBaslikCizimi(modifier: Modifier = Modifier, renk: Color = RenkB.Desen, vurgu: Color = RenkB.Vurgu) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val d = density
        clipRect {
            // katener
            val telY = h * 0.18f
            drawLine(renk, Offset(0f, telY), Offset(w, telY), 1.6f * d)
            var x = 40f * d
            while (x < w) {
                drawLine(renk, Offset(x, telY - 10f * d), Offset(x, h * 0.92f), 1.6f * d)
                x += 110f * d
            }
            // ray
            val rayY = h * 0.92f
            drawLine(renk, Offset(0f, rayY), Offset(w, rayY), 2f * d)
            var t = 6f * d
            while (t < w) {
                drawLine(renk, Offset(t, rayY), Offset(t + 8f * d, rayY + 5f * d), 1.4f * d)
                t += 18f * d
            }
            // araç gövdesi
            val govdeG = (w * 0.62f).coerceAtMost(300f * d)
            val govdeY = h * 0.45f
            val govdeH = h * 0.38f
            val sol = (w - govdeG) / 2f
            drawRoundRect(renk, Offset(sol, govdeY), Size(govdeG, govdeH), CornerRadius(8f * d), style = Stroke(2f * d))
            // pencereler
            val pencereSay = 5
            val pg = govdeG / (pencereSay * 1.6f)
            for (i in 0 until pencereSay) {
                val px = sol + pg * 0.5f + i * pg * 1.55f
                drawRoundRect(renk, Offset(px, govdeY + govdeH * 0.2f), Size(pg, govdeH * 0.35f), CornerRadius(2f * d))
            }
            // pantograf (sarı) gövdeden tele
            val pMerkez = sol + govdeG / 2f
            drawLine(vurgu, Offset(pMerkez - 10f * d, govdeY), Offset(pMerkez + 6f * d, telY + 10f * d), 2.2f * d, StrokeCap.Round)
            drawLine(vurgu, Offset(pMerkez + 6f * d, telY + 10f * d), Offset(pMerkez - 4f * d, telY + 2f * d), 2.2f * d, StrokeCap.Round)
            drawLine(vurgu, Offset(pMerkez - 14f * d, telY + 2f * d), Offset(pMerkez + 6f * d, telY + 2f * d), 2.6f * d, StrokeCap.Round)
        }
    }
}

/** Sarı-siyah yüksek gerilim şeridi (zorunlu güncelleme penceresi). */
@Composable
fun TehlikeSeridi(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRect(RenkB.Vurgu)
        val h = size.height
        val adim = h * 1.6f
        var x = -h
        while (x < size.width + h) {
            val p = Path().apply {
                moveTo(x, h)
                lineTo(x + h, 0f)
                lineTo(x + h + adim / 2f, 0f)
                lineTo(x + adim / 2f, h)
                close()
            }
            drawPath(p, RenkB.VurguUst)
            x += adim
        }
    }
}
