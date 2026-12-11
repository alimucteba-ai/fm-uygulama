package tr.fmmesai.app

import android.app.Application
import okhttp3.OkHttpClient
import tr.fmmesai.app.kripto.CihazKasasi
import tr.fmmesai.app.veri.GitHubIstemci
import tr.fmmesai.app.veri.KayitDeposu
import tr.fmmesai.app.veri.OturumYoneticisi
import tr.fmmesai.app.veri.YerelDepo
import java.util.concurrent.TimeUnit

/** Uygulama genelindeki tekil nesneler. */
class FmApp : Application() {

    lateinit var kap: Kap
        private set

    override fun onCreate() {
        super.onCreate()
        kap = Kap(this)
    }
}

class Kap(app: Application) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    val github = GitHubIstemci(http)
    val yerel = YerelDepo(app)
    val kasa = CihazKasasi(app)
    val oturum = OturumYoneticisi(github, kasa, yerel)
    val kayitDeposu = KayitDeposu(github, yerel) { oturum.oturum }
}
