package tr.fmmesai.app.ui

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.FmSifreAlani
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.veri.FmKurallari

/**
 * Canlı kural listesi için YALNIZ GÖRÜNTÜ amaçlı yardımcı (TASARIM-V3 §10.1). Asıl doğrulama
 * AyarKurallari.sifreKuraliHatasi ile VM'de yapılır; kural metni değişmez.
 */
fun sifreKurallari(yeni: String, sicil: String): List<Pair<String, Boolean>> {
    val ad = sicil.trim().lowercase()
    val s = FmKurallari.sicilNormal(ad)
    val sicilYok = yeni.isNotEmpty() &&
        (ad.isEmpty() || !yeni.lowercase().contains(ad)) &&
        (s.length < 3 || !yeni.contains(s))
    return listOf(
        "En az 8 karakter" to (yeni.length >= 8),
        "En az bir harf ve bir rakam" to (yeni.any { it.isLetter() } && yeni.any { it.isDigit() }),
        "Sicil numaranızı içermiyor" to sicilYok,
    )
}

@Composable
private fun KuralListesi(yeni: String, sicil: String) {
    val ek = FmTema.ek
    FmKart {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Şifre kuralları", style = MaterialTheme.typography.labelMedium)
            for ((metin, tamam) in sifreKurallari(yeni, sicil)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(if (tamam) R.drawable.ik_onay else R.drawable.ik_kapat),
                        contentDescription = if (tamam) "sağlanıyor" else "sağlanmıyor",
                        tint = if (tamam) ek.basari else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(metin, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** İlk giriş / sıfırlama sonrası zorunlu "Yeni şifre belirle" ekranı (TASARIM §3.3 adım 2; V3 §7-2). */
@Composable
fun YeniSifreEkrani(vm: AnaViewModel, kullanici: String, ad: String, davetle: Boolean = false) {
    var yeni by rememberSaveable { mutableStateOf("") }
    var tekrar by rememberSaveable { mutableStateOf("") }
    var gorunur by rememberSaveable { mutableStateOf(false) }
    val isleniyor by vm.sifreIsleniyor.collectAsState()
    val hata by vm.sifreHatasi.collectAsState()

    BackHandler { if (!isleniyor) vm.geciciGirisIptal() }

    Scaffold(topBar = { UstCubuk("Yeni şifre belirle") }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Hoş geldiniz, $ad", style = MaterialTheme.typography.titleMedium)
            Text(
                if (davetle) {
                    "Davetiniz açıldı (kullanıcı adı: $kullanici). Kendi şifrenizi belirleyin. Hesabınız yalnız bu telefonda durur; " +
                        "şifrenizi unutursanız veya telefon değiştirirseniz yöneticinizden yeni davet istersiniz."
                } else {
                    "Geçici şifreyle giriş yaptınız (kullanıcı adı: $kullanici). Devam etmek için kendi şifrenizi belirleyin."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            KuralListesi(yeni, kullanici)
            FmSifreAlani("Yeni şifre", yeni, { yeni = it; vm.sifreHatasiTemizle() }, gorunur, { gorunur = it }, enabled = !isleniyor)
            FmSifreAlani("Yeni şifre (tekrar)", tekrar, { tekrar = it; vm.sifreHatasiTemizle() }, gorunur, { gorunur = it }, enabled = !isleniyor)
            if (tekrar.isNotEmpty() && tekrar != yeni) {
                Bant("Yeni şifreler aynı değil.", tur = BantTuru.UYARI)
            }
            hata?.let { Bant(it, tur = BantTuru.HATA) }
            FmButon(
                metin = "Şifreyi kaydet ve devam et",
                onClick = { vm.yeniSifreBelirle(yeni, tekrar) },
                ikon = R.drawable.ik_onay,
                enabled = yeni.isNotEmpty() && tekrar.isNotEmpty(),
                isleniyor = isleniyor,
            )
            FmButon(
                metin = if (davetle) "Vazgeç ve davet ekranına dön" else "Vazgeç ve giriş ekranına dön",
                onClick = { vm.geciciGirisIptal() },
                tur = ButonTuru.METIN,
                enabled = !isleniyor,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

/** Ayarlar → Şifre değiştir (TASARIM §3.3 adım 6; V3 §7-2b). */
@Composable
fun SifreDegistirEkrani(vm: AnaViewModel, sicil: String, geri: () -> Unit) {
    var eski by rememberSaveable { mutableStateOf("") }
    var yeni by rememberSaveable { mutableStateOf("") }
    var tekrar by rememberSaveable { mutableStateOf("") }
    var gorunur by rememberSaveable { mutableStateOf(false) }
    val isleniyor by vm.sifreIsleniyor.collectAsState()
    val hata by vm.sifreHatasi.collectAsState()

    DisposableEffect(Unit) {
        vm.sifreHatasiTemizle()
        onDispose { vm.sifreHatasiTemizle() }
    }

    Scaffold(topBar = { UstCubuk("Şifre değiştir", geri = geri) }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FmSifreAlani("Mevcut şifre", eski, { eski = it; vm.sifreHatasiTemizle() }, gorunur, { gorunur = it }, enabled = !isleniyor)
            KuralListesi(yeni, sicil)
            FmSifreAlani("Yeni şifre", yeni, { yeni = it; vm.sifreHatasiTemizle() }, gorunur, { gorunur = it }, enabled = !isleniyor)
            FmSifreAlani("Yeni şifre (tekrar)", tekrar, { tekrar = it; vm.sifreHatasiTemizle() }, gorunur, { gorunur = it }, enabled = !isleniyor)
            if (tekrar.isNotEmpty() && tekrar != yeni) {
                Bant("Yeni şifreler aynı değil.", tur = BantTuru.UYARI)
            }
            hata?.let { Bant(it, tur = BantTuru.HATA) }
            FmButon(
                metin = "Şifreyi değiştir",
                onClick = { vm.sifreDegistir(eski, yeni, tekrar, tamam = geri) },
                ikon = R.drawable.ik_anahtar,
                enabled = eski.isNotEmpty() && yeni.isNotEmpty() && tekrar.isNotEmpty(),
                isleniyor = isleniyor,
            )
        }
    }
}

/** Güncelleme penceresi (TASARIM §5; V3 §7-12, 13). Zorunluysa kapatılamaz. */
@Composable
fun GuncellemeDiyalogu(vm: AnaViewModel, uyari: GuncellemeUyarisi) {
    val context = LocalContext.current
    fun indir() {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vm.indirmeLinki)))
        } catch (e: Exception) {
            vm.mesajGoster("Tarayıcı açılamadı")
        }
        vm.guncellemeIndirildi()
    }
    if (uyari.zorunlu) {
        FmDiyalog(
            baslik = "Güncelleme gerekli",
            onKapat = {},
            ikon = R.drawable.ik_yuksek_gerilim,
            kapatilabilir = false,
            tehlikeSeridi = true,
            icerik = {
                DiyalogMetni("Bu sürüm artık kullanılamıyor. Güncel uygulamayı indirin.")
                uyari.not?.let { Bant(it, tur = BantTuru.BILGI) }
            },
            butonlar = {
                FmButon("İndir", onClick = { indir() }, ikon = R.drawable.ik_indir)
                Text(
                    "FM girişi, güncelleme yapılana kadar kapalıdır.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            },
        )
    } else {
        FmDiyalog(
            baslik = "Yeni sürüm var",
            onKapat = { vm.guncellemeSonra() },
            ikon = R.drawable.ik_indir,
            icerik = {
                DiyalogMetni("Yeni sürüm var (1.0.${uyari.yeniSurum ?: "?"}). Güncel uygulamayı indirin.")
            },
            butonlar = {
                FmButon("İndir", onClick = { indir() }, ikon = R.drawable.ik_indir)
                FmButon("Sonra", onClick = { vm.guncellemeSonra() }, tur = ButonTuru.IKINCIL)
                Text(
                    "“Sonra” derseniz bu sürüm 24 saat tekrar sorulmaz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            },
        )
    }
}
