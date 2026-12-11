package tr.fmmesai.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.veri.AyarKurallari.KullaniciDurumu
import tr.fmmesai.app.veri.AyarKurallari.KullaniciSatiri
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.Oturum

private sealed interface KullaniciOnayi {
    data class Sifirla(val satir: KullaniciSatiri) : KullaniciOnayi
    data class Rol(val satir: KullaniciSatiri, val yeniRol: String) : KullaniciOnayi
    data class Sil(val satir: KullaniciSatiri) : KullaniciOnayi
}

private fun rolMetni(rol: String?) = when (rol) {
    "yonetici" -> "Yönetici"
    "personel" -> "Personel"
    null -> "?"
    else -> rol.toString()
}

/** Yönetici "Kullanıcılar" ekranı (TASARIM §3.4). */
@Composable
fun KullanicilarEkrani(vm: AnaViewModel, oturum: Oturum, geri: () -> Unit) {
    val durum by vm.kullanicilar.collectAsState()
    val isleniyor by vm.kullaniciIsleniyor.collectAsState()
    val bilgi by vm.kullaniciBilgi.collectAsState()
    var ekleAcik by remember { mutableStateOf(false) }
    var onay by remember { mutableStateOf<KullaniciOnayi?>(null) }

    if (!oturum.yonetici) {
        LaunchedEffect(Unit) { geri() }
        return
    }
    LaunchedEffect(Unit) { vm.kullanicilarYukle() }

    Scaffold(
        topBar = {
            UstCubuk("Kullanıcılar", geri = geri) {
                IconButton(onClick = { vm.kullanicilarYukle() }) { Icon(Icons.Filled.Refresh, contentDescription = "Yenile") }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (!isleniyor) ekleAcik = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Kullanıcı ekle") },
            )
        },
    ) { ic ->
        Column(Modifier.padding(ic).fillMaxSize()) {
            if (durum.yukleniyor || isleniyor) LinearProgressIndicator(Modifier.fillMaxWidth())
            durum.hata?.let { BilgiKarti(it, uyari = true, modifier = Modifier.padding(12.dp)) }
            Text(
                "${durum.veri.size} kullanıcı · ${durum.veri.count { it.yonetici }} yönetici",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(durum.veri, key = { it.kayit.h }) { s ->
                    KullaniciKarti(
                        satir = s,
                        ben = s.kayit.h.equals(oturum.h, ignoreCase = true),
                        etkin = !isleniyor,
                        sec = { onay = it },
                    )
                }
            }
        }
    }

    if (ekleAcik) {
        KullaniciEkleDiyalogu(vm, kapat = { ekleAcik = false }) { sicil, ad, rol ->
            ekleAcik = false
            vm.kullaniciEkle(sicil, ad, rol)
        }
    }

    onay?.let { o ->
        val (baslik, metin, dugme) = when (o) {
            is KullaniciOnayi.Sifirla -> Triple(
                "Şifre sıfırlansın mı?",
                "${o.satir.meta?.ad} (${o.satir.meta?.kullanici}) için geçici şifre (sicil no) oluşturulur; 7 gün geçerlidir. " +
                    "Kişinin cihazındaki oturum kapanır.",
                "Sıfırla",
            )
            is KullaniciOnayi.Rol -> Triple(
                "Rol değiştirilsin mi?",
                "${o.satir.meta?.ad}: ${rolMetni(o.satir.meta?.rol)} → ${rolMetni(o.yeniRol)}",
                "Değiştir",
            )
            is KullaniciOnayi.Sil -> Triple(
                "Kullanıcı silinsin mi?",
                "${o.satir.meta?.ad ?: "Eski kayıt"} silinecek.\n\n" +
                    "Kişinin cihazındaki oturum kapanır. Teknik bilgisi olan biri token'ı saklamış olabilir; " +
                    "tam iptal için PC'den token yenilenmeli.",
                "Sil",
            )
        }
        AlertDialog(
            onDismissRequest = { onay = null },
            title = { Text(baslik) },
            text = { Text(metin) },
            confirmButton = {
                TextButton(onClick = {
                    onay = null
                    when (o) {
                        is KullaniciOnayi.Sifirla -> vm.kullaniciSifreSifirla(o.satir)
                        is KullaniciOnayi.Rol -> vm.kullaniciRolDegistir(o.satir, o.yeniRol)
                        is KullaniciOnayi.Sil -> vm.kullaniciSil(o.satir)
                    }
                }) { Text(dugme) }
            },
            dismissButton = { TextButton(onClick = { onay = null }) { Text("Vazgeç") } },
        )
    }

    bilgi?.let { m ->
        AlertDialog(
            onDismissRequest = { vm.kullaniciBilgiKapat() },
            title = { Text("Kullanıcılar") },
            text = { Text(m) },
            confirmButton = { TextButton(onClick = { vm.kullaniciBilgiKapat() }) { Text("Tamam") } },
        )
    }
}

@Composable
private fun KullaniciKarti(satir: KullaniciSatiri, ben: Boolean, etkin: Boolean, sec: (KullaniciOnayi) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val m = satir.meta
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    (m?.ad ?: "Eski kayıt (bilgi yok)") + if (ben) " (siz)" else "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Sicil: ${m?.kullanici ?: "?"} · ${rolMetni(m?.rol)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                val durumMetni = when (satir.durum) {
                    KullaniciDurumu.AKTIF -> "Aktif"
                    KullaniciDurumu.ILK_GIRIS_BEKLENIYOR ->
                        "İlk giriş bekleniyor (son: ${satir.kayit.sonGecerlilik?.let { tarihSaatMetni(it) } ?: "?"})"
                    KullaniciDurumu.SURESI_DOLDU -> "Geçici şifrenin süresi doldu"
                }
                Text(
                    durumMetni,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (satir.durum == KullaniciDurumu.SURESI_DOLDU) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }, enabled = etkin) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "İşlemler")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (m != null && !ben) {
                        DropdownMenuItem(text = { Text("Şifre sıfırla") }, onClick = {
                            menu = false
                            sec(KullaniciOnayi.Sifirla(satir))
                        })
                    }
                    if (m != null) {
                        val yeniRol = if (m.rol == "yonetici") "personel" else "yonetici"
                        DropdownMenuItem(
                            text = { Text(if (yeniRol == "yonetici") "Yönetici yap" else "Personel yap") },
                            enabled = !(ben && yeniRol != "yonetici"),
                            onClick = {
                                menu = false
                                sec(KullaniciOnayi.Rol(satir, yeniRol))
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Sil") },
                        enabled = !ben,
                        onClick = {
                            menu = false
                            sec(KullaniciOnayi.Sil(satir))
                        },
                    )
                }
            }
        }
    }
}

/** Ekle: personel listesinden seç ya da sicil + ad elle; rol seç. */
@Composable
private fun KullaniciEkleDiyalogu(vm: AnaViewModel, kapat: () -> Unit, ekle: (String, String, String) -> Unit) {
    val personel by vm.personel.collectAsState()
    var sorgu by remember { mutableStateOf("") }
    var sicil by remember { mutableStateOf("") }
    var ad by remember { mutableStateOf("") }
    var rol by remember { mutableStateOf("personel") }
    val bulunan = remember(personel.veri, sorgu) {
        if (sorgu.isBlank()) emptyList()
        else personel.veri.filter { FmKurallari.personelEslesir(it, sorgu) }.take(20)
    }
    val gecerli = sicil.isNotBlank() && ad.isNotBlank() &&
        FmKripto.kullaniciAdiGecerli(FmKurallari.sicilNormal(sicil))

    AlertDialog(
        onDismissRequest = kapat,
        title = { Text("Kullanıcı ekle") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = sorgu,
                    onValueChange = { sorgu = it },
                    label = { Text("Personel listesinde ara") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                bulunan.forEach { p ->
                    Text(
                        "${p.ad} · ${FmKurallari.sicilNormal(p.sicil)} · ${p.yerleske}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                sicil = FmKurallari.sicilNormal(p.sicil)
                                ad = p.ad
                                sorgu = ""
                            }
                            .padding(vertical = 8.dp),
                    )
                }
                if (bulunan.isNotEmpty()) HorizontalDivider()
                OutlinedTextField(
                    value = sicil,
                    onValueChange = { sicil = it.trim() },
                    label = { Text("Sicil no (kullanıcı adı)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ad,
                    onValueChange = { ad = it },
                    label = { Text("Ad soyad") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = rol == "personel", onClick = { rol = "personel" }, label = { Text("Personel") })
                    FilterChip(selected = rol == "yonetici", onClick = { rol = "yonetici" }, label = { Text("Yönetici") })
                }
                Text(
                    "Geçici şifre sicil numarasıdır ve 7 gün geçerlidir. Kişi ilk girişte kendi şifresini belirler.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { ekle(sicil, ad.trim(), rol) }, enabled = gecerli) { Text("Ekle") }
        },
        dismissButton = { TextButton(onClick = kapat) { Text("Vazgeç") } },
    )
}
