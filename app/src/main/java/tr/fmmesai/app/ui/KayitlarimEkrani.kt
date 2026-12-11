package tr.fmmesai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.TrYerel
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Kayit
import java.time.YearMonth

/** Bu ay girdiğim kayıtlar; düzenle / sil; bekleyen kuyruk — TASARIM §5.5, V3 §7-7. */
@Composable
fun KayitlarimEkrani(vm: AnaViewModel, geri: () -> Unit, duzenle: (Kayit) -> Unit) {
    val ay by vm.kayitlarimAy.collectAsState()
    val durum by vm.kayitlarim.collectAsState()
    val kuyruk by vm.kuyruk.collectAsState()
    val gonderiliyor by vm.gonderiliyor.collectAsState()
    val yetkisiz by vm.yetkisizKayitlar.collectAsState()
    var silinecek by remember { mutableStateOf<Kayit?>(null) }

    // İlk açılışta ve kuyruk boyutu değişince (gönderim bitince) listeyi tazele.
    LaunchedEffect(kuyruk.size) { vm.kayitlarimYukle() }

    val bekleyenIdler = remember(kuyruk) { kuyruk.map { it.kayit.id }.toSet() }
    val toplamDk = durum.veri.sumOf { it.sureDk }

    Scaffold(
        topBar = {
            UstCubuk("Kayıtlarım", geri = geri) {
                IkonButon(R.drawable.ik_yenile, "Yenile", { vm.kayitlarimYukle() })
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AySecici(ay) { vm.kayitlarimYukle(it) }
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
                durum.hata?.let {
                    Bant("Güncel liste alınamadı ($it). Cihazdaki son bilgiler gösteriliyor.", tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi)
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("${durum.veri.size} kayıt", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text(
                        "toplam ${FmKurallari.sureMetni(toplamDk)} (${FmKurallari.saatOndalik(toplamDk)} saat)",
                        style = MaterialTheme.typography.labelMedium.merge(RakamStili),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = Olcu.ListeKenar, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (durum.veri.isEmpty() && !durum.yukleniyor) {
                    item { Bant("Bu ay için kayıt yok.", tur = BantTuru.BILGI, ikon = R.drawable.ik_takvim) }
                }
                items(durum.veri, key = { it.id }) { k ->
                    KayitKarti(
                        k = k,
                        bekliyor = k.id in bekleyenIdler,
                        duzenle = { duzenle(k) },
                        sil = { silinecek = k },
                        yetkiYok = k.id in yetkisiz,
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

/** Ay seçici (V3 §6): 52 dp çerçeveli oklar, ortada takvim ikonu + ay adı; gelecek ay oku pasif. */
@Composable
fun AySecici(ay: YearMonth, degisti: (YearMonth) -> Unit) {
    DonemSecici(
        metin = ayMetni(ay),
        onceki = { degisti(ay.minusMonths(1)) },
        sonraki = { degisti(ay.plusMonths(1)) },
        sonrakiEtkin = ay < YearMonth.now(),
        oncekiAciklama = "Önceki ay",
        sonrakiAciklama = "Sonraki ay",
    )
}

/** Dönem (ay / yıl) seçici gövdesi. */
@Composable
fun DonemSecici(
    metin: String,
    onceki: () -> Unit,
    sonraki: () -> Unit,
    sonrakiEtkin: Boolean,
    oncekiAciklama: String,
    sonrakiAciklama: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IkonButon(R.drawable.ik_sol, oncekiAciklama, onceki, cerceveli = true, boyut = 52.dp)
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ik_takvim), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(Olcu.Ikon))
            Spacer(Modifier.width(8.dp))
            Text(metin, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        IkonButon(R.drawable.ik_ileri, sonrakiAciklama, sonraki, cerceveli = true, enabled = sonrakiEtkin, boyut = 52.dp)
    }
}

/**
 * Kayıt kartı (V3 §6): solda 72 dp saat sütunu (grafit; bekleyende uyarı rengi), sağda ad + hat rozeti,
 * tarih · süre, tür, açıklama, durum çipi; Düzenle / Sil 48 dp çerçeveli.
 */
@Composable
fun KayitKarti(
    k: Kayit,
    bekliyor: Boolean,
    duzenle: (() -> Unit)?,
    sil: (() -> Unit)?,
    adGoster: Boolean = true,
    yetkiYok: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    val sutunZemin = if (bekliyor) ek.uyariKap else cs.primary
    val sutunYazi = if (bekliyor) ek.uyariKapUst else Color.White
    FmKart(serit = null) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Column(
                Modifier
                    .width(72.dp)
                    .fillMaxHeight()
                    .background(sutunZemin)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(k.baslangic, style = MaterialTheme.typography.titleSmall.merge(RakamStili), color = sutunYazi)
                Icon(painterResource(R.drawable.ik_asagi), contentDescription = "ile", tint = sutunYazi, modifier = Modifier.size(18.dp))
                Text(k.bitis, style = MaterialTheme.typography.titleSmall.merge(RakamStili), color = sutunYazi)
                if (k.ertesiGun) Text("+1 gün", style = MaterialTheme.typography.labelSmall, color = sutunYazi)
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (adGoster) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${k.ad} (${FmKurallari.sicilNormal(k.sicil)})",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        HatRozeti(k.yerleske, boyut = 28.dp)
                    }
                }
                Text(
                    "${tarihMetni(k.tarih)} · ${FmKurallari.sureMetni(k.sureDk)}",
                    style = MaterialTheme.typography.bodyMedium.merge(RakamStili),
                    color = cs.onSurfaceVariant,
                )
                Text(k.telafiTuru.uppercase(TrYerel), style = MaterialTheme.typography.labelMedium)
                Text(k.aciklama, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!adGoster || (k.guncelleyen.isNotEmpty() && k.guncelleyen != k.giren)) {
                    Text(
                        "Giren: ${k.girenAd}" + (if (k.guncelleyen.isNotEmpty() && k.guncelleyen != k.giren) " · düzenleyen: ${k.guncelleyen}" else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    if (bekliyor && yetkiYok) {
                        DurumCipi("Yetki yok · kuyrukta", CipTuru.HATA, ikon = R.drawable.ik_kilit)
                    } else if (bekliyor) {
                        DurumCipi("Gönderilmeyi bekliyor", CipTuru.UYARI, ikon = R.drawable.ik_kum_saati)
                    } else {
                        DurumCipi("Gönderildi", CipTuru.BASARI, ikon = R.drawable.ik_onay)
                    }
                    Spacer(Modifier.weight(1f))
                    if (duzenle != null) {
                        IkonButon(R.drawable.ik_duzenle, "Düzenle", duzenle, cerceveli = true)
                        Spacer(Modifier.width(8.dp))
                    }
                    if (sil != null) {
                        IkonButon(R.drawable.ik_sil, "Sil", sil, cerceveli = true, tehlike = true)
                    }
                }
            }
        }
    }
}

@Composable
fun SilmeOnayi(k: Kayit, onayla: () -> Unit, vazgec: () -> Unit) {
    FmDiyalog(
        baslik = "Kayıt silinsin mi?",
        onKapat = vazgec,
        ikon = R.drawable.ik_sil,
        icerik = {
            DiyalogMetni("${k.ad} · ${tarihMetni(k.tarih)} ${k.baslangic}–${k.bitis}")
            DiyalogMetni("Kayıt silindi olarak işaretlenir (iz kalır).")
        },
        butonlar = {
            FmButon("Sil", onClick = onayla, tur = ButonTuru.TEHLIKE, ikon = R.drawable.ik_sil)
            FmButon("Vazgeç", onClick = vazgec, tur = ButonTuru.IKINCIL)
        },
    )
}

/** Hat rengi varsa kart şeridi (rapor satırları). */
fun seritRengi(yerleske: String): Color? = hatRengi(yerleske)
