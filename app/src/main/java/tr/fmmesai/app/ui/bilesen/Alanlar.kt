package tr.fmmesai.app.ui.bilesen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tr.fmmesai.app.R
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.Kose
import tr.fmmesai.app.ui.tema.Olcu

/** Alan etiketi: kutunun üstünde, kalın (TASARIM-V3 §1.3). */
@Composable
fun AlanEtiketi(metin: String, modifier: Modifier = Modifier) {
    Text(
        metin,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 6.dp),
    )
}

/** OutlinedTextField sarmalayıcı: etiket üstte, 64 dp, değer 20 sp, solda ikon. */
@Composable
fun FmAlan(
    etiket: String,
    deger: String,
    degisti: (String) -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes ikon: Int? = null,
    enabled: Boolean = true,
    tekSatir: Boolean = true,
    minSatir: Int = 1,
    yerTutucu: String? = null,
    klavye: KeyboardOptions = KeyboardOptions.Default,
    eylemler: KeyboardActions = KeyboardActions.Default,
    gorselDonusum: VisualTransformation = VisualTransformation.None,
    sag: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        if (etiket.isNotEmpty()) AlanEtiketi(etiket)
        OutlinedTextField(
            value = deger,
            onValueChange = degisti,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Olcu.AlanYukseklik),
            enabled = enabled,
            singleLine = tekSatir,
            minLines = if (tekSatir) 1 else minSatir,
            textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            placeholder = if (yerTutucu != null) {
                { Text(yerTutucu, style = MaterialTheme.typography.bodyLarge) }
            } else {
                null
            },
            leadingIcon = if (ikon != null) {
                { Icon(painterResource(ikon), contentDescription = null, modifier = Modifier.size(Olcu.Ikon)) }
            } else {
                null
            },
            trailingIcon = sag,
            keyboardOptions = klavye,
            keyboardActions = eylemler,
            visualTransformation = gorselDonusum,
            shape = Kose.Kart,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = cs.primary,
                unfocusedBorderColor = cs.outline,
                focusedContainerColor = cs.surface,
                unfocusedContainerColor = cs.surface,
                disabledContainerColor = cs.surface,
                focusedLeadingIconColor = cs.primary,
                unfocusedLeadingIconColor = cs.onSurfaceVariant,
            ),
        )
    }
}

/** Şifre alanı: solda kilit, sağda 56 dp göz butonu (Göster / Gizle). */
@Composable
fun FmSifreAlani(
    etiket: String,
    deger: String,
    degisti: (String) -> Unit,
    gorunur: Boolean,
    gorunurDegisti: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    klavye: KeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    eylemler: KeyboardActions = KeyboardActions.Default,
) {
    FmAlan(
        etiket = etiket,
        deger = deger,
        degisti = degisti,
        modifier = modifier,
        ikon = R.drawable.ik_kilit,
        enabled = enabled,
        klavye = klavye,
        eylemler = eylemler,
        gorselDonusum = if (gorunur) VisualTransformation.None else PasswordVisualTransformation(),
        sag = {
            IkonButon(
                ikon = if (gorunur) R.drawable.ik_goz_kapali else R.drawable.ik_goz,
                aciklama = if (gorunur) "Gizle" else "Göster",
                onClick = { gorunurDegisti(!gorunur) },
                renk = MaterialTheme.colorScheme.primary,
            )
        },
    )
}

/** Seçim kutusu (tarih / saat / tür): 60 dp, ikon + değer (21 sp), etiket üstte. */
@Composable
fun SecimKutusu(
    etiket: String,
    deger: String,
    @DrawableRes ikon: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        if (etiket.isNotEmpty()) AlanEtiketi(etiket)
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Olcu.SecimYukseklik)
                .alpha(if (enabled) 1f else 0.45f),
            shape = Kose.Kart,
            color = cs.surface,
            border = BorderStroke(2.dp, cs.outline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(ikon), contentDescription = null, tint = cs.primary, modifier = Modifier.size(Olcu.Ikon))
                Spacer(Modifier.width(12.dp))
                Text(
                    deger,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 21.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Bölümlü seçici (M2/M7/Tümü, rol, rapor türü): 56 dp, 2 dp kenar; seçili bölüm grafit dolu, sarı yazı, ✓ ikonlu.
 * rozet(s) bir yerleşke döndürürse bölümde hat rozeti gösterilir.
 */
@Composable
fun <T> BolumluSecici(
    secenekler: List<T>,
    secili: T,
    onSec: (T) -> Unit,
    etiket: (T) -> String,
    modifier: Modifier = Modifier,
    rozet: (T) -> String? = { null },
    enabled: Boolean = true,
    yukseklik: Dp = Olcu.DokunmaEnAz,
    /** Bölüm ikonu (ör. takvim / rapor). */
    ikon: (T) -> Int? = { null },
    /** Yön ikonu: null değilse ik_asagi bu açıyla döndürülerek etiketten sonra gösterilir. */
    yonIkonu: (T) -> Float? = { null },
    /** TalkBack metni (ör. "Saate göre, azalan"); varsayılan etiket. */
    aciklama: (T) -> String = etiket,
    /** Bölümün genişlik payı; uzun etiketli bölüm kısaltılmasın diye büyütülür. */
    agirlik: (T) -> Float = { 1f },
) {
    val cs = MaterialTheme.colorScheme
    val vurgu = FmTema.ek.vurgu
    Row(
        modifier
            .fillMaxWidth()
            .height(yukseklik)
            .clip(Kose.Buton)
            .border(2.dp, cs.outline, Kose.Buton)
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        secenekler.forEachIndexed { i, s ->
            val sec = s == secili
            if (i > 0) Box(Modifier.width(2.dp).fillMaxHeight().background(cs.outline))
            val ad = etiket(s)
            val tanim = aciklama(s)
            Row(
                modifier = Modifier
                    .weight(agirlik(s))
                    .fillMaxHeight()
                    .background(if (sec) cs.primary else cs.surface)
                    .clickable(enabled = enabled, role = Role.Tab) { onSec(s) }
                    .semantics {
                        selected = sec
                        contentDescription = tanim
                    }
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sec) {
                    Icon(painterResource(R.drawable.ik_onay), contentDescription = null, tint = vurgu, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                }
                val r = rozet(s)
                val renk = if (sec) vurgu else cs.onSurface
                if (r != null) {
                    HatRozeti(r, boyut = 30.dp)
                } else {
                    ikon(s)?.let {
                        Icon(painterResource(it), contentDescription = null, tint = renk, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        ad,
                        style = MaterialTheme.typography.labelLarge,
                        color = renk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    yonIkonu(s)?.let { aci ->
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            painterResource(R.drawable.ik_asagi),
                            contentDescription = null,
                            tint = renk,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(aci),
                        )
                    }
                }
            }
        }
    }
}
