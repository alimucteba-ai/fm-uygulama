package tr.fmmesai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.ui.graphics.toArgb
import tr.fmmesai.app.ui.AnaViewModel
import tr.fmmesai.app.ui.UygulamaKoku
import tr.fmmesai.app.ui.tema.FmTema
import tr.fmmesai.app.ui.tema.RenkB

class MainActivity : ComponentActivity() {

    private val vm: AnaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Durum çubuğu koyu (grafit) zemin üzerinde açık ikonlu; gezinme çubuğu açık zemin üzerinde koyu ikonlu.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(RenkB.Ana.toArgb()),
            navigationBarStyle = SystemBarStyle.light(RenkB.Zemin.toArgb(), RenkB.Zemin.toArgb()),
        )
        setContent {
            FmTema {
                UygulamaKoku(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.uygulamaOnde()
    }
}
