package tr.fmmesai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmSifreAlani
import tr.fmmesai.app.ui.bilesen.HatBaslikCizimi
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Olcu

/** Marka alanı (Yön B): grafit zemin, şimşek + ad, katener ve metro aracı çizimi, sarı şerit. */
@Composable
fun MarkaAlani(altBaslik: String) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(cs.primary)
            .statusBarsPadding()
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ik_simsek),
                contentDescription = null,
                tint = FmTema.ek.vurgu,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text("FM Mesai", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }
        Text(
            altBaslik,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp),
        )
        HatBaslikCizimi(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            renk = FmTema.ek.desen,
            vurgu = FmTema.ek.vurgu,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(FmTema.ek.vurgu)
        )
    }
}

/** Giriş — TASARIM-V3 §7-1. */
@Composable
fun GirisEkrani(vm: AnaViewModel, mesaj: String?) {
    var kullanici by rememberSaveable { mutableStateOf("") }
    var sifre by rememberSaveable { mutableStateOf("") }
    var sifreGorunur by rememberSaveable { mutableStateOf(false) }
    val isleniyor by vm.girisIsleniyor.collectAsState()

    fun gonder() {
        if (kullanici.isNotBlank() && sifre.isNotEmpty() && !isleniyor) vm.giris(kullanici, sifre)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)) // düğmeler çubuğun altına kaymasın
            .imePadding()
            .verticalScroll(rememberScrollState())
    ) {
        MarkaAlani("Fazla mesai kayıt uygulaması")
        Column(
            Modifier
                .padding(Olcu.Bosluk5)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                "Kullanıcı adınız sicil numaranızdır. İlk girişte (veya şifreniz sıfırlandıysa) yöneticinizin verdiği " +
                    "geçici şifreyi girin; ardından kendi şifrenizi belirlersiniz. Girişten sonra şifre tekrar sorulmaz.",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
            )
            if (mesaj != null) {
                Bant(mesaj, tur = BantTuru.HATA)
            }
            FmAlan(
                etiket = "Kullanıcı adı (sicil no)",
                deger = kullanici,
                degisti = { kullanici = it.trim() },
                ikon = R.drawable.ik_kullanici,
                enabled = !isleniyor,
                klavye = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                ),
            )
            FmSifreAlani(
                etiket = "Şifre",
                deger = sifre,
                degisti = { sifre = it },
                gorunur = sifreGorunur,
                gorunurDegisti = { sifreGorunur = it },
                enabled = !isleniyor,
                klavye = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                eylemler = KeyboardActions(onDone = { gonder() }),
            )
            FmButon(
                metin = "Giriş",
                onClick = { gonder() },
                sagIkon = R.drawable.ik_ileri,
                enabled = kullanici.isNotBlank() && sifre.isNotEmpty(),
                isleniyor = isleniyor,
                isleniyorMetni = "Doğrulanıyor…",
            )
            FmButon(
                metin = "Davetim var",
                onClick = { vm.davetBasla() },
                tur = ButonTuru.IKINCIL,
                ikon = R.drawable.ik_kare_kod,
                enabled = !isleniyor,
            )
            Text(
                "Yöneticiniz size kare kod veya davet mesajı verdiyse ilk girişinizi buradan yapın.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Sürüm ${vm.surumAdi}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
