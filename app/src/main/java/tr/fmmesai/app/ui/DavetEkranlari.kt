package tr.fmmesai.app.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmSifreAlani
import tr.fmmesai.app.ui.tema.Olcu

/*
 * Davet ekranları (TASARIM §12.3). Davet metni yalnız ViewModel belleğinde durur: rememberSaveable, günlük veya dosya yok.
 */

/** Ekran açıkken ekran görüntüsü ve son uygulamalar önizlemesi kapalıdır. */
@Composable
private fun GizliEkran() {
    val pencere = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(pencere) {
        pencere.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { pencere.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private fun panodanAl(c: Context): String? =
    c.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()

private fun panoyuTemizle(c: Context) {
    val pano = c.getSystemService(ClipboardManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 28) pano.clearPrimaryClip()
    else pano.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
}

/** Giriş → "Davetim var". */
@Composable
fun DavetAcEkrani(vm: AnaViewModel, mesaj: String?) {
    GizliEkran()
    val davet by vm.gelenDavet.collectAsState()
    val isleniyor by vm.girisIsleniyor.collectAsState()
    val context = LocalContext.current
    val okuyucu = rememberLauncherForActivityResult(ScanContract()) { sonuc ->
        // null: kullanıcı vazgeçti veya kamera izni vermedi
        sonuc.contents?.let { vm.davetAlindi(it, "Bu kare kod FM Mesai daveti değil.") }
    }
    val kameraVar = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    DavetAcIcerik(
        davetVar = davet != null,
        kameraVar = kameraVar,
        mesaj = mesaj,
        isleniyor = isleniyor,
        // Kamera izni yalnız burada, okuyucu açılınca istenir.
        okut = {
            okuyucu.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("Yöneticinizin ekranındaki kare kodu çerçeveye alın")
                    .setBeepEnabled(false)
                    .setOrientationLocked(false)
                    .addExtra(Intents.Scan.SHOW_MISSING_CAMERA_PERMISSION_DIALOG, true)
                    .addExtra(
                        Intents.Scan.MISSING_CAMERA_PERMISSION_DIALOG_MESSAGE,
                        "Kamera izni verilmedi. İzni telefonun ayarlarından açabilir ya da davet mesajını yapıştırabilirsiniz.",
                    )
            )
        },
        yapistir = {
            if (vm.davetAlindi(panodanAl(context), "Panoda davet bulunamadı. Mesajın tamamını kopyalayıp yeniden deneyin.")) panoyuTemizle(context)
        },
        ac = vm::davetAc,
        geri = { vm.geciciGirisIptal() },
    )
}

@Composable
internal fun DavetAcIcerik(
    davetVar: Boolean,
    mesaj: String?,
    isleniyor: Boolean,
    okut: () -> Unit,
    yapistir: () -> Unit,
    ac: (String, String) -> Unit,
    geri: () -> Unit,
    kameraVar: Boolean = true,
) {
    var sicil by rememberSaveable { mutableStateOf("") }
    var sifre by remember { mutableStateOf("") }
    var gorunur by rememberSaveable { mutableStateOf(false) }
    val hazir = davetVar && sicil.isNotBlank() && sifre.isNotBlank()
    fun gonder() {
        if (hazir && !isleniyor) ac(sicil, sifre)
    }
    BackHandler(enabled = !isleniyor, onBack = geri)

    Scaffold(topBar = { UstCubuk("Davetle ilk giriş", geri = { if (!isleniyor) geri() }) }) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            mesaj?.let { Bant(it, tur = BantTuru.HATA) }
            if (davetVar) {
                Bant("Davet alındı. Sicilinizi ve yöneticinizin söylediği ilk şifreyi girin.", tur = BantTuru.BASARI)
            } else {
                Text(
                    "Yöneticinizin ekranındaki kare kodu okutun. Davet mesajla geldiyse mesajın tamamını kopyalayıp yapıştırın.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (kameraVar) FmButon(
                "Kare kodu okut", onClick = okut, ikon = R.drawable.ik_kare_kod, enabled = !isleniyor,
                tur = if (davetVar) ButonTuru.IKINCIL else ButonTuru.ANA,
            )
            FmButon("Davet metnini yapıştır", onClick = yapistir, enabled = !isleniyor, tur = ButonTuru.IKINCIL)
            FmAlan(
                etiket = "Sicil no",
                deger = sicil,
                degisti = { sicil = it.trim() },
                ikon = R.drawable.ik_kullanici,
                enabled = !isleniyor,
                klavye = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            )
            FmSifreAlani(
                etiket = "İlk şifre",
                deger = sifre,
                degisti = { sifre = it },
                gorunur = gorunur,
                gorunurDegisti = { gorunur = it },
                enabled = !isleniyor,
                klavye = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                eylemler = KeyboardActions(onDone = { gonder() }),
            )
            FmButon(
                metin = "Daveti aç",
                onClick = { gonder() },
                sagIkon = R.drawable.ik_ileri,
                enabled = hazir,
                isleniyor = isleniyor,
                isleniyorMetni = "Denetleniyor…",
            )
        }
    }
}

/** Yönetici: yeni verilen davet. Kapanınca yeniden gösterilemez. */
@Composable
fun DavetGosterEkrani(davet: DavetGosterimi, uygulamaLinki: String, kapat: () -> Unit) {
    GizliEkran()
    val context = LocalContext.current
    DavetGosterIcerik(
        davet,
        paylas = {
            val gonder = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, davetMesaji(davet.davet, uygulamaLinki))
            context.startActivity(Intent.createChooser(gonder, "Daveti gönder"))
        },
        kapat = kapat,
    )
}

/** İlk şifrenin ne olduğu mesaja yazılmaz; yönetici ayrıca söyler. */
internal fun davetMesaji(davet: String, uygulamaLinki: String) =
    "FM Mesai davetiniz (7 gün geçerli, bir kez kullanılır).\n\n" +
        "1. Uygulamayı kurun: $uygulamaLinki\n" +
        "2. Bu mesajın tamamını kopyalayın.\n" +
        "3. Uygulamada \"Davetim var\" → \"Davet metnini yapıştır\" deyin; sicilinizi ve yöneticinizin söylediği ilk şifreyi girin.\n\n" +
        "Bu mesajı kimseye iletmeyin; giriş yaptıktan sonra silin.\n\n" + davet

@Composable
internal fun DavetGosterIcerik(davet: DavetGosterimi, paylas: () -> Unit, kapat: () -> Unit) {
    // Kapanan davet yeniden gösterilemez: geri tuşu önce sorar.
    var sor by rememberSaveable { mutableStateOf(false) }
    BackHandler { sor = true }
    if (sor) {
        FmDiyalog(
            baslik = "Davet kapatılsın mı?",
            onKapat = { sor = false },
            ikon = R.drawable.ik_kare_kod,
            icerik = { DiyalogMetni("Kişi daveti henüz almadıysa yeniden \"Yeni davet\" vermeniz gerekir.") },
            butonlar = {
                FmButon("Davette kal", onClick = { sor = false })
                FmButon("Daveti kapat", onClick = kapat, tur = ButonTuru.IKINCIL)
            },
        )
    }
    Scaffold(topBar = { UstCubuk("Davet", geri = { sor = true }) }) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Kullanıcı adı: ${davet.kullanici}, ilk şifre: ${davet.ilkSifre}", style = MaterialTheme.typography.titleMedium)
            Text(
                "Kişi kendi telefonunda FM Mesai'yi açar, \"Davetim var\" der ve bu kare kodu okutur. 7 gün geçerlidir, bir kez kullanılır.",
                style = MaterialTheme.typography.bodyLarge,
            )
            KareKod(
                davet.davet,
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
            )
            Bant("Bu ekran kapanınca davet yeniden gösterilemez; gerekirse \"Yeni davet\" verirsiniz.", tur = BantTuru.BILGI)
            FmButon("Tamam", onClick = kapat, ikon = R.drawable.ik_onay)
            Bant(
                "Kişi yanınızda değilse mesajla gönderebilirsiniz. Yalnız ilgili kişiye gönderin, grupta paylaşmayın. Mesaj, gönderdiğiniz " +
                    "uygulamada kalır ve ele geçiren biri kişinin mesailerini görebilir; kişiden girişten sonra silmesini isteyin.",
                tur = BantTuru.UYARI,
            )
            FmButon("Mesajla paylaş", onClick = paylas, ikon = R.drawable.ik_paylas, tur = ButonTuru.IKINCIL)
        }
    }
}

internal fun kareKodMatrisi(metin: String): BitMatrix = QRCodeWriter().encode(
    metin, BarcodeFormat.QR_CODE, 0, 0,
    mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 4),
)

@Composable
private fun KareKod(metin: String, modifier: Modifier) {
    val m = remember(metin) { kareKodMatrisi(metin) }
    Canvas(
        modifier
            .aspectRatio(1f)
            .background(Color.White)
            .semantics { contentDescription = "Davet kare kodu" }
    ) {
        // Tam piksele oturtulur; yoksa kareler arasında ince çizgiler kalır.
        val kenar = kotlin.math.floor(size.minDimension / m.width).coerceAtLeast(1f)
        val bas = kotlin.math.floor((size.minDimension - kenar * m.width) / 2)
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m[x, y]) drawRect(Color.Black, Offset(bas + x * kenar, bas + y * kenar), Size(kenar, kenar))
        }
    }
}
