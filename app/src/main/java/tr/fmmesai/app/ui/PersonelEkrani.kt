package tr.fmmesai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Personel

/** Seçili yerleşkenin aktif personeli, Türkçe karaktere duyarsız arama — TASARIM §5.3, V3 §7-4. */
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
            UstCubuk("Personel", geri = geri, baslikOnu = { HatRozeti(yerleske, boyut = 36.dp) }) {
                IkonButon(R.drawable.ik_yenile, "Yenile", { vm.personelYenile() })
            }
        },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
        ) {
            if (durum.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            Column(
                Modifier.padding(start = Olcu.ListeKenar, end = Olcu.ListeKenar, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FmAlan(
                    etiket = "",
                    deger = sorgu,
                    degisti = { sorgu = it },
                    ikon = R.drawable.ik_ara,
                    yerTutucu = "Ad veya sicil ara",
                    klavye = KeyboardOptions(imeAction = ImeAction.Search),
                    sag = if (sorgu.isNotEmpty()) {
                        { IkonButon(R.drawable.ik_kapat, "Temizle", { sorgu = "" }, renk = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    },
                )
                durum.hata?.let { h ->
                    val metin = if (durum.veri.isNotEmpty()) "Liste güncellenemedi ($h). Cihazdaki son liste gösteriliyor." else h
                    Bant(metin, tur = if (durum.veri.isEmpty()) BantTuru.HATA else BantTuru.UYARI)
                }
                Text(
                    "${liste.size} kişi · FM girmek için kişiye dokunun",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = Olcu.ListeKenar, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(liste, key = { it.sicil + "|" + it.yerleske }) { p ->
                    FmKart(serit = hatRengi(p.yerleske), onClick = { personelSecildi(p) }) {
                        Row(
                            Modifier
                                .heightIn(min = Olcu.KisiSatiri)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasHarf(p.ad)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.ad, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Sicil ${FmKurallari.sicilNormal(p.sicil)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                painterResource(R.drawable.ik_ileri),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Olcu.Ikon),
                            )
                        }
                    }
                }
            }
        }
    }
}
