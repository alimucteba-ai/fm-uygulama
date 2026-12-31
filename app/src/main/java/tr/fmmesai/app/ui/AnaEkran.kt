package tr.fmmesai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BolumBasligi
import tr.fmmesai.app.ui.bilesen.HatBaslikCizimi
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.bilesen.MenuKarosu
import tr.fmmesai.app.ui.bilesen.RolCipi
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.Oturum
import tr.fmmesai.app.veri.YerleskeKurallari

/** Yerleşke kartı (V3 §6): 128 dp, 76 dp hat rozeti, hat çizgisi; seçili: 3 dp grafit kenar + alt 8 dp sarı şerit. */
@Composable
fun YerleskeKarti(yerleske: String, secili: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, altMetin: String? = null) {
    val cs = MaterialTheme.colorScheme
    val hat = hatRengi(yerleske) ?: cs.primary
    Surface(
        onClick = onClick,
        modifier = modifier.height(128.dp),
        shape = Kose.Kart,
        color = cs.surface,
        border = if (secili) BorderStroke(3.dp, cs.primary) else BorderStroke(1.5.dp, FmTema.ek.kartKenar),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                // hat çizgisi ve duraklar
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                ) {
                    val y = size.height / 2f
                    drawLine(hat, Offset(0f, y), Offset(size.width, y), 5f * density)
                    drawCircle(Color.White, 5f * density, Offset(size.width * 0.12f, y))
                    drawCircle(hat, 5f * density, Offset(size.width * 0.12f, y), style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f * density))
                    drawCircle(Color.White, 5f * density, Offset(size.width * 0.88f, y))
                    drawCircle(hat, 5f * density, Offset(size.width * 0.88f, y), style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f * density))
                }
                HatRozeti(yerleske, boyut = 76.dp)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (secili) {
                    Icon(painterResource(R.drawable.ik_onay), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(altMetin ?: if (secili) "son seçim" else "yerleşke", style = MaterialTheme.typography.labelSmall)
            }
            if (secili) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(FmTema.ek.vurgu)
                )
            }
        }
    }
}

/**
 * Personelin tek yerleşkesi (V3 §11.3): tam genişlik 124 dp, solda 76 dp rozet, ortada "FM girişi" + "M2 personel listesi",
 * sağda ileri oku; seçili kart görünümü (3 dp grafit kenar + alt 8 dp sarı şerit). Dokununca personel listesi açılır.
 */
@Composable
fun TekYerleskeKarti(yerleske: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(124.dp),
        shape = Kose.Kart,
        color = cs.surface,
        border = BorderStroke(3.dp, cs.primary),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HatRozeti(yerleske, boyut = 76.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("FM girişi", style = MaterialTheme.typography.titleMedium)
                    Text("$yerleske personel listesi", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                Icon(painterResource(R.drawable.ik_ileri), contentDescription = null, tint = cs.primary, modifier = Modifier.size(Olcu.IkonBuyuk))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(FmTema.ek.vurgu)
            )
        }
    }
}

/** Ana ekran (yerleşke seçimi + menü) — TASARIM §5.2, V3 §7-3. */
@Composable
fun AnaEkran(
    vm: AnaViewModel,
    oturum: Oturum,
    yerleskeSecildi: (String) -> Unit,
    kayitlarimaGit: () -> Unit,
    raporaGit: () -> Unit,
    ayarlaraGit: () -> Unit,
    kullanicilaraGit: () -> Unit,
    taleplereGit: () -> Unit,
) {
    val sonYerleske by vm.yerleske.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    val gonderiliyor by vm.gonderiliyor.collectAsState()
    val guncelleme by vm.guncelleme.collectAsState()
    val yerleskeBilgisi by vm.yerleskeBilgisi.collectAsState()
    val acikTalep by vm.acikTalep.collectAsState()
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    Scaffold(
        topBar = {
            UstCubuk("FM Mesai") {
                IkonButon(R.drawable.ik_ayarlar, "Ayarlar", ayarlaraGit)
            }
        },
    ) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            // Çizimli başlık bandı (B)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(cs.primary)
            ) {
                HatBaslikCizimi(
                    Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .padding(horizontal = 12.dp),
                    renk = FmTema.ek.desen,
                    vurgu = FmTema.ek.vurgu,
                )
                Column(Modifier.padding(start = Olcu.EkranKenar, end = Olcu.EkranKenar, bottom = 14.dp)) {
                    Text("Hoş geldiniz,", style = MaterialTheme.typography.bodyLarge, color = Color.White)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            oturum.ad,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(10.dp))
                        RolCipi(oturum.rol)
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(FmTema.ek.vurgu)
                )
            }

            Column(
                Modifier.padding(Olcu.EkranKenar),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                guncelleme?.let { s ->
                    Bant(
                        "Yeni sürüm var (${s.etiket}).",
                        tur = BantTuru.BILGI,
                        ikon = R.drawable.ik_indir,
                        eylemMetni = "İndir",
                        eylem = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vm.indirmeLinki))) },
                    )
                }
                if (kuyruk.isNotEmpty()) {
                    Bant(
                        "Gönderilmemiş ${kuyruk.size} kayıt var.",
                        tur = BantTuru.UYARI,
                        ikon = R.drawable.ik_kum_saati,
                        eylemMetni = if (gonderiliyor) "Gönderiliyor…" else "Şimdi gönder",
                        eylemEtkin = !gonderiliyor,
                        eylem = { vm.kuyruguGonder() },
                    )
                }

                // Yerleşke yetkisi (TASARIM §9.2): yönetici M2+M7; personel yalnız kendi yerleşkesi; tanımsızsa FM kapalı.
                val izinli = YerleskeKurallari.izinliYerleskeler(oturum.rol, yerleskeBilgisi.yerleske)
                when {
                    oturum.yonetici -> {
                        BolumBasligi("FM girişi için yerleşke seçin")
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            for (y in izinli) {
                                YerleskeKarti(
                                    yerleske = y,
                                    secili = y == sonYerleske,
                                    onClick = { yerleskeSecildi(y) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    izinli.isNotEmpty() -> {
                        val y = izinli.first()
                        BolumBasligi("FM girişi")
                        TekYerleskeKarti(y, onClick = { yerleskeSecildi(y) })
                    }
                    else -> {
                        BolumBasligi("FM girişi")
                        Bant(YerleskeKurallari.TANIMSIZ_MESAJ, tur = BantTuru.UYARI, ikon = R.drawable.ik_kilit, buyukMetin = true)
                    }
                }

                MenuIzgarasi(
                    buildList {
                        add(Triple(R.drawable.ik_liste, "Kayıtlarım", kayitlarimaGit))
                        // Personel (vardiya amiri) salt okunur, yalnız kendi hattının raporunu görür (TASARIM §11).
                        add(Triple(R.drawable.ik_rapor, "Raporlar", raporaGit))
                        // Kişisel depo kurulmadıysa talep yoktur (TASARIM §12.2).
                        if (oturum.kisisel != null) {
                            add(Triple(R.drawable.ik_duzenle, if (acikTalep > 0) "Talepler ($acikTalep bekliyor)" else "Talepler", taleplereGit))
                        }
                        if (oturum.yonetici) {
                            add(Triple(R.drawable.ik_kullanicilar, "Kullanıcılar", kullanicilaraGit))
                        }
                        add(Triple(R.drawable.ik_ayarlar, "Ayarlar / Hakkında", ayarlaraGit))
                    }
                )
            }
        }
    }
}

/** 2×2 menü karoları (Yön B). */
@Composable
fun MenuIzgarasi(ogeler: List<Triple<Int, String, () -> Unit>>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (satir in ogeler.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                for ((ikon, metin, git) in satir) {
                    MenuKarosu(ikon, metin, git, Modifier.weight(1f).heightIn(min = 96.dp))
                }
                if (satir.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
