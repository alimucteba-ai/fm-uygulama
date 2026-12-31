package tr.fmmesai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.MenuSatiri
import tr.fmmesai.app.ui.bilesen.RolCipi
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.veri.Oturum

/** Ayarlar / Hakkında — TASARIM §5.7, V3 §7-9. */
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
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Profil
            FmKart {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasHarf(oturum.ad, boyut = 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(oturum.ad, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Kullanıcı adı: ${oturum.kullanici}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RolCipi(oturum.rol)
                            if (kuyruk.isNotEmpty()) {
                                DurumCipi("${kuyruk.size} bekleyen", CipTuru.UYARI, ikon = R.drawable.ik_kum_saati)
                            }
                        }
                    }
                }
            }
            // Hakkında
            FmKart {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("FM Mesai sürüm ${vm.surumAdi}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Fazla mesai kayıtları güvenli veri deposunda tutulur; güncelleme veri kaybına yol açmaz.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    guncelleme?.let {
                        DurumCipi("Yeni sürüm var: ${it.etiket}", CipTuru.UYARI, ikon = R.drawable.ik_indir)
                    }
                }
            }
            MenuSatiri(R.drawable.ik_anahtar, "Şifre değiştir", sifreDegistir)
            MenuSatiri(R.drawable.ik_yenile, "Güncellemeleri denetle", { vm.guncellemeDenetle(sessiz = false) })
            MenuSatiri(R.drawable.ik_indir, "Son sürümü indir", {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vm.indirmeLinki)))
            })
            if (oturum.calisan) {
                MenuSatiri(R.drawable.ik_yenile, "Verileri yenile", { vm.calisanYenile() })
            } else {
                MenuSatiri(R.drawable.ik_gonder, "Verileri yenile ve bekleyenleri gönder", {
                    vm.personelYenile()
                    vm.kuyruguGonder()
                })
            }
            Spacer(Modifier.width(8.dp))
            FmButon("Oturumu kapat", onClick = { cikisSor = true }, tur = ButonTuru.TEHLIKE, ikon = R.drawable.ik_cikis)
        }
    }

    if (cikisSor) {
        FmDiyalog(
            baslik = "Oturum kapatılsın mı?",
            onKapat = { cikisSor = false },
            ikon = R.drawable.ik_cikis,
            icerik = {
                DiyalogMetni("Cihazdaki tüm FM verileri silinir ve tekrar giriş için şifre gerekir.")
                if (kuyruk.isNotEmpty()) {
                    Bant("DİKKAT: Gönderilmemiş ${kuyruk.size} kayıt da silinecek!", tur = BantTuru.HATA)
                }
            },
            butonlar = {
                FmButon("Oturumu kapat", onClick = {
                    cikisSor = false
                    vm.cikis()
                }, tur = ButonTuru.TEHLIKE, ikon = R.drawable.ik_cikis)
                FmButon("Vazgeç", onClick = { cikisSor = false }, tur = ButonTuru.IKINCIL)
            },
        )
    }
}
