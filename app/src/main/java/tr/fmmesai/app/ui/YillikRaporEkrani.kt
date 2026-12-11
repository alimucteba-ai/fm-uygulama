package tr.fmmesai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.AlanEtiketi
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.BolumluSecici
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.OzetKutusu
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.UstundeTuruncu
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.YillikRaporHesabi
import tr.fmmesai.app.veri.YillikRaporHesabi.FarkTuru
import tr.fmmesai.app.veri.YillikRaporHesabi.Siralama
import java.time.LocalDate
import java.time.Year
import kotlin.math.roundToInt

private val AY_KISA = listOf("Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara")

private fun kisaTarih(iso: String?): String = iso?.let {
    try {
        val d = LocalDate.parse(it)
        "%02d.%02d.%04d".format(java.util.Locale.ROOT, d.dayOfMonth, d.monthValue, d.year)
    } catch (e: Exception) {
        it
    }
} ?: "—"

/** Yıllık mesai raporu (yalnız yönetici) — TASARIM §9.3. */
@Composable
fun YillikRapor(vm: AnaViewModel, modifier: Modifier = Modifier) {
    val yil by vm.yillikYil.collectAsState()
    val durum by vm.yillik.collectAsState()
    val ilerleme by vm.yillikIlerleme.collectAsState()
    val personel by vm.personel.collectAsState()
    var yerleske by rememberSaveable { mutableStateOf("Tümü") }
    var siralama by rememberSaveable { mutableStateOf(Siralama.SAAT.name) }
    var artan by rememberSaveable { mutableStateOf(true) }
    var acik by rememberSaveable { mutableStateOf("") }
    val csv = rememberCsvEylemleri(vm)

    LaunchedEffect(Unit) {
        if (durum.veri.isEmpty() && !durum.yukleniyor) vm.yillikYukle()
    }

    val ozet = remember(durum.veri, personel.veri, yil, yerleske, siralama, artan) {
        YillikRaporHesabi.hesapla(
            kayitlar = durum.veri,
            personel = personel.veri,
            yil = yil,
            yerleske = yerleske.takeIf { it != "Tümü" },
            siralama = Siralama.valueOf(siralama),
            artan = artan,
        )
    }
    val enYuksek = ozet.satirlar.maxOfOrNull { it.toplamDk } ?: 0

    Column(modifier.fillMaxSize()) {
        val il = ilerleme
        if (il != null) {
            LinearProgressIndicator(
                progress = { il.first.toFloat() / il.second.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Olcu.ListeKenar, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "ust") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DonemSecici(
                        metin = "$yil",
                        onceki = { vm.yillikYukle(yil - 1) },
                        sonraki = { vm.yillikYukle(yil + 1) },
                        sonrakiEtkin = yil < Year.now().value,
                        oncekiAciklama = "Önceki yıl",
                        sonrakiAciklama = "Sonraki yıl",
                    )
                    BolumluSecici(
                        secenekler = YERLESKE_SECENEKLERI,
                        secili = yerleske,
                        onSec = { yerleske = it },
                        etiket = { it },
                        rozet = { if (it == "Tümü") null else it },
                    )
                    Column {
                        AlanEtiketi("Sıralama")
                        BolumluSecici(
                            secenekler = listOf(Siralama.SAAT.name, Siralama.ADET.name),
                            secili = siralama,
                            onSec = {
                                if (it == siralama) {
                                    artan = !artan
                                } else {
                                    siralama = it
                                    artan = true
                                }
                            },
                            etiket = {
                                (if (it == Siralama.SAAT.name) "Saat" else "Adet") +
                                    if (it == siralama) (if (artan) " ↑" else " ↓") else ""
                            },
                        )
                    }
                    if (il != null) {
                        Bant("Kayıtlar yükleniyor: ${il.first}/12 ay", tur = BantTuru.BILGI, ikon = R.drawable.ik_kum_saati)
                    }
                    durum.hata?.let {
                        Bant("Güncel veri alınamadı ($it). Cihazdaki son bilgiler gösteriliyor.", tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi)
                    }
                    if (personel.veri.isEmpty()) {
                        Bant("Personel listesi yok; yalnız FM kaydı olan kişiler gösteriliyor.", tur = BantTuru.UYARI)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OzetKutusu("${ozet.personelSayisi}", "personel", Modifier.weight(1f))
                        OzetKutusu("${ozet.fmAdedi}", "FM adedi", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OzetKutusu(FmKurallari.saatOndalik(ozet.toplamDk), "toplam saat", Modifier.weight(1f), koyu = true)
                        OzetKutusu(FmKurallari.saatOndalik(ozet.ortalamaDk.roundToInt()), "ortalama saat", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FmButon(
                            "CSV paylaş",
                            onClick = { vm.yillikCsvHazirla(ozet).let { (ad, icerik) -> csv.paylas(ad, icerik) } },
                            tur = ButonTuru.IKINCIL,
                            ikon = R.drawable.ik_paylas,
                            enabled = ozet.satirlar.isNotEmpty() && il == null,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = Olcu.DokunmaEnAz),
                        )
                        FmButon(
                            "İndirilenler'e",
                            onClick = { vm.yillikCsvHazirla(ozet).let { (ad, icerik) -> csv.kaydet(ad, icerik) } },
                            tur = ButonTuru.IKINCIL,
                            ikon = R.drawable.ik_indir,
                            enabled = ozet.satirlar.isNotEmpty() && il == null,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = Olcu.DokunmaEnAz),
                        )
                    }
                }
            }
            if (ozet.satirlar.isEmpty() && il == null && !durum.yukleniyor) {
                item(key = "bos") { Bant("Bu yıl için kayıt veya personel yok.", tur = BantTuru.BILGI, ikon = R.drawable.ik_takvim) }
            }
            items(ozet.satirlar, key = { "y|" + it.sicil }) { s ->
                YillikSatirKarti(
                    s = s,
                    oran = if (enYuksek > 0) s.toplamDk.toFloat() / enYuksek else 0f,
                    acik = acik == s.sicil,
                    tikla = { acik = if (acik == s.sicil) "" else s.sicil },
                )
            }
        }
    }
}

@Composable
private fun YillikSatirKarti(s: YillikRaporHesabi.Satir, oran: Float, acik: Boolean, tikla: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    FmKart(serit = hatRengi(s.yerleske), onClick = tikla) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasHarf(s.ad, boyut = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.ad, style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sicil ${s.sicil}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        if (s.yerleske.isNotEmpty()) {
                            Text(" · ", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            HatRozeti(s.yerleske, boyut = 28.dp)
                        }
                        Text(" · ${s.adet} FM", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                    if (!s.listedeVar) DurumCipi("listede yok", CipTuru.NOTR, ikon = R.drawable.ik_bilgi)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        FmKurallari.saatOndalik(s.toplamDk),
                        style = MaterialTheme.typography.titleLarge.merge(RakamStili).copy(fontSize = 22.sp),
                    )
                    Text("sa", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
                Icon(
                    painterResource(R.drawable.ik_asagi),
                    contentDescription = if (acik) "Aylık dağılımı kapat" else "Aylık dağılım",
                    modifier = Modifier
                        .size(Olcu.Ikon)
                        .rotate(if (acik) 180f else 0f),
                )
            }
            SaatCubugu(oran)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Son FM: ${kisaTarih(s.sonFm)}",
                    style = MaterialTheme.typography.bodyMedium.merge(RakamStili),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    YillikRaporHesabi.farkMetni(s),
                    style = MaterialTheme.typography.labelMedium,
                    color = when (s.farkTuru) {
                        FarkTuru.ALTINDA -> ek.basari
                        FarkTuru.USTUNDE -> UstundeTuruncu
                        FarkTuru.ORTALAMADA -> cs.onSurfaceVariant
                    },
                    textAlign = TextAlign.End,
                )
            }
            if (acik) AylikDagilim(s.aylikDk)
        }
    }
}

/** 12 aylık dağılım: Oca…Ara saat çubukları + değerler. */
@Composable
private fun AylikDagilim(aylikDk: List<Int>) {
    val cs = MaterialTheme.colorScheme
    val enYuksek = aylikDk.maxOrNull()?.takeIf { it > 0 } ?: 1
    val aciklama = AY_KISA.indices.joinToString(", ") { "${AY_KISA[it]} ${YillikRaporHesabi.saatKisa(aylikDk.getOrElse(it) { 0 })} sa" }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .semantics { contentDescription = "Aylık dağılım: $aciklama" },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 0 until 12) {
            val dk = aylikDk.getOrElse(i) { 0 }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (dk > 0) YillikRaporHesabi.saatKisa(dk) else "",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .width(14.dp)
                        .height((64f * dk / enYuksek).coerceAtLeast(if (dk > 0) 3f else 1f).dp)
                        .background(if (dk > 0) cs.primary else cs.surfaceVariant)
                )
                Text(AY_KISA[i], style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
