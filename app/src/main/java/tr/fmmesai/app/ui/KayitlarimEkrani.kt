package tr.fmmesai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Kayit
import java.time.YearMonth

/** Bu ay girdiğim kayıtlar; düzenle / sil; bekleyen kuyruk — TASARIM §5.5. */
@Composable
fun KayitlarimEkrani(vm: AnaViewModel, geri: () -> Unit, duzenle: (Kayit) -> Unit) {
    val ay by vm.kayitlarimAy.collectAsState()
    val durum by vm.kayitlarim.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    val gonderiliyor by vm.gonderiliyor.collectAsState()
    var silinecek by remember { mutableStateOf<Kayit?>(null) }

    // İlk açılışta ve kuyruk boyutu değişince (gönderim bitince) listeyi tazele.
    LaunchedEffect(kuyruk.size) { vm.kayitlarimYukle() }

    val bekleyenIdler = remember(kuyruk) { kuyruk.map { it.kayit.id }.toSet() }
    val toplamDk = durum.veri.sumOf { it.sureDk }

    Scaffold(
        topBar = {
            UstCubuk("Kayıtlarım", geri = geri) {
                IconButton(onClick = { vm.kayitlarimYukle() }) { Icon(Icons.Filled.Refresh, contentDescription = "Yenile") }
            }
        },
    ) { ic ->
        Column(Modifier.padding(ic).fillMaxSize()) {
            if (durum.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth())
            AySecici(ay) { vm.kayitlarimYukle(it) }
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kuyruk.isNotEmpty()) {
                    BilgiKarti("Gönderilmemiş ${kuyruk.size} kayıt var.", uyari = true) {
                        TextButton(onClick = { vm.kuyruguGonder() }, enabled = !gonderiliyor) {
                            Text(if (gonderiliyor) "Gönderiliyor…" else "Şimdi gönder")
                        }
                    }
                }
                durum.hata?.let { BilgiKarti("Güncel liste alınamadı ($it). Cihazdaki son bilgiler gösteriliyor.") }
                Text(
                    "${durum.veri.size} kayıt · toplam ${FmKurallari.sureMetni(toplamDk)} (${FmKurallari.saatOndalik(toplamDk)} saat)",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (durum.veri.isEmpty() && !durum.yukleniyor) {
                    item { Text("Bu ay için kayıt yok.", modifier = Modifier.padding(8.dp)) }
                }
                items(durum.veri, key = { it.id }) { k ->
                    KayitKarti(
                        k = k,
                        bekliyor = k.id in bekleyenIdler,
                        duzenle = { duzenle(k) },
                        sil = { silinecek = k },
                    )
                }
            }
        }
    }

    silinecek?.let { k ->
        SilmeOnayi(k, onayla = {
            vm.sil(k)
            silinecek = null
        }, vazgec = { silinecek = null })
    }
}

@Composable
fun AySecici(ay: YearMonth, degisti: (YearMonth) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = { degisti(ay.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Önceki ay")
        }
        Text(
            ayMetni(ay),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { degisti(ay.plusMonths(1)) }, enabled = ay < YearMonth.now()) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Sonraki ay")
        }
    }
}

@Composable
fun KayitKarti(k: Kayit, bekliyor: Boolean, duzenle: (() -> Unit)?, sil: (() -> Unit)?, adGoster: Boolean = true) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (adGoster) {
                    Text(
                        "${k.ad} (${FmKurallari.sicilNormal(k.sicil)}) · ${k.yerleske}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    "${tarihMetni(k.tarih)}  ${k.baslangic}–${k.bitis}" + (if (k.ertesiGun) " (+1 gün)" else "") +
                        "  ·  ${FmKurallari.sureMetni(k.sureDk)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(k.telafiTuru, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text(k.aciklama, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                if (!adGoster || k.giren.isNotEmpty()) {
                    Text(
                        "Giren: ${k.girenAd}" + (if (k.guncelleyen.isNotEmpty() && k.guncelleyen != k.giren) " · düzenleyen: ${k.guncelleyen}" else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (bekliyor) {
                    Text("Gönderilmeyi bekliyor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
            if (duzenle != null) {
                IconButton(onClick = duzenle) { Icon(Icons.Filled.Edit, contentDescription = "Düzenle") }
            }
            if (sil != null) {
                IconButton(onClick = sil) { Icon(Icons.Filled.Delete, contentDescription = "Sil") }
            }
        }
    }
}

@Composable
fun SilmeOnayi(k: Kayit, onayla: () -> Unit, vazgec: () -> Unit) {
    AlertDialog(
        onDismissRequest = vazgec,
        title = { Text("Kayıt silinsin mi?") },
        text = {
            Text(
                "${k.ad} · ${tarihMetni(k.tarih)} ${k.baslangic}–${k.bitis}\n" +
                    "Kayıt silindi olarak işaretlenir (iz kalır)."
            )
        },
        confirmButton = { TextButton(onClick = onayla) { Text("Sil") } },
        dismissButton = { TextButton(onClick = vazgec) { Text("Vazgeç") } },
    )
}
