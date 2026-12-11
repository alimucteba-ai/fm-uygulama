package tr.fmmesai.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Personel

/** Seçili yerleşkenin aktif personeli, Türkçe karaktere duyarsız arama — TASARIM §5.3. */
@Composable
fun PersonelEkrani(vm: AnaViewModel, geri: () -> Unit, personelSecildi: (Personel) -> Unit) {
    val yerleske by vm.yerleske.collectAsState()
    val durum by vm.personel.collectAsState()
    var sorgu by rememberSaveable { mutableStateOf("") }

    val liste = remember(durum.veri, yerleske, sorgu) {
        durum.veri
            .filter { it.aktif && FmKurallari.yerleskeNormal(it.yerleske) == yerleske }
            .filter { FmKurallari.personelEslesir(it, sorgu) }
            .distinctBy { it.sicil + "|" + it.yerleske }
            .sortedBy { FmKurallari.aramaNormal(it.ad) }
    }

    Scaffold(
        topBar = {
            UstCubuk("$yerleske – Personel", geri = geri) {
                IconButton(onClick = { vm.personelYenile() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Yenile")
                }
            }
        },
    ) { ic ->
        Column(Modifier.padding(ic).fillMaxSize()) {
            if (durum.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(
                value = sorgu,
                onValueChange = { sorgu = it },
                placeholder = { Text("Ad veya sicil ara") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (sorgu.isNotEmpty()) {
                        IconButton(onClick = { sorgu = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Temizle") }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            )
            durum.hata?.let { h ->
                val metin = if (durum.veri.isNotEmpty()) "Liste güncellenemedi ($h). Cihazdaki son liste gösteriliyor." else h
                BilgiKarti(metin, uyari = durum.veri.isEmpty(), modifier = Modifier.padding(horizontal = 12.dp))
            }
            Text(
                "${liste.size} kişi",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(liste, key = { it.sicil + "|" + it.yerleske }) { p ->
                    ListItem(
                        headlineContent = { Text(p.ad) },
                        supportingContent = { Text("Sicil: ${FmKurallari.sicilNormal(p.sicil)}") },
                        modifier = Modifier.clickable { personelSecildi(p) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
