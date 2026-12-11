package tr.fmmesai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.veri.Oturum

/** Yerleşke seçimi (ana ekran) — TASARIM §5.2. */
@Composable
fun AnaEkran(
    vm: AnaViewModel,
    oturum: Oturum,
    yerleskeSecildi: (String) -> Unit,
    kayitlarimaGit: () -> Unit,
    raporaGit: () -> Unit,
    ayarlaraGit: () -> Unit,
    kullanicilaraGit: () -> Unit,
) {
    val sonYerleske by vm.yerleske.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    val gonderiliyor by vm.gonderiliyor.collectAsState()
    val guncelleme by vm.guncelleme.collectAsState()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            UstCubuk("FM Mesai") {
                IconButton(onClick = ayarlaraGit) {
                    Icon(Icons.Filled.Settings, contentDescription = "Ayarlar")
                }
            }
        },
    ) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Hoş geldiniz, ${oturum.ad}",
                style = MaterialTheme.typography.titleMedium,
            )

            guncelleme?.let { s ->
                BilgiKarti("Yeni sürüm var (${s.etiket}).") {
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vm.indirmeLinki)))
                    }) { Text("İndir") }
                }
            }

            if (kuyruk.isNotEmpty()) {
                BilgiKarti("Gönderilmemiş ${kuyruk.size} kayıt var.", uyari = true) {
                    TextButton(onClick = { vm.kuyruguGonder() }, enabled = !gonderiliyor) {
                        Text(if (gonderiliyor) "Gönderiliyor…" else "Şimdi gönder")
                    }
                }
            }

            Text("FM girişi için yerleşke seçin", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                for (y in listOf("M2", "M7")) {
                    val secili = y == sonYerleske
                    Card(
                        onClick = { yerleskeSecildi(y) },
                        modifier = Modifier
                            .weight(1f)
                            .height(120.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (secili) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (secili) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(y, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                            Text(if (secili) "son seçim" else "yerleşke", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            OutlinedButton(onClick = kayitlarimaGit, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Kayıtlarım")
            }
            if (oturum.yonetici) {
                OutlinedButton(onClick = raporaGit, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Aylık rapor")
                }
                OutlinedButton(onClick = kullanicilaraGit, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Kullanıcılar")
                }
            }
            OutlinedButton(onClick = ayarlaraGit, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Ayarlar / Hakkında")
            }
        }
    }
}
