package tr.fmmesai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Mavi = Color(0xFF0B5394)

private val acikRenkler = lightColorScheme(
    primary = Mavi,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E3F7),
    onPrimaryContainer = Color(0xFF001C3A),
    secondary = Color(0xFF4F6278),
    tertiary = Color(0xFF8A5100),
)

private val koyuRenkler = darkColorScheme(
    primary = Color(0xFFA6C8FF),
    onPrimary = Color(0xFF00315F),
    primaryContainer = Color(0xFF0B4785),
    onPrimaryContainer = Color(0xFFD5E3FF),
)

@Composable
fun FmTema(icerik: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) koyuRenkler else acikRenkler,
        content = icerik,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UstCubuk(baslik: String, geri: (() -> Unit)? = null, eylemler: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(baslik) },
        navigationIcon = {
            if (geri != null) {
                IconButton(onClick = geri) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                }
            }
        },
        actions = eylemler,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primary,
            titleContentColor = MaterialTheme.colorScheme.onPrimary,
            navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
            actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
fun YukleniyorKutusu(metin: String = "Yükleniyor…") {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator()
            Text(metin)
        }
    }
}

@Composable
fun BilgiKarti(metin: String, uyari: Boolean = false, modifier: Modifier = Modifier, eylem: @Composable (() -> Unit)? = null) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (uyari) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (uyari) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(metin, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (eylem != null) eylem()
        }
    }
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
