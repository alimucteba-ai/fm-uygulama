package tr.fmmesai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.bilesen.KatenerDeseni
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Olcu
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Üst çubuk (Yön B): 64 dp grafit, sağda soluk katener deseni, altta 4 dp sarı "gerilim" şeridi.
 * İkon butonlar 56 dp / 28 dp ikon. İmza v2 ile aynı (+ isteğe bağlı başlık önü: hat rozeti).
 */
@Composable
fun UstCubuk(
    baslik: String,
    geri: (() -> Unit)? = null,
    baslikOnu: (@Composable () -> Unit)? = null,
    eylemler: @Composable RowScope.() -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(cs.primary)
    ) {
        Box(
            Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .height(Olcu.UstCubuk)
        ) {
            KatenerDeseni(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.55f)
                    .alpha(0.35f),
                renk = FmTema.ek.desen,
            )
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (geri != null) {
                        IkonButon(R.drawable.ik_geri, "Geri", geri)
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                    if (baslikOnu != null) {
                        baslikOnu()
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        baslik,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    eylemler()
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(FmTema.ek.vurgu)
        )
    }
}

/** Yükleniyor: pantograf ikonu + gösterge + 18 sp metin. */
@Composable
fun YukleniyorKutusu(metin: String = "Yükleniyor…") {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(
                painterResource(R.drawable.ik_pantograf),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(metin, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** v2 imzası korunur; içi Bant'a yönlenir (uyari = true → hata türü). */
@Composable
fun BilgiKarti(metin: String, uyari: Boolean = false, modifier: Modifier = Modifier, eylem: @Composable (() -> Unit)? = null) {
    Bant(metin = metin, modifier = modifier, tur = if (uyari) BantTuru.HATA else BantTuru.BILGI, sag = eylem)
}

private val trLocale: Locale = Locale.forLanguageTag("tr-TR")
private val tarihGoster: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy EEE", trLocale)
private val ayGoster: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", trLocale)

fun tarihMetni(tarih: String): String = try {
    LocalDate.parse(tarih).format(tarihGoster)
} catch (e: Exception) {
    tarih
}

fun tarihMetni(tarih: LocalDate): String = tarih.format(tarihGoster)

private val tarihSaatGoster: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", trLocale)

/** ISO-8601 ofsetli zaman → "GG.AA.YYYY SS:DD". */
fun tarihSaatMetni(iso: String): String = try {
    java.time.OffsetDateTime.parse(iso).format(tarihSaatGoster)
} catch (e: Exception) {
    iso
}

fun ayMetni(ay: YearMonth): String = ay.format(ayGoster).replaceFirstChar { it.titlecase(trLocale) }
