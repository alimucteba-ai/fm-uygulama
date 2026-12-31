package tr.fmmesai.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tr.fmmesai.app.R
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.ui.bilesen.AlanEtiketi
import tr.fmmesai.app.ui.bilesen.AlcakSinir
import tr.fmmesai.app.ui.bilesen.AltEylemCubugu
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BasHarf
import tr.fmmesai.app.ui.bilesen.BolumluSecici
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.HatRozeti
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.bilesen.RolCipi
import tr.fmmesai.app.ui.bilesen.klavyeAcik
import tr.fmmesai.app.ui.bilesen.kullanilabilirYukseklik
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.hatRengi
import tr.fmmesai.app.veri.AyarKurallari.KullaniciDurumu
import tr.fmmesai.app.veri.AyarKurallari.KullaniciSatiri
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Oturum
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.YerleskeKurallari

private sealed interface KullaniciOnayi {
    data class Sifirla(val satir: KullaniciSatiri) : KullaniciOnayi
    data class Rol(val satir: KullaniciSatiri, val yeniRol: String) : KullaniciOnayi
    data class Sil(val satir: KullaniciSatiri) : KullaniciOnayi
    data class YerleskeAta(val satir: KullaniciSatiri) : KullaniciOnayi
}


private fun rolMetni(rol: String?) = when (rol) {
    "yonetici" -> "Yönetici"
    "personel" -> "Vardiya amiri (FM girer)"
    "calisan" -> "Personel (yalnız kendini görür)"
    null -> "?"
    else -> rol.toString()
}

private fun rolIkonu(rol: String) = when (rol) {
    "yonetici" -> R.drawable.ik_yonetici
    "calisan" -> R.drawable.ik_kullanici
    else -> R.drawable.ik_personel_kask
}

/** Yönetici "Kullanıcılar" ekranı (TASARIM §3.4, V3 §7-10). */
@Composable
fun KullanicilarEkrani(vm: AnaViewModel, oturum: Oturum, geri: () -> Unit) {
    val durum by vm.kullanicilar.collectAsState()
    val isleniyor by vm.kullaniciIsleniyor.collectAsState()
    val bilgi by vm.kullaniciBilgi.collectAsState()
    val personel by vm.personel.collectAsState()
    val davet by vm.verilenDavet.collectAsState()
    var ekleAcik by remember { mutableStateOf(false) }
    val listeDurumu = rememberLazyListState()
    var onay by remember { mutableStateOf<KullaniciOnayi?>(null) }

    if (!oturum.yonetici) {
        LaunchedEffect(Unit) { geri() }
        return
    }
    LaunchedEffect(Unit) { vm.kullanicilarYukle() }

    davet?.let {
        DavetGosterEkrani(it, vm.indirmeLinki, kapat = { vm.davetKapat() })
        return
    }

    if (ekleAcik) {
        KullaniciEkleEkrani(personel.veri, kapat = { ekleAcik = false }, kisiselKurulu = oturum.kisisel != null) { sicil, ad, rol, yerleske ->
            ekleAcik = false
            vm.kullaniciEkle(sicil, ad, rol, yerleske)
        }
        return
    }

    Scaffold(
        topBar = {
            UstCubuk("Kullanıcılar", geri = geri) {
                IkonButon(R.drawable.ik_yenile, "Yenile", { vm.kullanicilarYukle() })
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (!isleniyor) ekleAcik = true },
                // Bu düğme türü metnini TalkBack'e vermez; ad ikondan okunur.
                icon = { Icon(painterResource(R.drawable.ik_ekle), contentDescription = "Kullanıcı ekle", modifier = Modifier.size(26.dp)) },
                text = { Text("Kullanıcı ekle", style = MaterialTheme.typography.labelLarge) },
                containerColor = FmTema.ek.anaButon,
                contentColor = FmTema.ek.anaButonUst,
                shape = Kose.Buton,
                modifier = Modifier
                    // Yatayda gezinme tuşları yanda olabilir.
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                    .heightIn(min = Olcu.ButonYukseklik)
                    .border(2.dp, MaterialTheme.colorScheme.outline, Kose.Buton),
            )
        },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
        ) {
            if (durum.yukleniyor || isleniyor) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            durum.hata?.let { Bant(it, tur = BantTuru.HATA, modifier = Modifier.padding(Olcu.ListeKenar)) }
            Text(
                "${durum.veri.size} kullanıcı · ${durum.veri.count { it.yonetici }} yönetici",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = Olcu.EkranKenar, vertical = 10.dp),
            )
            LazyColumn(
                state = listeDurumu,
                contentPadding = PaddingValues(start = Olcu.ListeKenar, end = Olcu.ListeKenar, top = 2.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(durum.veri, key = { it.kayit.h }) { s ->
                    KullaniciKarti(
                        satir = s,
                        yerleske = s.meta?.let { m -> YerleskeKurallari.kullaniciYerleskesi(m.yerleske, m.kullanici, personel.veri) },
                        ben = s.kayit.h.equals(oturum.h, ignoreCase = true),
                        kisiselKurulu = oturum.kisisel != null,
                        etkin = !isleniyor,
                        sec = { onay = it },
                    )
                }
            }
        }
    }

    (onay as? KullaniciOnayi.YerleskeAta)?.let { o ->
        YerleskeAtaDiyalogu(
            satir = o.satir,
            listeden = o.satir.meta?.let { YerleskeKurallari.kullaniciYerleskesi(null, it.kullanici, personel.veri).yerleske },
            kapat = { onay = null },
            kaydet = { y ->
                onay = null
                vm.kullaniciYerleskeAta(o.satir, y)
            },
        )
    }

    onay?.takeIf { it !is KullaniciOnayi.YerleskeAta }?.let { o ->
        val baslik: String
        val metin: String
        val dugme: String
        val ikon: Int
        val tehlike: Boolean
        when (o) {
            is KullaniciOnayi.Sifirla -> {
                val kisi = "${o.satir.meta?.ad} (${o.satir.meta?.kullanici})"
                if (o.satir.calisan) {
                    baslik = "Yeni davet verilsin mi?"
                    metin = "$kisi için yeni davet oluşturulur; 7 gün geçerlidir, bir kez kullanılır. " +
                        "Önceki davet ve kişinin telefonundaki hesap geçersiz olur; talepleri korunur."
                    dugme = "Davet oluştur"
                    ikon = R.drawable.ik_kare_kod
                } else {
                    baslik = "Şifre sıfırlansın mı?"
                    metin = "$kisi için geçici şifre oluşturulur; 7 gün geçerlidir. Kişinin cihazındaki oturum kapanır."
                    dugme = "Sıfırla"
                    ikon = R.drawable.ik_anahtar
                }
                tehlike = false
            }
            is KullaniciOnayi.Rol -> {
                baslik = "Rol değiştirilsin mi?"
                metin = "${o.satir.meta?.ad}: ${rolMetni(o.satir.meta?.rol)} → ${rolMetni(o.yeniRol)}" + when {
                    o.satir.calisan -> "\n\nKişinin oturumu kapanır, eski talepleri silinir; geçici şifreyle yeniden girer."
                    o.yeniRol == "calisan" -> "\n\nKişinin oturumu kapanır, gönderilmemiş kayıtları silinir; size gösterilecek davetle yeniden girer. " +
                        "Tam iptal için PC'den anahtar yenilenmeli."
                    else -> ""
                }
                dugme = "Değiştir"
                ikon = rolIkonu(o.yeniRol)
                tehlike = false
            }
            is KullaniciOnayi.Sil -> {
                baslik = "Kullanıcı silinsin mi?"
                metin = "${o.satir.meta?.ad ?: "Eski kayıt"} silinecek.\n\n" +
                    (if (o.satir.calisan) "Kişinin telefonundaki hesap kapanır, talepleri silinir. " else "Kişinin cihazındaki oturum kapanır. ") +
                    "Teknik bilgisi olan biri token'ı saklamış olabilir; tam iptal için PC'den token yenilenmeli."
                dugme = "Sil"
                ikon = R.drawable.ik_sil
                tehlike = true
            }
            is KullaniciOnayi.YerleskeAta -> {
                // Bu tür yukarıda ayrı pencerede gösterilir (takeIf ile buraya gelmez).
                baslik = ""
                metin = ""
                dugme = ""
                ikon = R.drawable.ik_yerleske
                tehlike = false
            }
        }
        FmDiyalog(
            baslik = baslik,
            onKapat = { onay = null },
            ikon = ikon,
            icerik = { DiyalogMetni(metin) },
            butonlar = {
                FmButon(
                    dugme,
                    onClick = {
                        onay = null
                        when (o) {
                            is KullaniciOnayi.Sifirla -> vm.kullaniciSifreSifirla(o.satir)
                            is KullaniciOnayi.Rol -> vm.kullaniciRolDegistir(o.satir, o.yeniRol)
                            is KullaniciOnayi.Sil -> vm.kullaniciSil(o.satir)
                            is KullaniciOnayi.YerleskeAta -> Unit
                        }
                    },
                    tur = if (tehlike) ButonTuru.TEHLIKE else ButonTuru.ANA,
                    ikon = ikon,
                )
                FmButon("Vazgeç", onClick = { onay = null }, tur = ButonTuru.IKINCIL)
            },
        )
    }

    bilgi?.let { m ->
        FmDiyalog(
            baslik = "Kullanıcılar",
            onKapat = { vm.kullaniciBilgiKapat() },
            ikon = R.drawable.ik_bilgi,
            icerik = { DiyalogMetni(m) },
            butonlar = { FmButon("Tamam", onClick = { vm.kullaniciBilgiKapat() }, ikon = R.drawable.ik_onay) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KullaniciKarti(
    satir: KullaniciSatiri,
    yerleske: YerleskeKurallari.Bilgi?,
    ben: Boolean,
    kisiselKurulu: Boolean,
    etkin: Boolean,
    sec: (KullaniciOnayi) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val m = satir.meta
    val cs = MaterialTheme.colorScheme
    FmKart(serit = if (satir.yonetici) cs.primary else null) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BasHarf(m?.ad ?: "?")
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Ad satırı: ad (+ "(siz)") ve sonunda 28 dp hat rozeti (V3 §11.4).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (m?.ad ?: "Eski kayıt (bilgi yok)") + if (ben) " (siz)" else "",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    yerleske?.yerleske?.let {
                        Spacer(Modifier.width(6.dp))
                        HatRozeti(it, boyut = 28.dp)
                    }
                }
                Text(
                    "Sicil ${m?.kullanici ?: "?"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
                // Çip satırı: rol · durum · kaynak
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RolCipi(m?.rol)
                    when (satir.durum) {
                        KullaniciDurumu.AKTIF -> DurumCipi("Aktif", CipTuru.BASARI, ikon = R.drawable.ik_onay)
                        KullaniciDurumu.ILK_GIRIS_BEKLENIYOR -> DurumCipi(
                            (if (satir.calisan) "Davet bekliyor · " else "İlk giriş bekleniyor · ") + "${satir.kayit.sonGecerlilik?.let { tarihSaatMetni(it) } ?: "?"}",
                            CipTuru.UYARI,
                            ikon = R.drawable.ik_kum_saati,
                        )
                        KullaniciDurumu.SURESI_DOLDU -> DurumCipi(
                            if (satir.calisan) "Davetin süresi doldu" else "Geçici şifrenin süresi doldu", CipTuru.HATA, ikon = R.drawable.ik_uyari,
                        )
                        KullaniciDurumu.DAVET_GEREKLI -> DurumCipi("Davet hazırlanamadı", CipTuru.HATA, ikon = R.drawable.ik_uyari)
                        KullaniciDurumu.KAPATILIYOR -> DurumCipi("Kapatma yarıda kaldı", CipTuru.HATA, ikon = R.drawable.ik_uyari)
                        KullaniciDurumu.BILINMIYOR -> DurumCipi("Durum okunamadı", CipTuru.UYARI, ikon = R.drawable.ik_uyari)
                    }
                    if (yerleske != null) KaynakCipi(yerleske.kaynak, m?.rol)
                }
            }
            Box {
                IkonButon(R.drawable.ik_menu, "İşlemler", { menu = true }, cerceveli = true, enabled = etkin)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (m != null && !ben) {
                        MenuOgesi(if (satir.calisan) R.drawable.ik_kare_kod else R.drawable.ik_anahtar, if (satir.calisan) "Yeni davet" else "Şifre sıfırla") {
                            menu = false
                            sec(KullaniciOnayi.Sifirla(satir))
                        }
                    }
                    if (m != null) {
                        MenuOgesi(R.drawable.ik_yerleske, "Yerleşke ata") {
                            menu = false
                            sec(KullaniciOnayi.YerleskeAta(satir))
                        }
                    }
                    if (m != null) {
                        for ((yeniRol, metin) in listOf("yonetici" to "Yönetici yap", "personel" to "Vardiya amiri yap", "calisan" to "Personel yap")) {
                            if (yeniRol == m.rol) continue
                            MenuOgesi(rolIkonu(yeniRol), metin, enabled = !ben && (yeniRol != "calisan" || kisiselKurulu)) {
                                menu = false
                                sec(KullaniciOnayi.Rol(satir, yeniRol))
                            }
                        }
                    }
                    MenuOgesi(R.drawable.ik_sil, "Sil", enabled = !ben, tehlike = true) {
                        menu = false
                        sec(KullaniciOnayi.Sil(satir))
                    }
                }
            }
        }
    }
}

/** Açılır menü öğesi: 56 dp, ikonlu; tehlike = kırmızı. */
@Composable
fun MenuOgesi(ikon: Int, metin: String, enabled: Boolean = true, tehlike: Boolean = false, onClick: () -> Unit) {
    val renk = if (tehlike) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(metin, style = MaterialTheme.typography.titleSmall, color = renk) },
        leadingIcon = { Icon(painterResource(ikon), contentDescription = null, tint = renk, modifier = Modifier.size(Olcu.Ikon)) },
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = Olcu.DokunmaEnAz),
    )
}

/**
 * Kullanıcı ekle — tam ekran (V3 §7-11): arama, sonuçlar, Sicil + Ad, Rol; altta Vazgeç / Ekle.
 * Ana pencerede çizilir. Dialog kullanılmaz: orada içerik pencereden uzun ölçülüyor, Ekle gezinme tuşlarının altında kalıyordu.
 */
@Composable
internal fun KullaniciEkleEkrani(
    personel: List<Personel>,
    kapat: () -> Unit,
    kisiselKurulu: Boolean = false,
    ekle: (String, String, String, String?) -> Unit,
) {
    var sorgu by remember { mutableStateOf("") }
    var sicil by remember { mutableStateOf("") }
    var ad by remember { mutableStateOf("") }
    var rol by remember { mutableStateOf("personel") }
    // "Otomatik" = meta'ya yazılmaz, personel listesinden hesaplanır; M2/M7 = atanmış.
    var yerleskeSecimi by remember { mutableStateOf("Otomatik") }
    val listeden = remember(personel, sicil) {
        if (sicil.isBlank()) null else YerleskeKurallari.kullaniciYerleskesi(null, sicil, personel).yerleske
    }
    val bulunan = remember(personel, sorgu) {
        if (sorgu.isBlank()) emptyList()
        else personel.filter { FmKurallari.personelEslesir(it, sorgu) }.take(20)
    }
    val gecerli = sicil.isNotBlank() && ad.isNotBlank() &&
        FmKripto.kullaniciAdiGecerli(FmKurallari.sicilNormal(sicil))

    val odak = LocalFocusManager.current
    val klavye = LocalSoftwareKeyboardController.current
    val kaydirma = rememberScrollState()
    val kapsam = rememberCoroutineScope()
    BackHandler(onBack = kapat)

    // Yatayda klavye açıkken sabit çubuklar yazılan alanı örter; üst çubuk gizlenir, düğmeler formun sonuna geçer.
    val alcak = klavyeAcik() && kullanilabilirYukseklik() < AlcakSinir
    val dugmeler: @Composable RowScope.() -> Unit = {
        FmButon("Vazgeç", onClick = kapat, tur = ButonTuru.IKINCIL, modifier = Modifier.weight(1f))
        FmButon(
            "Ekle",
            onClick = { ekle(sicil, ad.trim(), rol, yerleskeSecimi.takeIf { it != "Otomatik" }) },
            ikon = R.drawable.ik_ekle,
            enabled = gecerli,
            modifier = Modifier.weight(1f),
        )
    }

    Scaffold(
        topBar = {
            if (!alcak) UstCubuk("Kullanıcı ekle") {
                IkonButon(R.drawable.ik_kapat, "Kapat", kapat)
            }
        },
        bottomBar = {
            if (!alcak) AltEylemCubugu(dugmeler)
        },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .consumeWindowInsets(ic)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(kaydirma)
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FmAlan(
                etiket = "Personel listesinde ara",
                deger = sorgu,
                degisti = { sorgu = it },
                ikon = R.drawable.ik_ara,
                yerTutucu = "Ad veya sicil",
            )
            bulunan.forEach { p ->
                val secili = FmKurallari.sicilNormal(p.sicil) == FmKurallari.sicilNormal(sicil) && p.ad == ad
                FmKart(
                    serit = hatRengi(p.yerleske),
                    kenar = if (secili) MaterialTheme.colorScheme.primary else FmTema.ek.kartKenar,
                    kenarKalinlik = if (secili) 3.dp else 1.5.dp,
                    onClick = {
                        sicil = FmKurallari.sicilNormal(p.sicil)
                        ad = p.ad
                        // Sonuç listesi kapanır; dolan Sicil/Ad, Rol ve Yerleşke hemen görünür.
                        sorgu = ""
                        odak.clearFocus()
                        klavye?.hide()
                        kapsam.launch { kaydirma.scrollTo(0) }
                    },
                ) {
                    Row(
                        Modifier
                            .heightIn(min = Olcu.DokunmaEnAz)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.ad, style = MaterialTheme.typography.titleSmall)
                            Text("Sicil ${FmKurallari.sicilNormal(p.sicil)}", style = MaterialTheme.typography.bodyMedium)
                        }
                        HatRozeti(p.yerleske, boyut = 30.dp)
                        if (secili) {
                            Spacer(Modifier.width(8.dp))
                            Icon(painterResource(R.drawable.ik_onay), contentDescription = "seçili", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FmAlan(
                    etiket = "Sicil no",
                    deger = sicil,
                    degisti = { sicil = it.trim() },
                    modifier = Modifier.weight(1f),
                )
                FmAlan(
                    etiket = "Ad soyad",
                    deger = ad,
                    degisti = { ad = it },
                    modifier = Modifier.weight(1.6f),
                )
            }
            Column {
                AlanEtiketi("Rol")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    YerleskeSecenegi("Vardiya amiri", "FM girer, kendi hattını görür", null, rol == "personel") { rol = "personel" }
                    YerleskeSecenegi(
                        "Personel",
                        if (kisiselKurulu) "Yalnız kendi mesailerini görür" else "Kişisel depo kurulmadı; önce PC'den kurulum yapılmalı",
                        null, rol == "calisan", enabled = kisiselKurulu,
                    ) { rol = "calisan" }
                    YerleskeSecenegi("Yönetici", "Tüm kayıtlar, raporlar ve kullanıcılar", null, rol == "yonetici") { rol = "yonetici" }
                }
            }
            Column {
                AlanEtiketi("Yerleşke")
                BolumluSecici(
                    secenekler = listOf("Otomatik", "M2", "M7"),
                    secili = yerleskeSecimi,
                    onSec = { yerleskeSecimi = it },
                    etiket = { it },
                    rozet = { if (it == "Otomatik") null else it },
                    agirlik = { if (it == "Otomatik") 1.8f else 1f },
                )
                Text(
                    if (yerleskeSecimi == "Otomatik") {
                        "Otomatik: personel listesinden " + (listeden?.let { "($it)" } ?: "— listede yok, yerleşke tanımsız olur")
                    } else {
                        "Atanmış: $yerleskeSecimi (listeden bağımsız)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Bant(
                if (rol == "calisan") {
                    "Kullanıcı adı sicil numarasıdır. Ekleyince kişiye özel davet gösterilir; 7 gün geçerlidir, bir kez kullanılır. " +
                        "Kişi daveti kendi telefonunda açıp şifresini belirler."
                } else {
                    "Kullanıcı adı sicil numarasıdır. Geçici şifre ekleme sonrası gösterilir ve 7 gün geçerlidir; " +
                        "kişi ilk girişte kendi şifresini belirler."
                },
                tur = BantTuru.BILGI,
            )
            if (alcak) Row(horizontalArrangement = Arrangement.spacedBy(Olcu.Bosluk2), content = dugmeler)
        }
    }
}

/** Kaynak çipi (V3 §11.4): listeden nötr; atanmış AnaKap; tanımsız personelde uyarı, yöneticide nötr. */
@Composable
private fun KaynakCipi(kaynak: YerleskeKurallari.Kaynak, rol: String?) {
    when (kaynak) {
        YerleskeKurallari.Kaynak.LISTEDEN -> DurumCipi("listeden", CipTuru.NOTR, ikon = R.drawable.ik_liste)
        YerleskeKurallari.Kaynak.ATANMIS -> DurumCipi("atanmış", CipTuru.ANA_KAP, ikon = R.drawable.ik_duzenle)
        YerleskeKurallari.Kaynak.TANIMSIZ ->
            if (rol == "yonetici") {
                DurumCipi("yerleşke tanımsız", CipTuru.NOTR, ikon = R.drawable.ik_yerleske)
            } else {
                DurumCipi("yerleşke tanımsız", CipTuru.UYARI, ikon = R.drawable.ik_uyari)
            }
    }
}

/**
 * Yerleşke ata (V3 §11.4): seçenek yalnız işaretler; Kaydet (ana) / Vazgeç (ikincil) altta.
 * Mevcut seçim ✓ ve 3 dp grafit kenarla gösterilir. "Otomatik" altında listedeki değer yazar.
 */
@Composable
internal fun YerleskeAtaDiyalogu(
    satir: KullaniciSatiri,
    listeden: String?,
    kapat: () -> Unit,
    kaydet: (String?) -> Unit,
) {
    val mevcut = YerleskeKurallari.normal(satir.meta?.yerleske)
    var secim by remember { mutableStateOf(mevcut ?: OTOMATIK) }
    FmDiyalog(
        baslik = "Yerleşke ata",
        onKapat = kapat,
        ikon = R.drawable.ik_yerleske,
        altBaslik = satir.meta?.let { "${it.ad} (${it.kullanici})" },
        icerik = {
            YerleskeSecenegi(
                metin = "Otomatik (listeden)",
                alt = if (listeden != null) "listede: $listeden" else "listede yok",
                rozet = null,
                secili = secim == OTOMATIK,
            ) { secim = OTOMATIK }
            for (y in YerleskeKurallari.YERLESKELER) {
                YerleskeSecenegi(metin = y, alt = null, rozet = y, secili = secim == y) { secim = y }
            }
        },
        butonlar = {
            FmButon(
                "Kaydet",
                onClick = { kaydet(secim.takeIf { it != OTOMATIK }) },
                ikon = R.drawable.ik_onay,
                enabled = secim != (mevcut ?: OTOMATIK),
            )
            FmButon("Vazgeç", onClick = kapat, tur = ButonTuru.IKINCIL)
        },
    )
}

private const val OTOMATIK = "Otomatik"

/** Yerleşke / rol seçeneği: 64 dp, tam genişlik; seçili olan ✓ ve 3 dp grafit kenar. */
@Composable
private fun YerleskeSecenegi(metin: String, alt: String?, rozet: String?, secili: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.6f)
            .heightIn(min = Olcu.ButonYukseklik),
        shape = Kose.Kart,
        color = cs.surface,
        border = if (secili) BorderStroke(3.dp, cs.primary) else BorderStroke(1.5.dp, FmTema.ek.kartKenar),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (rozet != null) {
                HatRozeti(rozet, boyut = 32.dp)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(metin, style = MaterialTheme.typography.titleSmall)
                if (alt != null) Text(alt, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            if (secili) Icon(painterResource(R.drawable.ik_onay), contentDescription = "seçili", tint = cs.primary)
        }
    }
}
