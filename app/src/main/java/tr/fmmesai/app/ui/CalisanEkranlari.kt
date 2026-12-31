package tr.fmmesai.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.bilesen.AlanEtiketi
import tr.fmmesai.app.ui.bilesen.AltEylemCubugu
import tr.fmmesai.app.ui.bilesen.Bant
import tr.fmmesai.app.ui.bilesen.BantTuru
import tr.fmmesai.app.ui.bilesen.BolumBasligi
import tr.fmmesai.app.ui.bilesen.ButonTuru
import tr.fmmesai.app.ui.bilesen.CipTuru
import tr.fmmesai.app.ui.bilesen.DiyalogMetni
import tr.fmmesai.app.ui.bilesen.DurumCipi
import tr.fmmesai.app.ui.bilesen.FmAlan
import tr.fmmesai.app.ui.bilesen.FmButon
import tr.fmmesai.app.ui.bilesen.FmDiyalog
import tr.fmmesai.app.ui.bilesen.FmKart
import tr.fmmesai.app.ui.bilesen.IkonButon
import tr.fmmesai.app.ui.bilesen.OzetKutusu
import tr.fmmesai.app.ui.bilesen.SecimKutusu
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.RakamStili
import tr.fmmesai.app.ui.tema.TrYerel
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.KisiselKayit
import tr.fmmesai.app.veri.KisiselKurallari
import tr.fmmesai.app.veri.Oturum
import tr.fmmesai.app.veri.Sorumlu
import tr.fmmesai.app.veri.SurumBilgisi
import tr.fmmesai.app.veri.Talep
import tr.fmmesai.app.veri.TalepKurallari
import tr.fmmesai.app.veri.YilDosyasi
import tr.fmmesai.app.veri.YillikRaporHesabi
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** Yalnız kendini gören personelin ekranları (TASARIM §12.7). FM girişi, personel listesi, rapor ve CSV yoktur. */
@Composable
fun CalisanNavigasyon(vm: AnaViewModel, oturum: Oturum) {
    val nav = rememberNavController()
    val yillar by vm.benimYillar.collectAsState()
    val taleplerim by vm.taleplerim.collectAsState()
    val profil by vm.benimProfil.collectAsState()
    val isleniyor by vm.talepIsleniyor.collectAsState()
    val hata by vm.talepHatasi.collectAsState()
    val guncelleme by vm.guncelleme.collectAsState()
    val context = LocalContext.current
    val geri: () -> Unit = { nav.popBackStack() }
    // Formdaki kayıt yalnız bellekte: uygulama yeniden açılırsa ana ekrana dönülür.
    var secilen by remember { mutableStateOf<KisiselKayit?>(null) }

    NavHost(navController = nav, startDestination = "ana") {
        composable("ana") {
            CalisanAnaIcerik(
                ad = oturum.ad,
                bugun = TalepKurallari.bugun(),
                yillar = yillar,
                taleplerim = taleplerim.veri,
                guncelleme = guncelleme,
                indir = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(vm.indirmeLinki))) },
                yenile = { vm.calisanYenile() },
                duzelt = { k ->
                    secilen = k
                    vm.talepHatasiTemizle()
                    nav.navigate("duzeltme")
                },
                hatirlat = {
                    vm.talepHatasiTemizle()
                    nav.navigate("hatirlatma")
                },
                yillikaGit = { nav.navigate("yillik") },
                talepleremeGit = { nav.navigate("taleplerim") },
                ayarlaraGit = { nav.navigate("ayarlar") },
            )
        }
        composable("duzeltme") {
            val k = secilen
            if (k == null) LaunchedEffect(Unit) { geri() }
            else TalepFormu(k, emptyList(), TalepKurallari.bugun(), isleniyor, hata, geri) { t ->
                vm.talepGonder(t) { nav.popBackStack("ana", inclusive = false) }
            }
        }
        composable("hatirlatma") {
            TalepFormu(
                null, profil.veri?.sorumlular.orEmpty(), TalepKurallari.bugun(), isleniyor, hata, geri,
                listem = yillar.veri.values.flatMap { it.kayitlar },
            ) { t ->
                vm.talepGonder(t) { nav.popBackStack("ana", inclusive = false) }
            }
        }
        composable("yillik") { CalisanYillikIcerik(yillar, TalepKurallari.bugun(), geri) { vm.calisanYenile() } }
        composable("taleplerim") {
            TaleplerimIcerik(taleplerim, isleniyor, geri, yenile = { vm.calisanYenile() }, geriCek = { vm.talepGeriCek(it) })
        }
        composable("ayarlar") { AyarlarEkrani(vm, oturum, geri) { nav.navigate("sifre") } }
        composable("sifre") { SifreDegistirEkrani(vm, oturum.kullanici, geri) }
    }
}

@Composable
internal fun CalisanAnaIcerik(
    ad: String,
    bugun: LocalDate,
    yillar: Yukleme<Map<Int, YilDosyasi>>,
    taleplerim: List<Talep>,
    guncelleme: SurumBilgisi?,
    indir: () -> Unit,
    yenile: () -> Unit,
    duzelt: (KisiselKayit) -> Unit,
    hatirlat: () -> Unit,
    yillikaGit: () -> Unit,
    talepleremeGit: () -> Unit,
    ayarlaraGit: () -> Unit,
) {
    val ay = YearMonth.from(bugun)
    val dosya = yillar.veri[bugun.year]
    val kayitlar = dosya?.kayitlar.orEmpty().filter { FmKurallari.ay(it.tarih) == ay.toString() }.sortedByDescending { it.tarih + it.baslangic }
    val acikTalepler = taleplerim.filter { it.acik }
    Scaffold(
        topBar = {
            UstCubuk("FM Mesai") {
                IkonButon(R.drawable.ik_yenile, "Yenile", yenile)
                IkonButon(R.drawable.ik_ayarlar, "Ayarlar", ayarlaraGit)
            }
        },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
        ) {
            if (yillar.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            LazyColumn(
                contentPadding = PaddingValues(Olcu.EkranKenar),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item { Text(ad, style = MaterialTheme.typography.headlineSmall) }
                guncelleme?.let { s ->
                    item {
                        Bant("Yeni sürüm var (${s.etiket}).", ikon = R.drawable.ik_indir, eylemMetni = "İndir", eylem = indir)
                    }
                }
                yillar.hata?.let { item { Bant(it + if (dosya != null) " – son indirilen liste gösteriliyor." else "", tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi) } }
                item { BolumBasligi("Bu ay · ${ayMetni(ay)}") }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OzetKutusu(kayitlar.size.toString(), "FM sayısı", Modifier.weight(1f))
                        OzetKutusu(YillikRaporHesabi.saatKisa(kayitlar.sumOf { it.sureDk }), "toplam saat", Modifier.weight(1f), koyu = true)
                    }
                }
                if (dosya == null && !yillar.yukleniyor && yillar.hata == null) {
                    item {
                        Bant("Listeniz henüz hazırlanmadı. Bir vardiya amiri veya yönetici uygulamayı açınca görünür.", tur = BantTuru.BILGI)
                    }
                } else if (kayitlar.isEmpty() && dosya != null) {
                    item { Text("Bu ay adınıza girilmiş FM yok.", style = MaterialTheme.typography.bodyLarge) }
                }
                items(kayitlar, key = { it.id }) { k ->
                    val acik = acikTalepler.any { it.kayitId == k.id }
                    KisiselKayitKarti(k) {
                        when {
                            acik -> DurumCipi("Düzeltme talebiniz bekliyor", CipTuru.UYARI, ikon = R.drawable.ik_kum_saati)
                            TalepKurallari.ayHatasi(k.tarih, bugun) == null -> FmButon("Saat düzeltme iste", onClick = { duzelt(k) }, tur = ButonTuru.IKINCIL)
                        }
                    }
                }
                item { FmButon("Mesaim listede yok", onClick = hatirlat, ikon = R.drawable.ik_ekle) }
                dosya?.guncelleme?.takeIf { it.isNotEmpty() }?.let {
                    item {
                        Text(
                            "Listede son değişiklik: ${tarihSaatMetni(it)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    MenuIzgarasi(
                        listOf(
                            Triple(R.drawable.ik_rapor, "Yıllık", yillikaGit),
                            Triple(R.drawable.ik_liste, if (acikTalepler.isEmpty()) "Taleplerim" else "Taleplerim (${acikTalepler.size} bekliyor)", talepleremeGit),
                        )
                    )
                }
            }
        }
    }
}

@Composable
internal fun KisiselKayitKarti(k: KisiselKayit, eylem: @Composable () -> Unit) {
    FmKart {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tarihMetni(k.tarih), style = MaterialTheme.typography.titleSmall.merge(RakamStili), modifier = Modifier.weight(1f))
                Text(FmKurallari.sureMetni(k.sureDk), style = MaterialTheme.typography.titleSmall.merge(RakamStili))
            }
            Text(saatAraligi(k.baslangic, k.bitis), style = MaterialTheme.typography.titleMedium.merge(RakamStili))
            Text(k.telafiTuru.uppercase(TrYerel), style = MaterialTheme.typography.labelMedium)
            Text(k.aciklama, style = MaterialTheme.typography.bodyMedium)
            Text("Giren: ${k.girenAd}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            eylem()
        }
    }
}

/** Saat düzeltme (kayit dolu) veya "mesaim listede yok" hatırlatması (kayit = null). */
@Composable
internal fun TalepFormu(
    kayit: KisiselKayit?,
    sorumlular: List<Sorumlu>,
    bugun: LocalDate,
    isleniyor: Boolean,
    gonderimHatasi: String?,
    geri: () -> Unit,
    listem: List<KisiselKayit> = emptyList(),
    gonder: (Talep) -> Unit,
) {
    var tarihGun by rememberSaveable { mutableStateOf((kayit?.let { LocalDate.parse(it.tarih) } ?: bugun).toEpochDay()) }
    var baslangic by rememberSaveable { mutableStateOf(kayit?.baslangic ?: "") }
    var bitis by rememberSaveable { mutableStateOf(kayit?.bitis ?: "") }
    var aciklama by rememberSaveable { mutableStateOf("") }
    var sorumluId by rememberSaveable { mutableStateOf(sorumlular.singleOrNull()?.id ?: "") }
    var hata by rememberSaveable { mutableStateOf<String?>(null) }
    var pencere by remember { mutableStateOf("") }
    val tarih = LocalDate.ofEpochDay(tarihGun)
    val sorumlu = sorumlular.firstOrNull { it.id == sorumluId }

    fun gonderimeHazirla() {
        val t = Talep(
            id = kayit?.let { TalepKurallari.duzeltmeKimligi(it.id) } ?: ("h-" + UUID.randomUUID()),
            tur = if (kayit != null) TalepKurallari.DUZELTME else TalepKurallari.HATIRLATMA,
            kayitId = kayit?.id,
            tarih = tarih.toString(),
            baslangic = baslangic,
            bitis = bitis,
            aciklama = aciklama.trim(),
            sorumluId = sorumlu?.id,
            sorumluAd = sorumlu?.ad,
            olusturma = FmKurallari.simdi(),
        )
        hata = TalepKurallari.gonderimHatasi(t, kayit, emptyList(), sorumlular, bugun, listem)
        if (hata == null) gonder(t)
    }

    Scaffold(
        topBar = { UstCubuk(if (kayit != null) "Saat düzeltme iste" else "Mesaim listede yok", geri = geri) },
        bottomBar = {
            AltEylemCubugu {
                FmButon("Gönder", onClick = { gonderimeHazirla() }, ikon = R.drawable.ik_gonder, isleniyor = isleniyor, modifier = Modifier.weight(1f))
            }
        },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .consumeWindowInsets(ic)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (kayit != null) {
                Bant("${tarihMetni(kayit.tarih)} · girilen saat ${saatAraligi(kayit.baslangic, kayit.bitis)}. Talep, kaydı giren kişiye (${kayit.girenAd}) gider.")
            } else {
                SecimKutusu("Mesainin başladığı gün", tarihMetni(tarih), R.drawable.ik_takvim, enabled = !isleniyor) { pencere = "tarih" }
            }
            Column {
                AlanEtiketi(if (kayit != null) "Doğru saatler" else "Mesai saatleri")
                SeferCizelgesi(baslangic, bitis, !isleniyor, { pencere = "bas" }, { pencere = "bit" })
            }
            if (kayit == null) {
                if (sorumlular.isEmpty()) {
                    Bant("Hatırlatma gönderilebilecek kişi listesi alınamadı. İnternet varken yenileyin.", tur = BantTuru.UYARI)
                } else {
                    SecimKutusu("Kime gönderilsin?", sorumlu?.ad ?: "Seçin", R.drawable.ik_kullanici, enabled = !isleniyor) { pencere = "kisi" }
                }
            }
            FmAlan(
                etiket = if (kayit != null) "Açıklama (zorunlu)" else "Not (zorunlu)",
                deger = aciklama,
                degisti = { aciklama = it.take(300) },
                enabled = !isleniyor,
                tekSatir = false,
                minSatir = 2,
                klavye = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            (hata ?: gonderimHatasi)?.let { Bant(it, tur = BantTuru.HATA) }
            Bant("Yalnız içinde bulunulan ay için talep gönderilir. Kayıt kendiliğinden değişmez; sonucu Taleplerim ekranında görürsünüz.")
        }
    }

    when (pencere) {
        "tarih" -> TarihSecici(tarih, kapat = { pencere = "" }) { tarihGun = it.toEpochDay() }
        "bas" -> SaatSecici("Başlangıç saati", baslangic.ifEmpty { null }, kapat = { pencere = "" }) { baslangic = it }
        "bit" -> SaatSecici("Bitiş saati", bitis.ifEmpty { null }, kapat = { pencere = "" }) { bitis = it }
        "kisi" -> FmDiyalog(
            baslik = "Kime gönderilsin?",
            onKapat = { pencere = "" },
            ikon = R.drawable.ik_kullanici,
            icerik = {
                sorumlular.forEach { s ->
                    TurSatiri(s.ad + if (s.rol == "yonetici") " · Yönetici" else " · Vardiya amiri", s.id == sorumluId) {
                        sorumluId = s.id
                        pencere = ""
                    }
                }
            },
            butonlar = { FmButon("Kapat", onClick = { pencere = "" }, tur = ButonTuru.IKINCIL) },
        )
    }
}

/** Yıllık: yalnız kişinin kendi ayları; ortalama veya başkasıyla kıyas yoktur. */
@Composable
internal fun CalisanYillikIcerik(yillar: Yukleme<Map<Int, YilDosyasi>>, bugun: LocalDate, geri: () -> Unit, yenile: () -> Unit) {
    var yil by rememberSaveable { mutableIntStateOf(bugun.year) }
    val dosya = yillar.veri[yil]
    val aylar = KisiselKurallari.aylikDagilim(dosya?.kayitlar.orEmpty())
    Scaffold(
        topBar = { UstCubuk("Yıllık", geri = geri) { IkonButon(R.drawable.ik_yenile, "Yenile", yenile) } },
    ) { ic ->
        Column(
            Modifier
                .padding(ic)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Olcu.EkranKenar),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (yillar.yukleniyor) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            DonemSecici(
                metin = yil.toString(),
                onceki = { if (yil > bugun.year - 1) yil-- },
                sonraki = { yil++ },
                sonrakiEtkin = yil < bugun.year,
                oncekiAciklama = "Önceki yıl",
                sonrakiAciklama = "Sonraki yıl",
            )
            yillar.hata?.let { Bant(it, tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi) }
            if (dosya == null) {
                if (!yillar.yukleniyor) Text("Bu yıl için liste yok.", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OzetKutusu(aylar.sumOf { it.first }.toString(), "FM sayısı", Modifier.weight(1f))
                OzetKutusu(YillikRaporHesabi.saatKisa(aylar.sumOf { it.second }), "toplam saat", Modifier.weight(1f), koyu = true)
            }
            FmKart {
                Column(Modifier.padding(12.dp)) { AylikDagilim(aylar.map { it.second }, yil, aylar.map { it.first }) }
            }
            aylar.forEachIndexed { i, (adet, dk) ->
                if (adet > 0) FmKart {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(ayMetni(YearMonth.of(yil, i + 1)), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("$adet kez · ${YillikRaporHesabi.saatKisa(dk)} saat", style = MaterialTheme.typography.bodyLarge.merge(RakamStili))
                    }
                }
            }
        }
    }
}

@Composable
internal fun TaleplerimIcerik(durum: Yukleme<List<Talep>>, isleniyor: Boolean, geri: () -> Unit, yenile: () -> Unit, geriCek: (Talep) -> Unit) {
    var sorulan by remember { mutableStateOf<Talep?>(null) }
    Scaffold(
        topBar = { UstCubuk("Taleplerim", geri = geri) { IkonButon(R.drawable.ik_yenile, "Yenile", yenile) } },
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
                durum.hata?.let { item { Bant(it, tur = BantTuru.UYARI, ikon = R.drawable.ik_cevrimdisi) } }
                if (durum.veri.isEmpty() && !durum.yukleniyor && durum.hata == null) {
                    item { Text("Son üç ayda talebiniz yok.", style = MaterialTheme.typography.bodyLarge) }
                }
                items(durum.veri, key = { it.id + "|" + it.olusturma + "|" + it.durum }) { t ->
                    TalepKarti(t) {
                        if (t.acik) FmButon("Geri çek", onClick = { sorulan = t }, tur = ButonTuru.IKINCIL, enabled = !isleniyor)
                    }
                }
            }
        }
    }
    sorulan?.let { t ->
        FmDiyalog(
            baslik = "Talep geri çekilsin mi?",
            onKapat = { sorulan = null },
            ikon = R.drawable.ik_geri,
            icerik = { DiyalogMetni("${tarihMetni(t.tarih)} ${saatAraligi(t.baslangic, t.bitis)}") },
            butonlar = {
                FmButon("Geri çek", onClick = {
                    sorulan = null
                    geriCek(t)
                })
                FmButon("Vazgeç", onClick = { sorulan = null }, tur = ButonTuru.IKINCIL)
            },
        )
    }
}
