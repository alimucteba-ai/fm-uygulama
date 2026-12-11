package tr.fmmesai.app.ui.bilesen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    Dialog(
        onDismissRequest = { if (kapatilabilir) onKapat() },
        properties = DialogProperties(
            dismissOnBackPress = kapatilabilir,
            dismissOnClickOutside = kapatilabilir,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            shape = Kose.Diyalog,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column {
                Column(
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
                            .heightIn(min = 76.dp)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ikon != null) {
                            Icon(painterResource(ikon), contentDescription = null, tint = FmTema.ek.vurgu, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.width(14.dp))
                        }
                        Column {
                            Text(baslik, style = MaterialTheme.typography.headlineSmall, color = Color.White)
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
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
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
