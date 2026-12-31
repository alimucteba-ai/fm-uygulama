package tr.fmmesai.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import tr.fmmesai.app.ui.tema.Kose
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import tr.fmmesai.app.veri.Oturum

private object Rota {
    const val ANA = "ana"
    const val PERSONEL = "personel"
    const val FM = "fm"
    const val SONUC = "sonuc"
    const val KAYITLARIM = "kayitlarim"
    const val RAPOR = "rapor"
    const val AYARLAR = "ayarlar"
    const val KULLANICILAR = "kullanicilar"
    const val SIFRE = "sifre"
    const val TALEPLER = "talepler"
}

@Composable
fun UygulamaKoku(vm: AnaViewModel) {
    val durum by vm.durum.collectAsState()
    val guncellemeUyarisi by vm.guncellemeUyarisi.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.mesajlar.collect { snackbar.showSnackbar(it) }
    }
    Box(Modifier.fillMaxSize()) {
        when (val d = durum) {
            is UygulamaDurumu.Yukleniyor -> YukleniyorKutusu("Oturum denetleniyor…")
            is UygulamaDurumu.Giris -> GirisEkrani(vm, d.mesaj)
            is UygulamaDurumu.Hazir -> if (d.oturum.calisan) CalisanNavigasyon(vm, d.oturum) else AnaNavigasyon(vm, d.oturum)
            is UygulamaDurumu.SifreBelirle -> YeniSifreEkrani(vm, d.kullanici, d.ad, d.davetle)
            is UygulamaDurumu.DavetAc -> DavetAcEkrani(vm, d.mesaj)
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding(),
        ) { veri ->
            // V3 §7: koyu zemin (#1C2330), 16 sp yazı
            Snackbar(
                snackbarData = veri,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                shape = Kose.Kart,
            )
        }
    }
    guncellemeUyarisi?.let { GuncellemeDiyalogu(vm, it) }
}

@Composable
private fun AnaNavigasyon(vm: AnaViewModel, oturum: Oturum) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Rota.ANA) {
        composable(Rota.ANA) {
            AnaEkran(
                vm = vm,
                oturum = oturum,
                yerleskeSecildi = { y ->
                    vm.yerleskeSec(y)
                    nav.navigate(Rota.PERSONEL)
                },
                kayitlarimaGit = { nav.navigate(Rota.KAYITLARIM) },
                raporaGit = { nav.navigate(Rota.RAPOR) },
                ayarlaraGit = { nav.navigate(Rota.AYARLAR) },
                kullanicilaraGit = { nav.navigate(Rota.KULLANICILAR) },
                taleplereGit = { nav.navigate(Rota.TALEPLER) },
            )
        }
        composable(Rota.PERSONEL) {
            PersonelEkrani(
                vm = vm,
                geri = { nav.popBackStack() },
                personelSecildi = { p ->
                    vm.yeniKayitBaslat(p)
                    nav.navigate(Rota.FM)
                },
            )
        }
        composable(Rota.FM) {
            FmGirisEkrani(
                vm = vm,
                geri = { nav.popBackStack() },
                bitti = {
                    nav.navigate(Rota.SONUC) {
                        popUpTo(Rota.FM) { inclusive = true }
                    }
                },
            )
        }
        composable(Rota.SONUC) {
            SonucEkrani(
                vm = vm,
                devam = { nav.popBackStack() },
                anaSayfa = { nav.popBackStack(Rota.ANA, inclusive = false) },
            )
        }
        composable(Rota.KAYITLARIM) {
            KayitlarimEkrani(
                vm = vm,
                geri = { nav.popBackStack() },
                duzenle = { k ->
                    vm.duzenlemeBaslat(k)
                    nav.navigate(Rota.FM)
                },
            )
        }
        composable(Rota.RAPOR) {
            RaporEkrani(
                vm = vm,
                geri = { nav.popBackStack() },
                duzenle = { k ->
                    vm.duzenlemeBaslat(k)
                    nav.navigate(Rota.FM)
                },
            )
        }
        composable(Rota.AYARLAR) {
            AyarlarEkrani(
                vm = vm,
                oturum = oturum,
                geri = { nav.popBackStack() },
                sifreDegistir = { nav.navigate(Rota.SIFRE) },
            )
        }
        composable(Rota.KULLANICILAR) {
            KullanicilarEkrani(vm = vm, oturum = oturum, geri = { nav.popBackStack() })
        }
        composable(Rota.TALEPLER) {
            TaleplerEkrani(vm = vm, geri = { nav.popBackStack() }, formaGit = { nav.navigate(Rota.FM) })
        }
        composable(Rota.SIFRE) {
            SifreDegistirEkrani(vm = vm, sicil = oturum.kullanici, geri = { nav.popBackStack() })
        }
    }
}
