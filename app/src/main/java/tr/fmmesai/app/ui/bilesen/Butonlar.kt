package tr.fmmesai.app.ui.bilesen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose
import tr.fmmesai.app.ui.tema.Olcu

enum class ButonTuru { ANA, IKINCIL, TEHLIKE, METIN }

/**
 * TASARIM-V3 §6 FmButon: 64 dp, tam genişlik, solda isteğe bağlı 26 dp ikon, labelLarge.
 * ana: sarı dolu + 2 dp grafit kenar; ikincil: beyaz + 2 dp grafit kenar; tehlike: beyaz + kırmızı kenar/yazı;
 * metin: 56 dp, altı çizili. İşlem sürerken dönen gösterge + "Kaydediliyor…". Pasifken %45 opaklık.
 */
@Composable
fun FmButon(
    metin: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tur: ButonTuru = ButonTuru.ANA,
    @DrawableRes ikon: Int? = null,
    @DrawableRes sagIkon: Int? = null,
    enabled: Boolean = true,
    isleniyor: Boolean = false,
    isleniyorMetni: String = "Kaydediliyor…",
) {
    val cs = MaterialTheme.colorScheme
    if (tur == ButonTuru.METIN) {
        TextButton(
            onClick = onClick,
            enabled = enabled && !isleniyor,
            modifier = modifier.heightIn(min = Olcu.DokunmaEnAz),
        ) {
            Text(
                metin,
                style = MaterialTheme.typography.labelLarge,
                textDecoration = TextDecoration.Underline,
                color = cs.primary,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    val ek = FmTema.ek
    val zemin: Color
    val yazi: Color
    val kenar: BorderStroke?
    when (tur) {
        ButonTuru.ANA -> {
            zemin = ek.anaButon
            yazi = ek.anaButonUst
            kenar = ek.anaButonKenar?.let { BorderStroke(2.dp, it) }
        }
        ButonTuru.IKINCIL -> {
            zemin = cs.surface
            yazi = cs.primary
            kenar = BorderStroke(2.dp, cs.primary)
        }
        else -> {
            zemin = cs.surface
            yazi = cs.error
            kenar = BorderStroke(2.dp, cs.error)
        }
    }
    Button(
        onClick = onClick,
        enabled = enabled && !isleniyor,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Olcu.ButonYukseklik)
            .alpha(if (enabled) 1f else 0.45f),
        shape = Kose.Buton,
        colors = ButtonDefaults.buttonColors(
            containerColor = zemin,
            contentColor = yazi,
            disabledContainerColor = zemin,
            disabledContentColor = yazi,
        ),
        border = kenar,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (isleniyor) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = yazi)
            Spacer(Modifier.width(12.dp))
            Text(isleniyorMetni, style = MaterialTheme.typography.labelLarge)
        } else {
            if (ikon != null) {
                Icon(painterResource(ikon), contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(metin, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
            if (sagIkon != null) {
                Spacer(Modifier.width(10.dp))
                Icon(painterResource(sagIkon), contentDescription = null, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/**
 * İkon butonu: üst çubukta 56 dp (çerçevesiz), kart içinde 48 dp çerçeveli. aciklama TalkBack metnidir.
 */
@Composable
fun IkonButon(
    @DrawableRes ikon: Int,
    aciklama: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cerceveli: Boolean = false,
    tehlike: Boolean = false,
    enabled: Boolean = true,
    renk: Color = Color.Unspecified,
    boyut: Dp = if (cerceveli) Olcu.KartIkonButon else Olcu.IkonButon,
) {
    val cs = MaterialTheme.colorScheme
    if (cerceveli) {
        val c = if (tehlike) cs.error else if (renk != Color.Unspecified) renk else cs.primary
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier
                .size(boyut)
                .alpha(if (enabled) 1f else 0.35f),
            shape = Kose.Buton,
            color = cs.surface,
            border = BorderStroke(2.dp, c),
        ) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(ikon), contentDescription = aciklama, tint = c, modifier = Modifier.size(Olcu.Ikon))
            }
        }
    } else {
        val c = if (tehlike) cs.error else if (renk != Color.Unspecified) renk else LocalContentColor.current
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier
                .size(boyut)
                .alpha(if (enabled) 1f else 0.35f),
        ) {
            Icon(painterResource(ikon), contentDescription = aciklama, tint = c, modifier = Modifier.size(Olcu.IkonBuyuk))
        }
    }
}

/** Ekranın altına sabit eylem çubuğu (FM formunda Kaydet, Kullanıcı eklede Vazgeç / Ekle). */
@Composable
fun AltEylemCubugu(icerik: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .navigationBarsPadding()
                .imePadding()
        ) {
            HorizontalDivider(color = FmTema.ek.kartKenar)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Olcu.EkranKenar, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(Olcu.Bosluk2),
                verticalAlignment = Alignment.CenterVertically,
                content = icerik,
            )
        }
    }
}
