package tr.fmmesai.app.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Kayit

private val YERLESKE_SECENEKLERI = listOf("M2", "M7", "Tümü")

/** Aylık rapor (yalnız yönetici) — TASARIM §5.6. */
@Composable
fun RaporEkrani(vm: AnaViewModel, geri: () -> Unit, duzenle: (Kayit) -> Unit) {
    val ay by vm.raporAy.collectAsState()
    val durum by vm.rapor.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    var yerleske by rememberSaveable { mutableStateOf("Tümü") }
    var acik by rememberSaveable { mutableStateOf("") }
    var silinecek by remember { mutableStateOf<Kayit?>(null) }
    var bekleyenCsv by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    if (vm.oturum?.yonetici != true) {
        LaunchedEffect(Unit) { geri() }
        return
    }

    LaunchedEffect(kuyruk.size) { vm.raporYukle() }

    val filtreli = remember(durum.veri, yerleske) {
        durum.veri.filter { !it.silindi && (yerleske == "Tümü" || FmKurallari.yerleskeNormal(it.yerleske) == yerleske) }
    }
    val ozetler = remember(filtreli) { FmKurallari.personelOzetleri(filtreli) }
    val toplamDk = filtreli.sumOf { it.sureDk }
    val bekleyenIdler = remember(kuyruk) { kuyruk.map { it.kayit.id }.toSet() }

    val csvAdi = FmKurallari.csvDosyaAdi(ay.toString(), java.time.LocalDate.now())
    val belgeOlustur = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val icerik = bekleyenCsv
        bekleyenCsv = null
        if (uri != null && icerik != null) {
            vm.mesajGoster(if (CsvDisaAktar.uriyeYaz(context, uri, icerik)) "CSV kaydedildi" else "CSV kaydedilemedi")
        }
    }

    Scaffold(
        topBar = {
            UstCubuk("Aylık rapor", geri = geri) {
                IconButton(onClick = { vm.raporYukle() }) { Icon(Icons.Filled.Refresh, contentDescription = "Yenile") }
            }
        },
    ) { ic ->
        Column(Modifier.padding(ic).fillMaxSize()) {
            if (durum.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth())
            AySecici(ay) { vm.raporYukle(it) }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                for (s in YERLESKE_SECENEKLERI) {
                    FilterChip(selected = yerleske == s, onClick = { yerleske = s }, label = { Text(s) })
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                durum.hata?.let { BilgiKarti("Güncel veri alınamadı ($it). Cihazdaki son bilgiler gösteriliyor.", uyari = true) }
                Text(
                    "${ozetler.size} personel · ${filtreli.size} kayıt · toplam ${FmKurallari.saatOndalik(toplamDk)} saat",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val (ad, icerik) = vm.csvHazirla(filtreli)
                            try {
                                CsvDisaAktar.paylas(context, ad, icerik)
                            } catch (e: Exception) {
                                vm.mesajGoster("Paylaşılamadı: ${e.message}")
                            }
                        },
                        enabled = filtreli.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Text(" Paylaş")
                    }
                    OutlinedButton(
                        onClick = {
                            val (ad, icerik) = vm.csvHazirla(filtreli)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val tamam = CsvDisaAktar.indirilenlereKaydet(context, ad, icerik)
                                vm.mesajGoster(if (tamam) "İndirilenler'e kaydedildi: $ad" else "Kaydedilemedi")
                            } else {
                                bekleyenCsv = icerik
                                belgeOlustur.launch(ad)
                            }
                        },
                        enabled = filtreli.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("İndirilenler'e kaydet")
                    }
                }
                Text(
                    "CSV: $csvAdi (silinmiş kayıtlar hariç)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (ozetler.isEmpty() && !durum.yukleniyor) {
                    item { Text("Bu ay için kayıt yok.", modifier = Modifier.padding(8.dp)) }
                }
                for (o in ozetler) {
                    val acikMi = acik == o.sicil
                    item(key = "o|" + o.sicil) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { acik = if (acikMi) "" else o.sicil },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(o.ad, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Sicil ${o.sicil} · ${o.yerleske} · ${o.adet} kayıt", style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    "${FmKurallari.saatOndalik(o.toplamDk)} sa",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Icon(
                                    if (acikMi) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = if (acikMi) "Kapat" else "Ayrıntı",
                                )
                            }
                        }
                    }
                    if (acikMi) {
                        items(o.kayitlar, key = { "k|" + it.id }) { k ->
                            KayitKarti(
                                k = k,
                                bekliyor = k.id in bekleyenIdler,
                                duzenle = { duzenle(k) },
                                sil = { silinecek = k },
                                adGoster = false,
                            )
                        }
                    }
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
