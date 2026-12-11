package tr.fmmesai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.veri.Oturum

/** Ayarlar / Hakkında — TASARIM §5.7. */
@Composable
fun AyarlarEkrani(vm: AnaViewModel, oturum: Oturum, geri: () -> Unit, sifreDegistir: () -> Unit) {
    val kuyruk by vm.kuyruk.collectAsState()
    val guncelleme by vm.guncelleme.collectAsState()
    var cikisSor by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(topBar = { UstCubuk("Ayarlar / Hakkında", geri = geri) }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Kullanıcı", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("${oturum.ad} (${oturum.kullanici})", style = MaterialTheme.typography.titleMedium)
                    Text(if (oturum.yonetici) "Rol: Yönetici" else "Rol: Personel")
                    Text("Kullanıcı adı: ${oturum.kullanici}")
                    Text("Gönderilmemiş kayıt: ${kuyruk.size}")
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Hakkında", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("FM Mesai sürüm ${vm.surumAdi}", style = MaterialTheme.typography.titleMedium)
                    Text("Fazla mesai kayıtları güvenli veri deposunda tutulur; güncelleme veri kaybına yol açmaz.")
                    guncelleme?.let { Text("Yeni sürüm var: ${it.etiket}", color = MaterialTheme.colorScheme.error) }
                }
            }
            OutlinedButton(onClick = sifreDegistir, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Şifre değiştir")
            }
            OutlinedButton(onClick = { vm.guncellemeDenetle(sessiz = false) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Güncellemeleri denetle")
            }
            OutlinedButton(
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vm.indirmeLinki))) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("Son sürümü indir")
            }
            OutlinedButton(onClick = { vm.personelYenile(); vm.kuyruguGonder() }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Verileri yenile ve bekleyenleri gönder")
            }
            Button(
                onClick = { cikisSor = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("Oturumu kapat")
            }
        }
    }

    if (cikisSor) {
        AlertDialog(
            onDismissRequest = { cikisSor = false },
            title = { Text("Oturum kapatılsın mı?") },
            text = {
                Text(
                    "Cihazdaki tüm FM verileri silinir ve tekrar giriş için şifre gerekir." +
                        if (kuyruk.isNotEmpty()) "\n\nDİKKAT: Gönderilmemiş ${kuyruk.size} kayıt da silinecek!" else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    cikisSor = false
                    vm.cikis()
                }) { Text("Oturumu kapat") }
            },
            dismissButton = { TextButton(onClick = { cikisSor = false }) { Text("Vazgeç") } },
        )
    }
}
