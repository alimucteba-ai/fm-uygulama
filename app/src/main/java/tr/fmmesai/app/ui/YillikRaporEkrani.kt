package tr.fmmesai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.BolumluSecici
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.OzetKutusu
import tr.fmmesai.app.ui.tema.Bakir
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.YillikRaporHesabi
import tr.fmmesai.app.veri.YillikRaporHesabi.FarkTuru
import tr.fmmesai.app.veri.YillikRaporHesabi.Siralama
import java.time.LocalDate
import java.time.Year
import kotlin.math.roundToInt

private val AY_KISA = listOf("Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara")
private val AY_TAM = listOf(
    "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
)

internal fun kisaTarih(iso: String?): String = iso?.let {
    try {
        val d = LocalDate.parse(it)
        "%02d.%02d.%04d".format(java.util.Locale.ROOT, d.dayOfMonth, d.monthValue, d.year)
    } catch (e: Exception) {
        it
    }
} ?: "—"

/** Yıllık mesai raporu (yalnız yönetici) — TASARIM §9.3, V3 §11.1–11.2. */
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
    var csvSor by remember { mutableStateOf(false) }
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
    val il = ilerleme

    Column(modifier.fillMaxSize()) {
        // Yıl seçici sabit; altı kayar (TASARIM-V3 §11.1).
        Column(Modifier.padding(start = Olcu.ListeKenar, end = Olcu.ListeKenar, top = 10.dp)) {
            DonemSecici(
                metin = "$yil",
                onceki = { vm.yillikYukle(yil - 1) },
                sonraki = { vm.yillikYukle(yil + 1) },
                sonrakiEtkin = yil < Year.now().value,
                oncekiAciklama = "Önceki yıl",
                sonrakiAciklama = "Sonraki yıl",
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Olcu.ListeKenar, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "ust") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BolumluSecici(
                        secenekler = YERLESKE_SECENEKLERI,
                        secili = yerleske,
                        onSec = { yerleske = it },
                        etiket = { it },
                        rozet = { if (it == "Tümü") null else it },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
                            modifier = Modifier.weight(1f),
                        )
                        FmButon(
                            "CSV",
                            onClick = { csvSor = true },
                            tur = ButonTuru.IKINCIL,
                            ikon = R.drawable.ik_tablo_csv,
                            enabled = ozet.satirlar.isNotEmpty() && il == null,
                            modifier = Modifier
                                .width(112.dp)
                                .height(52.dp),
                        )
                    }
                    if (il != null) {
                        Bant(
                            "Kayıtlar yükleniyor: 12 ayın ${YillikRaporHesabi.sayiEki(il.first)}",
                            tur = BantTuru.BILGI,
                            ikon = R.drawable.ik_kum_saati,
                        )
                        LinearProgressIndicator(
                            progress = { il.first.toFloat() / il.second.coerceAtLeast(1) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                    durum.hata?.let {
                        Bant("Güncel veri alınamadı ($it). Cihazdaki son bilgiler gösteriliyor.", tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi)
                    }
                    if (personel.veri.isEmpty()) {
                        Bant("Personel listesi yok; yalnız FM kaydı olan kişiler gösteriliyor.", tur = BantTuru.UYARI)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                    ) {
                        OzetKutusu("${ozet.personelSayisi}", "personel", Modifier.weight(1f).fillMaxHeight(), kucuk = true)
                        OzetKutusu("${ozet.fmAdedi}", "FM", Modifier.weight(1f).fillMaxHeight(), kucuk = true)
                        OzetKutusu(FmKurallari.saatOndalik(ozet.toplamDk), "saat", Modifier.weight(1.25f).fillMaxHeight(), koyu = true, kucuk = true)
                        OzetKutusu(
                            ozet.ortalamaDk?.let { FmKurallari.saatOndalik(it.roundToInt()) } ?: "—",
                            "düzenli ort. (${ozet.duzenliSayisi} kişi)",
                            Modifier.weight(1.25f).fillMaxHeight(),
                            kucuk = true,
                        )
                    }
                    DuzenliKuralMetni(aylik = false)
                }
            }
            if (ozet.satirlar.isEmpty() && il == null && !durum.yukleniyor) {
                item(key = "bos") { Bant("Bu yıl için kayıt veya personel yok.", tur = BantTuru.BILGI, ikon = R.drawable.ik_takvim) }
            }
            items(ozet.satirlar, key = { "y|" + it.sicil }) { s ->
                YillikSatirKarti(
                    s = s,
                    oran = if (enYuksek > 0) s.toplamDk.toFloat() / enYuksek else 0f,
                    yil = yil,
                    acik = acik == s.sicil,
                    tikla = { acik = if (acik == s.sicil) "" else s.sicil },
                )
            }
        }
    }

    if (csvSor) {
        FmDiyalog(
            baslik = "Yıllık CSV",
            onKapat = { csvSor = false },
            ikon = R.drawable.ik_tablo_csv,
            icerik = {
                DiyalogMetni(YillikRaporHesabi.csvDosyaAdi(ozet.yil, ozet.yerleske, LocalDate.now()))
            },
            butonlar = {
                FmButon("Paylaş", onClick = {
                    csvSor = false
                    vm.yillikCsvHazirla(ozet).let { (ad, icerik) -> csv.paylas(ad, icerik) }
                }, ikon = R.drawable.ik_paylas)
                FmButon("İndirilenler'e kaydet", onClick = {
                    csvSor = false
                    vm.yillikCsvHazirla(ozet).let { (ad, icerik) -> csv.kaydet(ad, icerik) }
                }, tur = ButonTuru.IKINCIL, ikon = R.drawable.ik_indir)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YillikSatirKarti(s: YillikRaporHesabi.Satir, oran: Float, yil: Int, acik: Boolean, tikla: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    FmKart(serit = hatRengi(s.yerleske), onClick = tikla) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasHarf(s.ad, boyut = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(s.ad, style = MaterialTheme.typography.titleSmall)
                        if (!s.listedeVar) DurumCipi("listede yok", CipTuru.NOTR, ikon = R.drawable.ik_bilgi)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sicil ${s.sicil}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        if (s.yerleske.isNotEmpty()) {
                            Text(" · ", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            HatRozeti(s.yerleske, boyut = 28.dp)
                        }
                        Text(" · ${s.adet} FM", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        FmKurallari.saatOndalik(s.toplamDk),
                        style = MaterialTheme.typography.titleLarge.merge(RakamStili).copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    )
                    Text("sa", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
                Icon(
                    painterResource(R.drawable.ik_asagi),
                    contentDescription = if (acik) "Aylık dağılımı kapat" else "Aylık dağılım",
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(Olcu.Ikon)
                        .rotate(if (acik) 180f else 0f),
                )
            }
            SaatCubugu(oran)
            val sonFm = "Son FM: ${kisaTarih(s.sonFm)}"
            if (s.ortalamayaFarkDk != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        sonFm,
                        style = MaterialTheme.typography.bodySmall.merge(RakamStili),
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    OrtalamaDurumu(s.ortalamayaFarkDk)
                }
            } else {
                // Etiket uzun; tarihin altında kendi satırında.
                Text(sonFm, style = MaterialTheme.typography.bodySmall.merge(RakamStili), color = cs.onSurfaceVariant)
                OrtalamaDurumu(null)
            }
            if (acik) AylikDagilim(s.aylikDk, yil)
        }
    }
}

/** Fark: renk + ikon + metin (yalnız renk kullanılmaz) — V3 §11.2. */
@Composable
internal fun FarkGostergesi(tur: FarkTuru, metin: String) {
    val (renk, aci) = when (tur) {
        FarkTuru.ALTINDA -> FmTema.ek.basari to 0f
        FarkTuru.USTUNDE -> Bakir to 180f
        FarkTuru.ORTALAMADA -> MaterialTheme.colorScheme.onSurfaceVariant to null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (aci != null) {
            Icon(
                painterResource(R.drawable.ik_asagi),
                contentDescription = null,
                tint = renk,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(aci),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            metin,
            style = MaterialTheme.typography.labelMedium,
            color = renk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 12 aylık dağılım (V3 §11.2): sütun ~24 dp, en yüksek 72 dp, grafit; en yüksek ayın ucu sarı.
 * Üstte tam saate yuvarlanmış değer (13 sp kalın; 0 ise soluk "–"), altta 3 harfli ay (13 sp).
 * İçinde bulunulan ay sarı alt çizgiyle gösterilir. Ondalıklı değerler TalkBack açıklamasında.
 * aylikAdet verilirse ay adının altında o ayın FM sayısı da yazılır (vardiya amiri raporu, TASARIM §11.2).
 */
@Composable
internal fun AylikDagilim(aylikDk: List<Int>, yil: Int, aylikAdet: List<Int>? = null) {
    val cs = MaterialTheme.colorScheme
    val vurgu = FmTema.ek.vurgu
    val enYuksek = aylikDk.maxOrNull()?.takeIf { it > 0 } ?: 0
    val buAy = LocalDate.now().let { if (it.year == yil) it.monthValue - 1 else -1 }
    val aciklama = "Aylık dağılım: " + AY_TAM.indices.joinToString(", ") {
        "${AY_TAM[it]} ${YillikRaporHesabi.saatKisa(aylikDk.getOrElse(it) { 0 })} saat" +
            (aylikAdet?.let { a -> " ${a.getOrElse(it) { 0 }} FM" } ?: "")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clearAndSetSemantics { contentDescription = aciklama },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 0 until 12) {
            val dk = aylikDk.getOrElse(i) { 0 }
            val enYuksekMi = enYuksek > 0 && dk == enYuksek
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (dk > 0) YillikRaporHesabi.saatTam(dk) else "–",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    color = if (dk > 0) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.5f),
                    maxLines = 1,
                    softWrap = false,
                )
                val yukseklik = if (enYuksek > 0) (72f * dk / enYuksek) else 0f
                Column(
                    Modifier
                        .fillMaxWidth(0.8f)
                        .height(yukseklik.coerceAtLeast(if (dk > 0) 3f else 1f).dp)
                        .background(if (dk > 0) cs.primary else cs.surfaceVariant, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                ) {
                    if (enYuksekMi) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .background(vurgu, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        )
                    }
                }
                Text(
                    AY_KISA[i],
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(top = 2.dp),
                )
                aylikAdet?.let { a ->
                    val adet = a.getOrElse(i) { 0 }
                    Text(
                        if (adet > 0) "$adet×" else "–",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        color = if (adet > 0) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.5f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth(0.8f)
                        .height(3.dp)
                        .background(if (i == buAy) vurgu else androidx.compose.ui.graphics.Color.Transparent)
                )
            }
        }
    }
}
