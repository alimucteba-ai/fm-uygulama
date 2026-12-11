package tr.fmmesai.app.ui.tema

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/** Uygulama teması: her zaman açık (TASARIM-V3 §2.1 karar 4), Yön B. */
@Composable
fun FmTema(icerik: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFmEkRenkler provides ekRenklerB) {
        MaterialTheme(
            colorScheme = renklerB,
            typography = FmTipografi,
            shapes = FmSekiller,
            content = icerik,
        )
    }
}

object FmTema {
    /** Material dışı renkler: FmTema.ek.basari ... */
    val ek: FmEkRenkler
        @Composable @ReadOnlyComposable
        get() = LocalFmEkRenkler.current
}

/** Türkçe yerel ayar (büyük harf, ay adları). */
val TrYerel: java.util.Locale = java.util.Locale.forLanguageTag("tr-TR")
