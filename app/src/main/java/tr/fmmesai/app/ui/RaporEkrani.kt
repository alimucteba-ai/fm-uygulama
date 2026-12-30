package tr.fmmesai.app.ui

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BolumluSecici
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.bilesen.OzetKutusu
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Kayit

val YERLESKE_SECENEKLERI = listOf("M2", "M7", "Tümü")

/** CSV paylaş / İndirilenler'e kaydet eylemleri (Android 8-9'da Belge oluşturma ekranı). */
class CsvEylemleri(val paylas: (String, String) -> Unit, val kaydet: (String, String) -> Unit)

@Composable
fun rememberCsvEylemleri(vm: AnaViewModel): CsvEylemleri {
    val context: Context = LocalContext.current
    val bekleyen = remember { mutableStateOf<String?>(null) }
    val belgeOlustur = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val icerik = bekleyen.value
        bekleyen.value = null
        if (uri != null && icerik != null) {
            vm.mesajGoster(if (CsvDisaAktar.uriyeYaz(context, uri, icerik)) "CSV kaydedildi" else "CSV kaydedilemedi")
        }
    }
    return CsvEylemleri(
        paylas = { ad, icerik ->
            try {
                CsvDisaAktar.paylas(context, ad, icerik)
            } catch (e: Exception) {
                vm.mesajGoster("Paylaşılamadı: ${e.message}")
            }
        },
        kaydet = { ad, icerik ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val tamam = CsvDisaAktar.indirilenlereKaydet(context, ad, icerik)
                vm.mesajGoster(if (tamam) "İndirilenler'e kaydedildi: $ad" else "Kaydedilemedi")
            } else {
                bekleyen.value = icerik
                belgeOlustur.launch(ad)
            }
        },
    )
}

/**
 * Saat çubuğu (Yön B, TASARIM-V3 §11.2): 8 dp, 4 dp köşe, zemin Yuzey2, dolgu grafit ve sağ ucunda 5 dp sarı başlık.
 * Oran en yükseğe göre; 0 ise yalnız zemin görünür.
 */
@Composable
fun SaatCubugu(oran: Float, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val vurgu = FmTema.ek.vurgu
    val o = oran.coerceIn(0f, 1f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(8.dp)
    ) {
        val r = CornerRadius(4.dp.toPx())
        drawRoundRect(cs.surfaceVariant, cornerRadius = r)
        if (o > 0f) {
            val w = size.width * o
            drawRoundRect(cs.primary, size = Size(w, size.height), cornerRadius = r)
            val bas = 5.dp.toPx().coerceAtMost(w)
            drawRect(vurgu, topLeft = Offset(w - bas, 0f), size = Size(bas, size.height))
        }
    }
}

/**
 * Raporlar: Aylık | Yıllık — TASARIM §5.6, §9.3, V3 §7-8.
 * Yönetici: düzenle / sil / CSV'li raporlar. Personel (vardiya amiri): kendi hattının salt okunur raporu (§11).
 */
@Composable
fun RaporEkrani(vm: AnaViewModel, geri: () -> Unit, duzenle: (Kayit) -> Unit) {
    var tur by rememberSaveable { mutableStateOf("Aylık") }
    val oturum = vm.oturum
    if (oturum == null) {
        LaunchedEffect(Unit) { geri() }
        return
    }
    val yonetici = oturum.yonetici
    val yerleskeBilgisi by vm.yerleskeBilgisi.collectAsState()
    val hat = yerleskeBilgisi.yerleske
    val hatRozeti: (@Composable () -> Unit)? = if (!yonetici && hat != null) {
        { HatRozeti(hat, boyut = 36.dp) }
    } else {
        null
    }
    Scaffold(
        topBar = {
            UstCubuk("Raporlar", geri = geri, baslikOnu = hatRozeti) {
                IkonButon(R.drawable.ik_yenile, "Yenile", {
                    when {
                        yonetici -> if (tur == "Aylık") vm.raporYukle() else vm.yillikYukle()
                        tur == "Aylık" -> vm.amirAylikYukle()
                        else -> vm.amirYillikYukle()
                    }
                })
            }
        },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
        ) {
            BolumluSecici(
                secenekler = listOf("Aylık", "Yıllık"),
                secili = tur,
                onSec = { tur = it },
                etiket = { it },
                ikon = { if (it == "Aylık") R.drawable.ik_takvim else R.drawable.ik_rapor },
                modifier = Modifier.padding(start = Olcu.ListeKenar, end = Olcu.ListeKenar, top = 12.dp),
            )
            if (!yonetici) {
                AmirRaporu(vm, yillik = tur != "Aylık")
            } else if (tur == "Aylık") {
                AylikRapor(vm, duzenle)
            } else {
                YillikRapor(vm)
            }
        }
    }
}

@Composable
fun AylikRapor(vm: AnaViewModel, duzenle: (Kayit) -> Unit, modifier: Modifier = Modifier, ust: LazyListScope.() -> Unit = {}) {
    val ay by vm.raporAy.collectAsState()
    val durum by vm.rapor.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    val yetkisiz by vm.yetkisizKayitlar.collectAsState()
    var yerleske by rememberSaveable { mutableStateOf("Tümü") }
    var acik by rememberSaveable { mutableStateOf("") }
    var silinecek by remember { mutableStateOf<Kayit?>(null) }
    val csv = rememberCsvEylemleri(vm)

    LaunchedEffect(kuyruk.size) { vm.raporYukle() }

    val filtreli = remember(durum.veri, yerleske) {
        durum.veri.filter { !it.silindi && (yerleske == "Tümü" || FmKurallari.yerleskeNormal(it.yerleske) == yerleske) }
    }
    val ozetler = remember(filtreli) { FmKurallari.personelOzetleri(filtreli) }
    val enYuksek = ozetler.maxOfOrNull { it.toplamDk } ?: 0
    val toplamDk = filtreli.sumOf { it.sureDk }
    val bekleyenIdler = remember(kuyruk) { kuyruk.map { it.kayit.id }.toSet() }
    val csvAdi = FmKurallari.csvDosyaAdi(ay.toString(), java.time.LocalDate.now())

    Column(modifier.fillMaxSize()) {
        // Ay seçici sabit; altı kayar (TASARIM-V3 §11.1).
        Column(Modifier.padding(start = Olcu.ListeKenar, end = Olcu.ListeKenar, top = 10.dp)) {
            AySecici(ay) { vm.raporYukle(it) }
        }
        if (durum.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = MaterialTheme.colorScheme.primary)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Olcu.ListeKenar, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            ust()
            item(key = "ust") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BolumluSecici(
                        secenekler = YERLESKE_SECENEKLERI,
                        secili = yerleske,
                        onSec = { yerleske = it },
                        etiket = { it },
                        rozet = { if (it == "Tümü") null else it },
                    )
                    durum.hata?.let {
                        Bant("Güncel veri alınamadı ($it). Cihazdaki son bilgiler gösteriliyor.", tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OzetKutusu("${ozetler.size}", "personel", Modifier.weight(1f))
                        OzetKutusu("${filtreli.size}", "kayıt", Modifier.weight(1f))
                        OzetKutusu(FmKurallari.saatOndalik(toplamDk), "saat", Modifier.weight(1f), koyu = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FmButon(
                            "Paylaş",
                            onClick = { vm.csvHazirla(filtreli).let { (ad, icerik) -> csv.paylas(ad, icerik) } },
                            tur = ButonTuru.IKINCIL,
                            ikon = R.drawable.ik_paylas,
                            enabled = filtreli.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = Olcu.DokunmaEnAz),
                        )
                        FmButon(
                            "İndirilenler'e",
                            onClick = { vm.csvHazirla(filtreli).let { (ad, icerik) -> csv.kaydet(ad, icerik) } },
                            tur = ButonTuru.IKINCIL,
                            ikon = R.drawable.ik_indir,
                            enabled = filtreli.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = Olcu.DokunmaEnAz),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ik_tablo_csv), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "$csvAdi · silinmiş kayıtlar hariç",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (ozetler.isEmpty() && !durum.yukleniyor) {
                item(key = "bos") { Bant("Bu ay için kayıt yok.", tur = BantTuru.BILGI, ikon = R.drawable.ik_takvim) }
            }
            for (o in ozetler) {
                val acikMi = acik == o.sicil
                item(key = "o|" + o.sicil) {
                    FmKart(serit = hatRengi(o.yerleske), onClick = { acik = if (acikMi) "" else o.sicil }) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(o.ad, style = MaterialTheme.typography.titleSmall)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Sicil ${o.sicil} · ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        HatRozeti(o.yerleske, boyut = 28.dp)
                                        Text(" · ${o.adet} kayıt", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(
                                    FmKurallari.saatOndalik(o.toplamDk),
                                    style = MaterialTheme.typography.titleLarge.merge(RakamStili).copy(fontSize = 22.sp),
                                )
                                Text(" sa", style = MaterialTheme.typography.labelSmall)
                                Icon(
                                    painterResource(R.drawable.ik_asagi),
                                    contentDescription = if (acikMi) "Kapat" else "Ayrıntı",
                                    modifier = Modifier
                                        .size(Olcu.Ikon)
                                        .rotate(if (acikMi) 180f else 0f),
                                )
                            }
                            SaatCubugu(if (enYuksek > 0) o.toplamDk.toFloat() / enYuksek else 0f)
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
                            yetkiYok = k.id in yetkisiz,
                        )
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
