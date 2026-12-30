package tr.fmmesai.app.ui.bilesen

import android.view.WindowManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose

/**
 * Diyalog (TASARIM-V3 §6, Yön B): 10 dp köşe, 76 dp koyu başlık bandı (ikon + başlık), altında sarı şerit;
 * zorunlu güncellemede üstte sarı-siyah şerit. Metin 18 sp; butonlar alt alta, tam genişlik, 64 dp (birincil üstte).
 * kapatilabilir = false → geri tuşu ve dışarı dokunma kapatmaz.
 */
@Composable
fun FmDiyalog(
    baslik: String,
    onKapat: () -> Unit,
    @DrawableRes ikon: Int? = null,
    altBaslik: String? = null,
    kapatilabilir: Boolean = true,
    tehlikeSeridi: Boolean = false,
    icerik: @Composable ColumnScope.() -> Unit,
    butonlar: @Composable ColumnScope.() -> Unit,
) {
    val enCok = kullanilabilirYukseklik()
    // Klavye açıkken yer azsa başlık küçülür (dikey, kısa ekran); çok azsa (yatay) gizlenir ve düğmeler içerikle kayar.
    val dar = klavyeAcik() && enCok < 360.dp
    val tumuKayar = klavyeAcik() && enCok < AlcakSinir
    val tumKaydirma = rememberScrollState()
    val icerikKaydirma = rememberScrollState()
    Dialog(
        onDismissRequest = { if (kapatilabilir) onKapat() },
        properties = DialogProperties(
            dismissOnBackPress = kapatilabilir,
            dismissOnClickOutside = kapatilabilir,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val pencere = (LocalView.current.parent as? DialogWindowProvider)?.window
        // Klavye açılınca pencere klavyenin üstüne taşınır; enCok da küçülür, düğmeler görünür kalır.
        SideEffect { pencere?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        Surface(
            modifier = Modifier
                .heightIn(max = enCok)
                .padding(horizontal = 18.dp, vertical = if (dar) 8.dp else 24.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            shape = Kose.Diyalog,
            color = MaterialTheme.colorScheme.surface,
        ) {
            // İçeriğin yeri değişmez, yalnız kaydırma değişir; böylece odak ve klavye korunur.
            Column(if (tumuKayar) Modifier.verticalScroll(tumKaydirma) else Modifier) {
                if (!tumuKayar) Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                ) {
                    if (tehlikeSeridi) {
                        TehlikeSeridi(
                            Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (dar) 40.dp else 76.dp)
                            .padding(horizontal = 20.dp, vertical = if (dar) 4.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ikon != null) {
                            Icon(painterResource(ikon), contentDescription = null, tint = FmTema.ek.vurgu, modifier = Modifier.size(if (dar) 24.dp else 32.dp))
                            Spacer(Modifier.width(14.dp))
                        }
                        Column {
                            Text(
                                baslik,
                                style = if (dar) MaterialTheme.typography.titleSmall else MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                            )
                            if (altBaslik != null) {
                                Text(altBaslik, style = MaterialTheme.typography.bodyMedium, color = Color.White)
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
                Column(
                    modifier = (if (tumuKayar) Modifier else Modifier.weight(1f, fill = false).verticalScroll(icerikKaydirma))
                        .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = icerik,
                )
                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = butonlar,
                )
            }
        }
    }
}

/**
 * Sistem çubukları ve klavye dışında kalan yükseklik (ana pencereden okunur).
 * Android 15'te Dialog penceresi bu alana sığdırılır ama Compose içeriği tam ekran boyunda ölçer; sınır verilmezse
 * uzun diyalogların alt düğmesi gezinme tuşlarının altında kalır.
 */
@Composable
internal fun kullanilabilirYukseklik(): Dp {
    val yogunluk = LocalDensity.current
    val ic = WindowInsets.systemBars.union(WindowInsets.ime)
    val tam = LocalView.current.rootView.height
    if (tam <= 0) return Dp.Infinity
    return with(yogunluk) { (tam - ic.getTop(this) - ic.getBottom(this)).coerceAtLeast(0).toDp() }
}

/** Klavye açıkken bu yüksekliğin altında sabit düğmelere yer yoktur; düğmeler içerikle birlikte kayar. */
internal val AlcakSinir = 240.dp

@Composable
internal fun klavyeAcik(): Boolean {
    val yogunluk = LocalDensity.current
    return WindowInsets.ime.getBottom(yogunluk) > WindowInsets.navigationBars.getBottom(yogunluk)
}

/** Diyalog gövde metni: 18 sp, ortalı. */
@Composable
fun DiyalogMetni(metin: String, modifier: Modifier = Modifier) {
    Text(
        metin,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}
