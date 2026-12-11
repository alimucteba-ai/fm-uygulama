package tr.fmmesai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import tr.fmmesai.app.ui.AnaViewModel
import tr.fmmesai.app.ui.FmTema
import tr.fmmesai.app.ui.UygulamaKoku

class MainActivity : ComponentActivity() {

    private val vm: AnaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
