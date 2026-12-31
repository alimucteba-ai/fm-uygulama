package tr.fmmesai.app.ui.bilesen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose
import tr.fmmesai.app.ui.tema.Olcu
import tr.fmmesai.app.ui.tema.TrYerel

/** Sol şeridi çizen değiştirici (Yön B kartları ve bantları). */
fun Modifier.solSerit(renk: Color?, genislik: Dp = Olcu.Serit): Modifier =
    if (renk == null) this else drawBehind { drawRect(renk, size = Size(genislik.toPx(), size.height)) }

/** Kart: beyaz zemin, 1,5 dp kenar, isteğe bağlı 6 dp sol şerit (hat veya durum rengi), gölgesiz. */
@Composable
fun FmKart(
    modifier: Modifier = Modifier,
    serit: Color? = null,
    onClick: (() -> Unit)? = null,
    kenar: Color = FmTema.ek.kartKenar,
    kenarKalinlik: Dp = 1.5.dp,
    zemin: Color = MaterialTheme.colorScheme.surface,
    icerik: @Composable ColumnScope.() -> Unit,
) {
    val ic: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .solSerit(serit)
                .padding(start = if (serit != null) Olcu.Serit else 0.dp),
            content = icerik,
        )
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = Kose.Kart,
            color = zemin,
            border = BorderStroke(kenarKalinlik, kenar),
            content = ic,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = Kose.Kart,
            color = zemin,
            border = BorderStroke(kenarKalinlik, kenar),
            content = ic,
        )
    }
}

enum class BantTuru { BILGI, UYARI, HATA, BASARI }

/**
 * Bant (v2 BilgiKarti): bilgi / uyarı / hata / başarı; 6 dp sol şerit, solda ikon, bodyMedium.
 * Eylem butonu sağda, en az 48 dp, koyu dolu. Durum yalnız renkle anlatılmaz (ikon + metin).
 */
@Composable
fun Bant(
    metin: String,
    modifier: Modifier = Modifier,
    tur: BantTuru = BantTuru.BILGI,
    @DrawableRes ikon: Int? = null,
    eylemMetni: String? = null,
    eylemEtkin: Boolean = true,
    eylem: (() -> Unit)? = null,
    sag: (@Composable () -> Unit)? = null,
    buyukMetin: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    val (zemin, yazi, serit) = when (tur) {
        BantTuru.BILGI -> Triple(cs.primaryContainer, cs.onPrimaryContainer, cs.primary)
        BantTuru.UYARI -> Triple(ek.uyariKap, ek.uyariKapUst, ek.uyariSerit)
        BantTuru.HATA -> Triple(cs.errorContainer, cs.onErrorContainer, cs.error)
        BantTuru.BASARI -> Triple(ek.basariKap, ek.basariKapUst, ek.basari)
    }
    val varsayilanIkon = when (tur) {
        BantTuru.BILGI -> R.drawable.ik_bilgi
        BantTuru.UYARI -> R.drawable.ik_uyari
        BantTuru.HATA -> R.drawable.ik_hata
        BantTuru.BASARI -> R.drawable.ik_onay
    }
    Surface(modifier = modifier.fillMaxWidth(), shape = Kose.Kart, color = zemin, contentColor = yazi) {
        Row(
            modifier = Modifier
                .solSerit(serit)
                .padding(start = Olcu.Serit + 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(ikon ?: varsayilanIkon), contentDescription = null, tint = yazi, modifier = Modifier.size(Olcu.Ikon))
            Spacer(Modifier.width(12.dp))
            Text(
                metin,
                style = if (buyukMetin) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                color = yazi,
                modifier = Modifier.weight(1f),
            )
            if (eylem != null && eylemMetni != null) {
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = eylem,
                    enabled = eylemEtkin,
                    shape = Kose.Buton,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                ) {
                    Text(eylemMetni, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (sag != null) {
                Spacer(Modifier.width(8.dp))
                sag()
            }
        }
    }
}

enum class CipTuru { BASARI, UYARI, HATA, ANA, ANA_KAP, NOTR }

/** Durum çipi: renk + ikon + metin birlikte, 14 sp kalın. */
@Composable
fun DurumCipi(
    metin: String,
    tur: CipTuru,
    modifier: Modifier = Modifier,
    @DrawableRes ikon: Int? = null,
) {
    val cs = MaterialTheme.colorScheme
    val ek = FmTema.ek
    val (zemin, yazi) = when (tur) {
        CipTuru.BASARI -> ek.basariKap to ek.basariKapUst
        CipTuru.UYARI -> ek.uyariKap to ek.uyariKapUst
        CipTuru.HATA -> cs.errorContainer to cs.onErrorContainer
        CipTuru.ANA -> cs.primary to ek.vurgu
        CipTuru.ANA_KAP -> cs.primaryContainer to cs.onPrimaryContainer
        CipTuru.NOTR -> cs.surfaceVariant to cs.onSurfaceVariant
    }
    Surface(modifier = modifier, shape = Kose.Cip, color = zemin, contentColor = yazi) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (ikon != null) {
                Icon(painterResource(ikon), contentDescription = null, tint = yazi, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(metin, style = MaterialTheme.typography.labelSmall, color = yazi)
        }
    }
}

/** Rol çipi: Yönetici (ana renk, kalkan) / Vardiya amiri (baret) / Personel: yalnız kendini görür (TASARIM §12.1). */
@Composable
fun RolCipi(rol: String?, modifier: Modifier = Modifier) {
    when (rol) {
        "yonetici" -> DurumCipi("Yönetici", CipTuru.ANA, modifier, R.drawable.ik_yonetici)
        "calisan" -> DurumCipi("Personel", CipTuru.NOTR, modifier, R.drawable.ik_kullanici)
        else -> DurumCipi(if (rol == null) "Rol ?" else "Vardiya amiri", CipTuru.NOTR, modifier, R.drawable.ik_personel_kask)
    }
}

/** Baş harf rozeti: grafit zemin, sarı harf. */
@Composable
fun BasHarf(ad: String, modifier: Modifier = Modifier, boyut: Dp = 44.dp) {
    val harf = ad.trim().firstOrNull()?.toString()?.uppercase(TrYerel) ?: "?"
    Box(
        modifier = modifier
            .size(boyut)
            .background(MaterialTheme.colorScheme.primary, Kose.Kart),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            harf,
            color = FmTema.ek.vurgu,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = (boyut.value * 0.45f).sp),
        )
    }
}

/** Ana ekran menü karosu (Yön B, 2×2): üstte 4 dp şerit, 30 dp ikon, metin. */
@Composable
fun MenuKarosu(
    @DrawableRes ikon: Int,
    metin: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 96.dp),
        shape = Kose.Kart,
        color = cs.surface,
        border = BorderStroke(1.5.dp, FmTema.ek.kartKenar),
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(cs.primary)
            )
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(painterResource(ikon), contentDescription = null, tint = cs.primary, modifier = Modifier.size(30.dp))
                Text(metin, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Menü satırı (Ayarlar): 64 dp, 42 dp ikon kutusu, titleSmall, sağda ok. */
@Composable
fun MenuSatiri(
    @DrawableRes ikon: Int,
    metin: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Olcu.SatirYukseklik),
        shape = Kose.Kart,
        color = cs.surface,
        border = BorderStroke(1.5.dp, FmTema.ek.kartKenar),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(cs.primaryContainer, Kose.Kart),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(ikon), contentDescription = null, tint = cs.primary, modifier = Modifier.size(Olcu.Ikon))
            }
            Spacer(Modifier.width(12.dp))
            Text(metin, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ik_ileri), contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(Olcu.Ikon))
        }
    }
}

/**
 * Hat (yerleşke) rozeti: M2 / M7 resmi renkli daire (tint'siz Image). TalkBack "M2"/"M7" okur.
 * Başka bir değerde metin çipine düşer. 28 dp'den küçük kullanılmaz (TASARIM-V3 §3.3).
 */
@Composable
fun HatRozeti(yerleske: String, modifier: Modifier = Modifier, boyut: Dp = 32.dp) {
    val y = yerleske.trim().uppercase(TrYerel)
    val b = if (boyut < 28.dp) 28.dp else boyut
    when (y) {
        "M2" -> Image(painterResource(R.drawable.ik_hat_m2), contentDescription = "M2", modifier = modifier.size(b))
        "M7" -> Image(painterResource(R.drawable.ik_hat_m7), contentDescription = "M7", modifier = modifier.size(b))
        else -> DurumCipi(y.ifEmpty { "?" }, CipTuru.NOTR, modifier.semantics { contentDescription = "Yerleşke ${y.ifEmpty { "tanımsız" }}" })
    }
}

/** Bölüm başlığı: sarı çizgi + büyük harf, 0,6 sp harf aralığı. */
@Composable
fun BolumBasligi(metin: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(18.dp)
                .height(4.dp)
                .background(FmTema.ek.vurgu)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            metin.uppercase(TrYerel),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Özet kutusu (rapor): sayı + etiket; koyu=true → grafit zemin, sarı sayı. kucuk=true → 22 sp (tek satırda 4 kutu). */
@Composable
fun OzetKutusu(deger: String, etiket: String, modifier: Modifier = Modifier, koyu: Boolean = false, kucuk: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = Kose.Kart,
        color = if (koyu) cs.primary else cs.surface,
        border = BorderStroke(1.5.dp, if (koyu) cs.primary else FmTema.ek.kartKenar),
    ) {
        Column(Modifier.padding(horizontal = if (kucuk) 8.dp else 12.dp, vertical = 10.dp)) {
            Text(
                deger,
                style = if (kucuk) MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp) else MaterialTheme.typography.headlineSmall,
                color = if (koyu) FmTema.ek.vurgu else cs.onSurface,
                maxLines = 1,
            )
            Text(
                etiket,
                style = MaterialTheme.typography.labelSmall,
                color = if (koyu) Color.White else cs.onSurfaceVariant,
            )
        }
    }
}
