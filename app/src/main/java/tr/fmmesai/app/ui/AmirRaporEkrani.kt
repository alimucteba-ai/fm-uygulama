package tr.fmmesai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.BolumluSecici
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.OzetKutusu
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.AmirRaporHesabi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.YerleskeKurallari
import tr.fmmesai.app.veri.YillikRaporHesabi
import tr.fmmesai.app.veri.YillikRaporHesabi.Siralama
import java.time.Year
import kotlin.math.roundToInt

/**
 * Vardiya amiri raporu (TASARIM §11): salt okunur, yalnız kendi hattı, kişi başına toplamlar.
 * Düzenle / sil / CSV / kayıt dökümü yoktur. Hat bu ekranda seçilmez; veri katmanı oturumdan belirler.
 */
@Composable
fun AmirRaporu(vm: AnaViewModel, yillik: Boolean, modifier: Modifier = Modifier) {
    val ay by vm.raporAy.collectAsState()
    val yil by vm.yillikYil.collectAsState()
    val aylikDurum by vm.amirAylik.collectAsState()
    val yillikDurum by vm.amirYillik.collectAsState()
    val ilerleme by vm.yillikIlerleme.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    var siralama by rememberSaveable { mutableStateOf(Siralama.SAAT.name) }
    var artan by rememberSaveable { mutableStateOf(true) }
    var acik by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(yillik, kuyruk.size) {
        if (yillik) vm.amirYillikYukle() else vm.amirAylikYukle()
    }

    val durum = if (yillik) yillikDurum else aylikDurum
    val ozet = durum.veri
    val il = ilerleme
    val satirlar = remember(ozet, siralama, artan) {
        AmirRaporHesabi.sirala(ozet?.satirlar.orEmpty(), Siralama.valueOf(siralama), artan)
    }
    val enYuksek = satirlar.maxOfOrNull { it.toplamDk } ?: 0

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = Olcu.ListeKenar, end = Olcu.ListeKenar, top = 10.dp)) {
            if (yillik) {
                DonemSecici(
                    metin = "$yil",
                    onceki = { vm.amirYillikYukle(yil - 1) },
                    sonraki = { vm.amirYillikYukle(yil + 1) },
                    sonrakiEtkin = yil < Year.now().value,
                    oncekiAciklama = "Önceki yıl",
                    sonrakiAciklama = "Sonraki yıl",
                )
            } else {
                AySecici(ay) { vm.amirAylikYukle(it) }
            }
        }
        if (durum.yukleniyor) {
            if (yillik && il != null) {
                LinearProgressIndicator(
                    progress = { il.first.toFloat() / il.second.coerceAtLeast(1) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            } else {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Olcu.ListeKenar, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "ust") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    durum.hata?.let {
                        Bant(
                            "Güncel veri alınamadı ($it). Cihazdaki son bilgiler gösteriliyor; rapor eksik olabilir.",
                            tur = BantTuru.UYARI,
                            ikon = R.drawable.ik_cevrimdisi,
                        )
                    }
                    if (ozet == null) {
                        if (!durum.yukleniyor) {
                            Bant(YerleskeKurallari.TANIMSIZ_MESAJ, tur = BantTuru.UYARI, ikon = R.drawable.ik_kilit, buyukMetin = true)
                        }
                    } else {
                        AmirOzeti(ozet)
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
                            etiket = { if (it == Siralama.SAAT.name) "Saat" else "Adet" },
                            yonIkonu = { if (it == siralama) (if (artan) 180f else 0f) else null },
                            aciklama = {
                                (if (it == Siralama.SAAT.name) "Saate göre" else "Adede göre") +
                                    if (it == siralama) (if (artan) ", artan" else ", azalan") else ""
                            },
                            yukseklik = 52.dp,
                        )
                        if (satirlar.isEmpty()) {
                            Bant("Hattınızda aktif personel bulunamadı.", tur = BantTuru.BILGI, ikon = R.drawable.ik_bilgi)
                        }
                    }
                }
            }
            if (ozet != null) {
                items(satirlar, key = { "a|" + it.sicil }) { s ->
                    AmirSatirKarti(
                        s = s,
                        hat = ozet.hat,
                        oran = if (enYuksek > 0) s.toplamDk.toFloat() / enYuksek else 0f,
                        yil = if (yillik) ozet.donem.yil else null,
                        acik = yillik && acik == s.sicil,
                        tikla = { acik = if (acik == s.sicil) "" else s.sicil },
                    )
                }
            }
        }
    }
}

/** Özet kutuları (2×2) ve düzenli kuralının tek satırlık açıklaması (§11.3). */
@Composable
private fun AmirOzeti(ozet: AmirRaporHesabi.Ozet) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OzetKutusu("${ozet.personelSayisi}", "personel", Modifier.weight(1f), kucuk = true)
            OzetKutusu("${ozet.fmAdedi}", "FM", Modifier.weight(1f), kucuk = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OzetKutusu(FmKurallari.saatOndalik(ozet.toplamDk), "toplam saat", Modifier.weight(1f), koyu = true, kucuk = true)
            OzetKutusu(
                ozet.ortalamaDk?.let { FmKurallari.saatOndalik(it.roundToInt()) } ?: "—",
                "düzenli ort. (${ozet.duzenliSayisi} kişi)",
                Modifier.weight(1f),
                kucuk = true,
            )
        }
        DuzenliKuralMetni(aylik = ozet.donem.ay != null)
    }
}

/** Düzenli grup kuralını anlatan tek satır (§11.3); yönetici yıllık raporunda da kullanılır (§11.5). */
@Composable
internal fun DuzenliKuralMetni(aylik: Boolean) {
    Text(
        if (aylik) {
            "Ortalamaya yalnız bu ay en az ${AmirRaporHesabi.DUZENLI_AYLIK_ADET} FM'ye gelenler girer."
        } else {
            "Ortalamaya yalnız düzenli gelenler girer: ayda ortalama en az ${AmirRaporHesabi.DUZENLI_AYLIK_ADET} FM, ayların en az yarısında."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Düzenli gelende ortalamaya fark (renk + ikon + metin), gelmeyende sabit etiket. */
@Composable
internal fun OrtalamaDurumu(farkDk: Int?) {
    val metin = AmirRaporHesabi.durumMetni(farkDk)
    if (farkDk != null) {
        FarkGostergesi(YillikRaporHesabi.farkTuru(farkDk), metin)
    } else {
        Text(metin, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** yil = null: aylık rapor (kart açılmaz); dolu: dokununca her ayın saati ve FM sayısı. */
@Composable
private fun AmirSatirKarti(s: AmirRaporHesabi.Satir, hat: String, oran: Float, yil: Int?, acik: Boolean, tikla: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    FmKart(serit = hatRengi(hat), onClick = if (yil != null) tikla else null) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasHarf(s.ad, boyut = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.ad, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Sicil ${s.sicil} · ${s.adet} FM",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        FmKurallari.saatOndalik(s.toplamDk),
                        style = MaterialTheme.typography.titleLarge.merge(RakamStili).copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    )
                    Text("sa", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
                if (yil != null) {
                    Icon(
                        painterResource(R.drawable.ik_asagi),
                        contentDescription = if (acik) "Aylık dağılımı kapat" else "Aylık dağılım",
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(Olcu.Ikon)
                            .rotate(if (acik) 180f else 0f),
                    )
                }
            }
            SaatCubugu(oran)
            Text(
                "Son FM: ${kisaTarih(s.sonFm)}",
                style = MaterialTheme.typography.bodySmall.merge(RakamStili),
                color = cs.onSurfaceVariant,
            )
            OrtalamaDurumu(s.farkDk)
            if (acik && yil != null) {
                AylikDagilim(s.aylikDk, yil, s.aylikAdet)
                Text(
                    "Üstte ayın saati, altta FM sayısı.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}
