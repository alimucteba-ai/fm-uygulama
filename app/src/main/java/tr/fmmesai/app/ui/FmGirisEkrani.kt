package tr.fmmesai.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.KaydetDurumu
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.TelafiTurleri
import java.time.LocalDate

private const val GUN_MS = 86_400_000L

/** FM girişi / düzenleme — TASARIM §5.4. */
@Composable
fun FmGirisEkrani(vm: AnaViewModel, geri: () -> Unit, bitti: () -> Unit) {
    val form by vm.form.collectAsState()
    val islem by vm.kayitIslemi.collectAsState()
    val turler by vm.telafi.collectAsState()
    val f = form
    if (f == null) {
        LaunchedEffect(Unit) { geri() }
        return
    }
    val eski = f.duzenlenen
    val anahtar = eski?.id ?: ("yeni|" + f.personel.sicil)

    var tarihGun by rememberSaveable(anahtar) {
        mutableStateOf(eski?.let { runCatching { LocalDate.parse(it.tarih).toEpochDay() }.getOrNull() } ?: LocalDate.now().toEpochDay())
    }
    var baslangic by rememberSaveable(anahtar) { mutableStateOf(eski?.baslangic ?: "") }
    var bitis by rememberSaveable(anahtar) { mutableStateOf(eski?.bitis ?: "") }
    var tur by rememberSaveable(anahtar) { mutableStateOf(eski?.telafiTuru ?: "") }
    var aciklama by rememberSaveable(anahtar) { mutableStateOf(eski?.aciklama ?: "") }
    var hata by rememberSaveable(anahtar) { mutableStateOf<String?>(null) }

    var tarihAcik by remember { mutableStateOf(false) }
    var basAcik by remember { mutableStateOf(false) }
    var bitAcik by remember { mutableStateOf(false) }
    var turAcik by remember { mutableStateOf(false) }

    val tarih = LocalDate.ofEpochDay(tarihGun)
    val isleniyor = islem is KayitIslemi.Isleniyor

    LaunchedEffect(islem) {
        if (islem is KayitIslemi.Bitti) {
            vm.islemSifirla()
            bitti()
        }
    }

    fun dogrula(): String? {
        if (baslangic.isEmpty()) return "Başlangıç saatini seçin."
        if (bitis.isEmpty()) return "Bitiş saatini seçin."
        FmKurallari.sureHatasi(baslangic, bitis)?.let { return it }
        if (tur.isBlank()) return "FM telafi türünü seçin."
        if (aciklama.isBlank()) return "FM nedeni / açıklama zorunludur."
        if (eski != null && FmKurallari.ay(eski.tarih) != FmKurallari.ay(tarih.toString())) {
            return "Kayıt başka bir aya taşınamaz. Kaydı silip yeni ayda yeniden girin."
        }
        return null
    }

    Scaffold(topBar = { UstCubuk(if (eski == null) "FM girişi" else "FM kaydını düzenle", geri = geri) }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(f.personel.ad, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Sicil: ${FmKurallari.sicilNormal(f.personel.sicil)} · Yerleşke: ${f.personel.yerleske}")
                    if (eski != null) {
                        Text(
                            "Giren: ${eski.girenAd} (${eski.giren})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SecimAlani("Tarih", tarihMetni(tarih), enabled = !isleniyor) { tarihAcik = true }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                SecimAlani("Başlangıç", baslangic.ifEmpty { "Seçin" }, Modifier.weight(1f), enabled = !isleniyor) { basAcik = true }
                SecimAlani("Bitiş", bitis.ifEmpty { "Seçin" }, Modifier.weight(1f), enabled = !isleniyor) { bitAcik = true }
            }
            if (baslangic.isNotEmpty() && bitis.isNotEmpty()) {
                val sureHata = FmKurallari.sureHatasi(baslangic, bitis)
                val metin = if (sureHata != null) sureHata else {
                    val sure = FmKurallari.sureDk(baslangic, bitis)
                    val ek = if (FmKurallari.ertesiGun(baslangic, bitis)) " · bitiş ertesi gün (${tarihMetni(tarih.plusDays(1))})" else ""
                    "Süre: ${FmKurallari.sureMetni(sure)} (${FmKurallari.saatOndalik(sure)} saat)$ek"
                }
                BilgiKarti(metin, uyari = sureHata != null)
            }
            SecimAlani("FM telafi türü", tur.ifEmpty { "Seçin" }, enabled = !isleniyor) { turAcik = true }
            OutlinedTextField(
                value = aciklama,
                onValueChange = { aciklama = it },
                label = { Text("FM nedeni / açıklama (zorunlu)") },
                minLines = 3,
                enabled = !isleniyor,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            hata?.let { BilgiKarti(it, uyari = true) }
            (islem as? KayitIslemi.Hata)?.let { BilgiKarti(it.mesaj, uyari = true) }

            Button(
                onClick = {
                    hata = dogrula()
                    if (hata == null) vm.kaydet(tarih, baslangic, bitis, tur, aciklama)
                },
                enabled = !isleniyor,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (isleniyor) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.size(12.dp))
                    Text("Kaydediliyor…")
                } else {
                    Text("Kaydet")
                }
            }
        }
    }

    if (tarihAcik) {
        TarihSecici(tarih, kapat = { tarihAcik = false }) { tarihGun = it.toEpochDay() }
    }
    if (basAcik) {
        SaatSecici("Başlangıç saati", baslangic.ifEmpty { null }, kapat = { basAcik = false }) { baslangic = it }
    }
    if (bitAcik) {
        SaatSecici("Bitiş saati", bitis.ifEmpty { null }, kapat = { bitAcik = false }) { bitis = it }
    }
    if (turAcik) {
        TelafiSecici(turler, secili = tur, kapat = { turAcik = false }) { tur = it }
    }
    (islem as? KayitIslemi.CakismaUyarisi)?.let { c ->
        CakismaDiyalogu(c.cakisanlar, devam = { vm.cakismayaRagmenKaydet() }, vazgec = { vm.islemSifirla() })
    }
}

@Composable
private fun SecimAlani(
    etiket: String,
    deger: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tiklandi: () -> Unit,
) {
    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = tiklandi),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(etiket, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(deger, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TarihSecici(ilk: LocalDate, kapat: () -> Unit, secildi: (LocalDate) -> Unit) {
    val st = rememberDatePickerState(initialSelectedDateMillis = ilk.toEpochDay() * GUN_MS)
    DatePickerDialog(
        onDismissRequest = kapat,
        confirmButton = {
            TextButton(onClick = {
                st.selectedDateMillis?.let { secildi(LocalDate.ofEpochDay(Math.floorDiv(it, GUN_MS))) }
                kapat()
            }) { Text("Tamam") }
        },
        dismissButton = { TextButton(onClick = kapat) { Text("İptal") } },
    ) {
        DatePicker(state = st)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaatSecici(baslik: String, ilk: String?, kapat: () -> Unit, secildi: (String) -> Unit) {
    val dk = ilk?.let { runCatching { FmKurallari.saatDk(it) }.getOrNull() } ?: (16 * 60 + 30)
    val st = rememberTimePickerState(initialHour = dk / 60, initialMinute = dk % 60, is24Hour = true)
    var klavye by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = kapat,
        title = { Text(baslik) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (klavye) TimeInput(state = st) else TimePicker(state = st)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                secildi(FmKurallari.saat(st.hour * 60 + st.minute))
                kapat()
            }) { Text("Tamam") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { klavye = !klavye }) { Text(if (klavye) "Saat kadranı" else "Klavye") }
                TextButton(onClick = kapat) { Text("İptal") }
            }
        },
    )
}

@Composable
private fun TelafiSecici(turler: TelafiTurleri, secili: String, kapat: () -> Unit, secildi: (String) -> Unit) {
    val sik = turler.sik.distinct()
    val diger = turler.siraliListe().filterNot { it in sik }
    AlertDialog(
        onDismissRequest = kapat,
        title = { Text("FM telafi türü") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (sik.isNotEmpty()) {
                    Text("Sık kullanılanlar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    sik.forEach { TurSatiri(it, it == secili) { secildi(it); kapat() } }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text("Tüm türler", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                diger.forEach { TurSatiri(it, it == secili) { secildi(it); kapat() } }
            }
        },
        confirmButton = { TextButton(onClick = kapat) { Text("Kapat") } },
    )
}

@Composable
private fun TurSatiri(metin: String, secili: Boolean, tiklandi: () -> Unit) {
    Text(
        metin,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (secili) FontWeight.Bold else FontWeight.Normal,
        color = if (secili) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = tiklandi)
            .padding(vertical = 10.dp),
    )
}

@Composable
private fun CakismaDiyalogu(cakisanlar: List<Kayit>, devam: () -> Unit, vazgec: () -> Unit) {
    AlertDialog(
        onDismissRequest = vazgec,
        title = { Text("Çakışan kayıt var") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Bu personel için saat aralığı kesişen kayıt bulundu:")
                cakisanlar.take(5).forEach { k ->
                    Text(
                        "• ${tarihMetni(k.tarih)} ${k.baslangic}–${k.bitis}" +
                            (if (k.ertesiGun) " (+1)" else "") + " · ${k.telafiTuru} · giren: ${k.giren}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (cakisanlar.size > 5) Text("… ve ${cakisanlar.size - 5} kayıt daha")
                Text("Yine de kaydetmek istiyor musunuz?")
            }
        },
        confirmButton = { TextButton(onClick = devam) { Text("Yine de kaydet") } },
        dismissButton = { TextButton(onClick = vazgec) { Text("Vazgeç") } },
    )
}

/** Kayıt sonucu ekranı: "Kaydedildi" / "İnternet yok – sıraya alındı". */
@Composable
fun SonucEkrani(vm: AnaViewModel, devam: () -> Unit, anaSayfa: () -> Unit) {
    val sonuc by vm.sonuc.collectAsState()
    val s = sonuc
    Scaffold(topBar = { UstCubuk("Sonuç") }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (s == null) {
                Text("Sonuç bilgisi yok.")
            } else {
                val gonderildi = s.sonuc.durum == KaydetDurumu.GONDERILDI
                Text(
                    if (gonderildi) "Kaydedildi" else "İnternet yok – sıraya alındı",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (gonderildi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                )
                Text("${s.kayit.ad} · ${tarihMetni(s.kayit.tarih)} ${s.kayit.baslangic}–${s.kayit.bitis}")
                Text("${FmKurallari.sureMetni(s.kayit.sureDk)} · ${s.kayit.telafiTuru}")
                if (!gonderildi) {
                    Text(
                        "Kayıt cihazda saklandı; bağlantı gelince otomatik gönderilecek." +
                            (s.sonuc.hata?.let { "\nAyrıntı: $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Button(onClick = devam, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (s?.islem == "ekle") "Yeni FM kaydı" else "Devam")
            }
            TextButton(onClick = anaSayfa) { Text("Ana sayfa") }
        }
    }
}
