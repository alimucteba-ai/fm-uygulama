package tr.fmmesai.app.ui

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun GirisEkrani(vm: AnaViewModel, mesaj: String?) {
    var kullanici by rememberSaveable { mutableStateOf("") }
    var sifre by rememberSaveable { mutableStateOf("") }
    var sifreGorunur by rememberSaveable { mutableStateOf(false) }
    val isleniyor by vm.girisIsleniyor.collectAsState()

    fun gonder() {
        if (kullanici.isNotBlank() && sifre.isNotEmpty() && !isleniyor) vm.giris(kullanici, sifre)
    }

    Scaffold(topBar = { UstCubuk("FM Mesai – Giriş") }) { ic ->
        Column(
            modifier = Modifier
                .padding(ic)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Fazla mesai kayıt uygulaması",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "Kullanıcı adınız sicil numaranızdır. İlk girişte (veya şifreniz sıfırlandıysa) yöneticinizin verdiği " +
                    "geçici şifreyi girin; ardından kendi şifrenizi belirlersiniz. Girişten sonra şifre tekrar sorulmaz.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (mesaj != null) {
                BilgiKarti(mesaj, uyari = true)
            }
            OutlinedTextField(
                value = kullanici,
                onValueChange = { kullanici = it.trim() },
                label = { Text("Kullanıcı adı") },
                singleLine = true,
                enabled = !isleniyor,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = sifre,
                onValueChange = { sifre = it },
                label = { Text("Şifre") },
                singleLine = true,
                enabled = !isleniyor,
                visualTransformation = if (sifreGorunur) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { gonder() }),
                trailingIcon = {
                    TextButton(onClick = { sifreGorunur = !sifreGorunur }) {
                        Text(if (sifreGorunur) "Gizle" else "Göster")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { gonder() },
                enabled = kullanici.isNotBlank() && sifre.isNotEmpty() && !isleniyor,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (isleniyor) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.size(12.dp))
                    Text("Doğrulanıyor…")
                } else {
                    Text("Giriş")
                }
            }
            Text(
                "Sürüm ${vm.surumAdi}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
