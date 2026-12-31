package tr.fmmesai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.GelenTalep
import tr.fmmesai.app.veri.Talep
import tr.fmmesai.app.veri.TalepKurallari

internal fun saatAraligi(baslangic: String, bitis: String): String =
    "$baslangic–$bitis" + if (runCatching { FmKurallari.ertesiGun(baslangic, bitis) }.getOrDefault(false)) " (+1)" else ""

/** Talep kartı: tür, durum, saatler, açıklama ve karar. Personel ve amir ekranında aynıdır (TASARIM §12.6). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TalepKarti(t: Talep, kisi: String? = null, uyari: String? = null, eylemler: (@Composable () -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    FmKart(serit = if (t.acik) cs.primary else null) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            kisi?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DurumCipi(
                    if (t.duzeltme) "Saat düzeltme" else "Mesai hatırlatma",
                    CipTuru.ANA_KAP,
                    ikon = if (t.duzeltme) R.drawable.ik_duzenle else R.drawable.ik_ekle,
                )
                DurumCipi(
                    TalepKurallari.durumMetni(t.durum),
                    when (t.durum) {
                        TalepKurallari.ACIK -> CipTuru.UYARI
                        TalepKurallari.KABUL -> CipTuru.BASARI
                        TalepKurallari.RET -> CipTuru.HATA
                        else -> CipTuru.NOTR
                    },
                    ikon = when (t.durum) {
                        TalepKurallari.ACIK -> R.drawable.ik_kum_saati
                        TalepKurallari.KABUL -> R.drawable.ik_onay
                        TalepKurallari.RET -> R.drawable.ik_kapat
                        else -> R.drawable.ik_geri
                    },
                )
            }
            Text(tarihMetni(t.tarih), style = MaterialTheme.typography.bodyLarge.merge(RakamStili))
            if (t.duzeltme && t.eskiBaslangic != null && t.eskiBitis != null) {
                Text("Girilen: ${saatAraligi(t.eskiBaslangic, t.eskiBitis)}", style = MaterialTheme.typography.bodyLarge.merge(RakamStili))
            }
            Text(
                (if (t.duzeltme) "Önerilen: " else "Saat: ") + saatAraligi(t.baslangic, t.bitis),
                style = MaterialTheme.typography.titleSmall.merge(RakamStili),
            )
            Text(t.aciklama, style = MaterialTheme.typography.bodyMedium)
            if (!t.duzeltme && t.sorumluAd != null) {
                Text("Gönderilen: ${t.sorumluAd}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            if (t.durum == TalepKurallari.KABUL || t.durum == TalepKurallari.RET) {
                val kim = listOfNotNull(t.kararVeren, t.kararZamani?.let { tarihSaatMetni(it) }).joinToString(" · ")
                Text("Karar: $kim", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            t.gerekce?.let { Bant("Gerekçe: $it", tur = BantTuru.BILGI) }
            uyari?.let { Bant(it, tur = BantTuru.UYARI) }
            eylemler?.invoke()
        }
    }
}

/** Amir/yönetici "Talepler" ekranı (TASARIM §12.6). */
@Composable
fun TaleplerEkrani(vm: AnaViewModel, geri: () -> Unit, formaGit: () -> Unit) {
    val durum by vm.talepler.collectAsState()
    val isleniyor by vm.talepIsleniyor.collectAsState()
    val esitlemeHatasi by vm.esitlemeHatasi.collectAsState()
    LaunchedEffect(Unit) { vm.taleplerYukle() }
    TaleplerIcerik(
        durum = durum,
        isleniyor = isleniyor,
        esitlemeHatasi = esitlemeHatasi,
        geri = geri,
        yenile = { vm.taleplerYukle() },
        ac = { if (vm.talepKaydiBaslat(it)) formaGit() },
        reddet = { g, gerekce -> vm.talepReddet(g, gerekce) },
    )
}

@Composable
internal fun TaleplerIcerik(
    durum: Yukleme<List<GelenTalep>>,
    isleniyor: Boolean,
    esitlemeHatasi: String?,
    geri: () -> Unit,
    yenile: () -> Unit,
    ac: (GelenTalep) -> Unit,
    reddet: (GelenTalep, String) -> Unit,
) {
    var redEdilecek by remember { mutableStateOf<GelenTalep?>(null) }
    Scaffold(
        topBar = { UstCubuk("Talepler", geri = geri) { IkonButon(R.drawable.ik_yenile, "Yenile", yenile) } },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
        ) {
            if (durum.yukleniyor || isleniyor) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            LazyColumn(
                contentPadding = PaddingValues(Olcu.ListeKenar),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                durum.hata?.let { item { Bant(it, tur = BantTuru.HATA) } }
                esitlemeHatasi?.let { item { Bant("Personel ekranları güncellenemedi: $it", tur = BantTuru.UYARI) } }
                item {
                    Bant("Kabul, kaydı kendiliğinden değiştirmez: form önerilen saatlerle açılır, siz kaydedersiniz.", tur = BantTuru.BILGI)
                }
                if (durum.veri.isEmpty() && !durum.yukleniyor && durum.hata == null) {
                    item { Text("Son üç ayda size gelen talep yok.", style = MaterialTheme.typography.bodyLarge) }
                }
                items(durum.veri, key = { it.yol + "|" + it.talep.olusturma + "|" + it.talep.durum }) { g ->
                    val t = g.talep
                    val kayitYok = g.bekliyor && t.duzeltme && g.kayit == null
                    TalepKarti(
                        t,
                        kisi = "${g.meta.ad} (${g.meta.kullanici})",
                        uyari = when {
                            g.kabulBekliyor -> "Kaydettiniz; kayıt gönderilince talep kabul edilmiş olur."
                            kayitYok -> "Kayıt silinmiş veya bulunamadı; talep yalnız reddedilebilir."
                            else -> null
                        },
                    ) {
                        if (g.bekliyor) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                                FmButon(
                                    "Reddet", onClick = { redEdilecek = g }, tur = ButonTuru.IKINCIL,
                                    enabled = !isleniyor, modifier = Modifier.weight(1f),
                                )
                                if (!kayitYok) {
                                    FmButon(
                                        if (t.duzeltme) "Düzelt" else "Kaydı gir", onClick = { ac(g) },
                                        enabled = !isleniyor, modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    redEdilecek?.let { g ->
        RedDiyalogu(g.meta.ad, kapat = { redEdilecek = null }) {
            redEdilecek = null
            reddet(g, it)
        }
    }
}

@Composable
internal fun RedDiyalogu(ad: String, kapat: () -> Unit, reddet: (String) -> Unit) {
    var gerekce by remember { mutableStateOf("") }
    FmDiyalog(
        baslik = "Talep reddedilsin mi?",
        onKapat = kapat,
        ikon = R.drawable.ik_kapat,
        icerik = {
            DiyalogMetni("$ad gerekçeyi görür.")
            FmAlan(
                etiket = "Gerekçe (zorunlu)",
                deger = gerekce,
                degisti = { gerekce = it.take(300) },
                klavye = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        butonlar = {
            Row(horizontalArrangement = Arrangement.spacedBy(Olcu.Bosluk2)) {
                FmButon("Vazgeç", onClick = kapat, tur = ButonTuru.IKINCIL, modifier = Modifier.weight(1f))
                FmButon(
                    "Reddet", onClick = { reddet(gerekce.trim()) }, tur = ButonTuru.TEHLIKE,
                    enabled = gerekce.isNotBlank(), modifier = Modifier.weight(1f),
                )
            }
        },
    )
}
