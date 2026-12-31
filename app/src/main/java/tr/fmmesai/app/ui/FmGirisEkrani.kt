package tr.fmmesai.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.AlanEtiketi
import tr.fmmesai.app.ui.bilesen.AltEylemCubugu
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.BolumBasligi
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.kullanilabilirYukseklik
import tr.fmmesai.app.ui.bilesen.SecimKutusu
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.KaydetDurumu
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.TelafiTurleri
import java.time.LocalDate

private const val GUN_MS = 86_400_000L

/** FM girişi / düzenleme — TASARIM §5.4, V3 §7-5. */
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
    val oneri = f.talep?.talep
    val anahtar = (eski?.id ?: ("yeni|" + f.personel.sicil)) + (oneri?.let { "|${it.id}|${it.olusturma}" } ?: "")

    var tarihGun by rememberSaveable(anahtar) {
        mutableStateOf((eski?.tarih ?: oneri?.tarih)?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() } ?: LocalDate.now().toEpochDay())
    }
    var baslangic by rememberSaveable(anahtar) { mutableStateOf(oneri?.baslangic ?: eski?.baslangic ?: "") }
    var bitis by rememberSaveable(anahtar) { mutableStateOf(oneri?.bitis ?: eski?.bitis ?: "") }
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

    Scaffold(
        topBar = { UstCubuk(if (eski == null) "FM girişi" else "FM kaydını düzenle", geri = geri) },
        bottomBar = {
            AltEylemCubugu {
                FmButon(
                    metin = "Kaydet",
                    onClick = {
                        hata = dogrula()
                        if (hata == null) vm.kaydet(tarih, baslangic, bitis, tur, aciklama)
                    },
                    ikon = R.drawable.ik_onay,
                    isleniyor = isleniyor,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Kişi kartı
            FmKart(serit = hatRengi(f.personel.yerleske)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasHarf(f.personel.ad)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.personel.ad, style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Sicil ${FmKurallari.sicilNormal(f.personel.sicil)} · Yerleşke ",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HatRozeti(f.personel.yerleske, boyut = 28.dp)
                        }
                        if (eski != null) {
                            Text(
                                "Giren: ${eski.girenAd} (${eski.giren})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            oneri?.let {
                Bant(
                    (if (eski != null) "Personelin talebi: girilen ${saatAraligi(eski.baslangic, eski.bitis)}, önerilen " else "Personelin hatırlatması: ") +
                        "${saatAraligi(it.baslangic, it.bitis)}. “${it.aciklama}” Kaydedince talep kabul edilmiş olur."
                )
            }

            SecimKutusu("Tarih", tarihMetni(tarih), R.drawable.ik_takvim, enabled = !isleniyor) { tarihAcik = true }

            Column {
                AlanEtiketi("FM saatleri")
                SeferCizelgesi(
                    baslangic = baslangic,
                    bitis = bitis,
                    enabled = !isleniyor,
                    basTikla = { basAcik = true },
                    bitTikla = { bitAcik = true },
                )
            }
            if (baslangic.isNotEmpty() && bitis.isNotEmpty()) {
                val sureHata = FmKurallari.sureHatasi(baslangic, bitis)
                if (sureHata != null) {
                    Bant(sureHata, tur = BantTuru.HATA)
                } else if (FmKurallari.ertesiGun(baslangic, bitis)) {
                    Bant("Bitiş ertesi gün (${tarihMetni(tarih.plusDays(1))}).", tur = BantTuru.BILGI, ikon = R.drawable.ik_bilgi)
                }
            }
            SecimKutusu("FM telafi türü", tur.ifEmpty { "Seçin" }, R.drawable.ik_liste, enabled = !isleniyor) { turAcik = true }
            FmAlan(
                etiket = "FM nedeni / açıklama (zorunlu)",
                deger = aciklama,
                degisti = { aciklama = it },
                enabled = !isleniyor,
                tekSatir = false,
                minSatir = 3,
                klavye = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            hata?.let { Bant(it, tur = BantTuru.HATA) }
            (islem as? KayitIslemi.Hata)?.let { Bant(it.mesaj, tur = BantTuru.HATA) }
            Spacer(Modifier.height(8.dp))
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

/** "Sefer çizelgesi" (Yön B): Başlangıç durağı → Bitiş durağı, süre ortada. Durağa dokunmak saat seçiciyi açar. */
@Composable
internal fun SeferCizelgesi(
    baslangic: String,
    bitis: String,
    enabled: Boolean,
    basTikla: () -> Unit,
    bitTikla: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    val sureMetni: String?
    val ondalik: String?
    if (baslangic.isNotEmpty() && bitis.isNotEmpty() && FmKurallari.sureHatasi(baslangic, bitis) == null) {
        val dk = FmKurallari.sureDk(baslangic, bitis)
        sureMetni = FmKurallari.sureMetni(dk)
        ondalik = "${FmKurallari.saatOndalik(dk)} saat"
    } else {
        sureMetni = null
        ondalik = null
    }
    val ertesi = baslangic.isNotEmpty() && bitis.isNotEmpty() && FmKurallari.ertesiGun(baslangic, bitis)
    FmKart(kenar = cs.outline, kenarKalinlik = 2.dp) {
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Durak("BAŞLANGIÇ", baslangic, enabled, basTikla, "Başlangıç saatini seç")
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    sureMetni ?: "—",
                    style = MaterialTheme.typography.titleSmall.merge(RakamStili),
                    textAlign = TextAlign.Center,
                )
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                ) {
                    val y = size.height / 2f
                    drawLine(ek.vurgu, Offset(0f, y), Offset(size.width, y), 6f * density)
                    drawLine(cs.primary, Offset(0f, y), Offset(size.width, y), 1.5f * density)
                }
                Text(
                    ondalik ?: "süre",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
            Durak("BİTİŞ", bitis, enabled, bitTikla, "Bitiş saatini seç", ek = if (ertesi) "+1 gün" else null)
        }
    }
}

@Composable
private fun Durak(etiket: String, saat: String, enabled: Boolean, onClick: () -> Unit, aciklama: String, ek: String? = null) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .heightIn(min = Olcu.DokunmaEnAz)
            .clickable(enabled = enabled, onClickLabel = aciklama, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .background(cs.primary, CircleShape)
                .padding(4.dp)
                .background(Color.White, CircleShape)
        )
        Text(etiket, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Text(
            saat.ifEmpty { "Seçin" },
            style = MaterialTheme.typography.headlineSmall.merge(RakamStili),
            color = if (saat.isEmpty()) cs.onSurfaceVariant else cs.onSurface,
        )
        if (ek != null) {
            Text(ek, style = MaterialTheme.typography.labelSmall, color = cs.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TarihSecici(ilk: LocalDate, kapat: () -> Unit, secildi: (LocalDate) -> Unit) {
    val st = rememberDatePickerState(initialSelectedDateMillis = ilk.toEpochDay() * GUN_MS)
    DatePickerDialog(
        onDismissRequest = kapat,
        modifier = Modifier.heightIn(max = kullanilabilirYukseklik()),
        shape = Kose.Diyalog,
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        confirmButton = {
            TextButton(
                onClick = {
                    st.selectedDateMillis?.let { secildi(LocalDate.ofEpochDay(Math.floorDiv(it, GUN_MS))) }
                    kapat()
                },
                modifier = Modifier.heightIn(min = Olcu.DokunmaEnAz),
            ) { Text("Tamam", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            TextButton(onClick = kapat, modifier = Modifier.heightIn(min = Olcu.DokunmaEnAz)) {
                Text("İptal", style = MaterialTheme.typography.labelLarge)
            }
        },
    ) {
        DatePicker(state = st)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SaatSecici(baslik: String, ilk: String?, kapat: () -> Unit, secildi: (String) -> Unit) {
    val dk = ilk?.let { runCatching { FmKurallari.saatDk(it) }.getOrNull() } ?: (16 * 60 + 30)
    val st = rememberTimePickerState(initialHour = dk / 60, initialMinute = dk % 60, is24Hour = true)
    var klavye by remember { mutableStateOf(false) }
    FmDiyalog(
        baslik = baslik,
        onKapat = kapat,
        ikon = R.drawable.ik_saat,
        icerik = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (klavye) TimeInput(state = st) else TimePicker(state = st)
            }
            FmButon(
                metin = if (klavye) "Saat kadranını kullan" else "Klavyeyle gir",
                onClick = { klavye = !klavye },
                tur = ButonTuru.METIN,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        },
        butonlar = {
            // Yan yana: küçük ekranda kadrana, klavye açıkken saat alanına yer kalır.
            Row(horizontalArrangement = Arrangement.spacedBy(Olcu.Bosluk2)) {
                FmButon("İptal", onClick = kapat, tur = ButonTuru.IKINCIL, modifier = Modifier.weight(1f))
                FmButon("Tamam", onClick = {
                    secildi(FmKurallari.saat(st.hour * 60 + st.minute))
                    kapat()
                }, modifier = Modifier.weight(1f))
            }
        },
    )
}

@Composable
internal fun TelafiSecici(turler: TelafiTurleri, secili: String, kapat: () -> Unit, secildi: (String) -> Unit) {
    val sik = turler.sik.distinct()
    val diger = turler.siraliListe().filterNot { it in sik }
    FmDiyalog(
        baslik = "FM telafi türü",
        onKapat = kapat,
        ikon = R.drawable.ik_liste,
        icerik = {
            if (sik.isNotEmpty()) {
                BolumBasligi("Sık kullanılanlar")
                sik.forEach { TurSatiri(it, it == secili) { secildi(it); kapat() } }
                BolumBasligi("Tüm türler")
            }
            diger.forEach { TurSatiri(it, it == secili) { secildi(it); kapat() } }
        },
        butonlar = {
            FmButon("Kapat", onClick = kapat, tur = ButonTuru.IKINCIL)
        },
    )
}

@Composable
internal fun TurSatiri(metin: String, secili: Boolean, tiklandi: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = tiklandi,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Olcu.DokunmaEnAz),
        shape = Kose.Kart,
        color = if (secili) cs.primary else cs.surfaceVariant,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (secili) {
                Icon(painterResource(R.drawable.ik_onay), contentDescription = "seçili", tint = FmTema.ek.vurgu, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                metin,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (secili) FontWeight.Bold else FontWeight.Normal,
                color = if (secili) FmTema.ek.vurgu else cs.onSurface,
            )
        }
    }
}

@Composable
private fun CakismaDiyalogu(cakisanlar: List<Kayit>, devam: () -> Unit, vazgec: () -> Unit) {
    FmDiyalog(
        baslik = "Çakışan kayıt var",
        onKapat = vazgec,
        ikon = R.drawable.ik_uyari,
        icerik = {
            DiyalogMetni("Bu personel için saat aralığı kesişen kayıt bulundu:")
            cakisanlar.take(5).forEach { k ->
                Bant(
                    "${tarihMetni(k.tarih)} ${k.baslangic}–${k.bitis}" +
                        (if (k.ertesiGun) " (+1)" else "") + " · ${k.telafiTuru} · giren: ${k.giren}",
                    tur = BantTuru.UYARI,
                    ikon = R.drawable.ik_saat,
                )
            }
            if (cakisanlar.size > 5) DiyalogMetni("… ve ${cakisanlar.size - 5} kayıt daha")
            DiyalogMetni("Yine de kaydetmek istiyor musunuz?")
        },
        butonlar = {
            FmButon("Yine de kaydet", onClick = devam, ikon = R.drawable.ik_onay)
            FmButon("Vazgeç", onClick = vazgec, tur = ButonTuru.IKINCIL)
        },
    )
}

/** Kayıt sonucu ekranı: "Kaydedildi" / "İnternet yok – sıraya alındı" (V3 §7-6). */
@Composable
fun SonucEkrani(vm: AnaViewModel, devam: () -> Unit, anaSayfa: () -> Unit) {
    val sonuc by vm.sonuc.collectAsState()
    val s = sonuc
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    Scaffold(topBar = { UstCubuk("Sonuç") }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.Bosluk5),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (s == null) {
                Text("Sonuç bilgisi yok.", style = MaterialTheme.typography.bodyLarge)
            } else {
                val gonderildi = s.sonuc.durum == KaydetDurumu.GONDERILDI
                Box(
                    Modifier
                        .size(104.dp)
                        .background(if (gonderildi) ek.basari else ek.uyariKap, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (gonderildi) R.drawable.ik_onay else R.drawable.ik_kum_saati),
                        contentDescription = null,
                        tint = if (gonderildi) Color.White else ek.uyariKapUst,
                        modifier = Modifier.size(56.dp),
                    )
                }
                Text(
                    if (gonderildi) "Kaydedildi" else "İnternet yok – sıraya alındı",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (gonderildi) ek.basari else cs.onSurface,
                    textAlign = TextAlign.Center,
                )
                if (!gonderildi) {
                    Bant(
                        "Kayıt cihazda saklandı; bağlantı gelince otomatik gönderilecek." +
                            (s.sonuc.hata?.let { "\nAyrıntı: $it" } ?: ""),
                        tur = BantTuru.UYARI,
                        ikon = R.drawable.ik_kum_saati,
                    )
                }
                FmKart(serit = hatRengi(s.kayit.yerleske)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OzetSatiri(R.drawable.ik_kullanici, s.kayit.ad)
                        OzetSatiri(R.drawable.ik_takvim, "${tarihMetni(s.kayit.tarih)} ${s.kayit.baslangic}–${s.kayit.bitis}")
                        OzetSatiri(R.drawable.ik_saat, "${FmKurallari.sureMetni(s.kayit.sureDk)} · ${s.kayit.telafiTuru}")
                    }
                }
            }
            FmButon(
                if (s?.islem == "ekle") "Yeni FM kaydı" else "Devam",
                onClick = devam,
                ikon = if (s?.islem == "ekle") R.drawable.ik_ekle else R.drawable.ik_ileri,
            )
            FmButon("Ana sayfa", onClick = anaSayfa, tur = ButonTuru.IKINCIL)
        }
    }
}

@Composable
private fun OzetSatiri(ikon: Int, metin: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(ikon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(Olcu.Ikon))
        Spacer(Modifier.width(10.dp))
        Text(metin, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp))
    }
}
