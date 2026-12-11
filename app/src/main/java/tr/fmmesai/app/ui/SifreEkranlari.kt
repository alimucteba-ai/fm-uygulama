package tr.fmmesai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

private const val SIFRE_KURALI = "En az 8 karakter; en az bir harf ve bir rakam; sicil numaranızı içeremez."

@Composable
private fun SifreAlani(etiket: String, deger: String, gorunur: Boolean, enabled: Boolean, degisti: (String) -> Unit) {
    OutlinedTextField(
        value = deger,
        onValueChange = degisti,
        label = { Text(etiket) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (gorunur) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun KaydetDugmesi(metin: String, isleniyor: Boolean, enabled: Boolean, tiklandi: () -> Unit) {
    Button(onClick = tiklandi, enabled = enabled && !isleniyor, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        if (isleniyor) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.size(12.dp))
            Text("Kaydediliyor…")
        } else {
            Text(metin)
        }
    }
}

/** İlk giriş / sıfırlama sonrası zorunlu "Yeni şifre belirle" ekranı (TASARIM §3.3 adım 2). */
@Composable
fun YeniSifreEkrani(vm: AnaViewModel, kullanici: String, ad: String) {
    var yeni by rememberSaveable { mutableStateOf("") }
    var tekrar by rememberSaveable { mutableStateOf("") }
    var gorunur by rememberSaveable { mutableStateOf(false) }
    val isleniyor by vm.sifreIsleniyor.collectAsState()
    val hata by vm.sifreHatasi.collectAsState()

    Scaffold(topBar = { UstCubuk("Yeni şifre belirle") }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Hoş geldiniz, $ad", style = MaterialTheme.typography.titleMedium)
            Text(
                "Geçici şifreyle giriş yaptınız (kullanıcı adı: $kullanici). Devam etmek için kendi şifrenizi belirleyin.",
                style = MaterialTheme.typography.bodyMedium,
            )
            BilgiKarti(SIFRE_KURALI)
            SifreAlani("Yeni şifre", yeni, gorunur, !isleniyor) { yeni = it; vm.sifreHatasiTemizle() }
            SifreAlani("Yeni şifre (tekrar)", tekrar, gorunur, !isleniyor) { tekrar = it; vm.sifreHatasiTemizle() }
            TextButton(onClick = { gorunur = !gorunur }) { Text(if (gorunur) "Şifreyi gizle" else "Şifreyi göster") }
            hata?.let { BilgiKarti(it, uyari = true) }
            KaydetDugmesi("Şifreyi kaydet ve devam et", isleniyor, yeni.isNotEmpty() && tekrar.isNotEmpty()) {
                vm.yeniSifreBelirle(yeni, tekrar)
            }
            TextButton(onClick = { vm.geciciGirisIptal() }, enabled = !isleniyor) {
                Text("Vazgeç ve giriş ekranına dön")
            }
        }
    }
}

/** Ayarlar → Şifre değiştir (TASARIM §3.3 adım 6). */
@Composable
fun SifreDegistirEkrani(vm: AnaViewModel, geri: () -> Unit) {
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
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BilgiKarti(SIFRE_KURALI)
            SifreAlani("Mevcut şifre", eski, gorunur, !isleniyor) { eski = it; vm.sifreHatasiTemizle() }
            SifreAlani("Yeni şifre", yeni, gorunur, !isleniyor) { yeni = it; vm.sifreHatasiTemizle() }
            SifreAlani("Yeni şifre (tekrar)", tekrar, gorunur, !isleniyor) { tekrar = it; vm.sifreHatasiTemizle() }
            TextButton(onClick = { gorunur = !gorunur }) { Text(if (gorunur) "Şifreleri gizle" else "Şifreleri göster") }
            hata?.let { BilgiKarti(it, uyari = true) }
            KaydetDugmesi("Şifreyi değiştir", isleniyor, eski.isNotEmpty() && yeni.isNotEmpty() && tekrar.isNotEmpty()) {
                vm.sifreDegistir(eski, yeni, tekrar, tamam = geri)
            }
        }
    }
}

/** Güncelleme penceresi (TASARIM §5). Zorunluysa kapatılamaz. */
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
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Güncelleme gerekli") },
            text = {
                Text(
                    "Bu sürüm artık kullanılamıyor. Güncel uygulamayı indirin." +
                        (uyari.not?.let { "\n\n$it" } ?: "")
                )
            },
            confirmButton = { TextButton(onClick = { indir() }) { Text("İndir") } },
        )
    } else {
        AlertDialog(
            onDismissRequest = { vm.guncellemeSonra() },
            title = { Text("Yeni sürüm var") },
            text = {
                Text("Yeni sürüm var (1.0.${uyari.yeniSurum ?: "?"}). Güncel uygulamayı indirin.")
            },
            confirmButton = { TextButton(onClick = { indir() }) { Text("İndir") } },
            dismissButton = { TextButton(onClick = { vm.guncellemeSonra() }) { Text("Sonra") } },
        )
    }
}
