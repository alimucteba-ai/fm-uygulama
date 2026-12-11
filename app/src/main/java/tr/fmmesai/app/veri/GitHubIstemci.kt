package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64

/** GitHub'ın HTTP hata yanıtı (ağ hatası değildir; ağ hataları IOException olarak gelir). */
open class HttpHatasi(val kod: Int, mesaj: String) : Exception(mesaj)

/** Contents API'de sha uyuşmazlığı (409) veya geçersiz istek (422): yeniden oku-birleştir-yeniden dene. */
class CakismaHatasi(kod: Int) : HttpHatasi(kod, "Dosya başka bir cihazda değişmiş ($kod)")

data class UzakDosya(val icerik: String, val sha: String)

data class SurumBilgisi(val etiket: String, val numara: Int)

/**
 * GitHub erişimi (TASARIM §3.3, §4, §5).
 * - Herkese açık uygulama deposu: raw.githubusercontent.com (config/kullanicilar.json, config/erisim.enc)
 * - Özel veri deposu: Contents API, token ile.
 */
class GitHubIstemci(private val http: OkHttpClient) {

    private val jsonTuru = "application/json; charset=utf-8".toMediaType()

    private fun apiIstegi(url: String, token: String, accept: String = "application/vnd.github+json"): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "fm-mesai-android")

    private fun hata(yanit: Response, govde: String?): HttpHatasi {
        val kod = yanit.code
        if (kod == 409 || kod == 422) return CakismaHatasi(kod)
        val ek = govde?.let { metinAlani(it, "message") }?.let { ": $it" } ?: ""
        val mesaj = when (kod) {
            401 -> "GitHub yetkisi reddedildi (401). Erişim anahtarının süresi dolmuş olabilir; uygulamayı yeniden açın veya yöneticinize başvurun."
            403 -> "GitHub erişimi reddedildi (403)$ek"
            404 -> "GitHub'da bulunamadı (404)"
            else -> "GitHub hatası ($kod)$ek"
        }
        return HttpHatasi(kod, mesaj)
    }

    private fun metinAlani(json: String, alan: String): String? = try {
        ((fmJson.parseToJsonElement(json) as? JsonObject)?.get(alan) as? JsonPrimitive)?.contentOrNull
    } catch (e: Exception) {
        null
    }

    private fun repoUrl(repo: String, yol: String): String =
        "https://api.github.com/repos/$repo/contents/" + yol.trimStart('/')

    /** Herkese açık uygulama deposundan (main dalı) dosya okur. Önbelleği aşmak için ?t= eklenir. */
    suspend fun acikDosya(sahip: String, yol: String): String = withContext(Dispatchers.IO) {
        val url = "https://raw.githubusercontent.com/$sahip/fm-uygulama/main/$yol?t=${System.currentTimeMillis()}"
        val istek = Request.Builder().url(url)
            .header("User-Agent", "fm-mesai-android")
            .header("Cache-Control", "no-cache")
            .build()
        http.newCall(istek).execute().use { y ->
            val govde = y.body?.string()
            if (!y.isSuccessful) throw hata(y, govde)
            govde ?: ""
        }
    }

    /** Özel depodan dosya okur. Dosya yoksa null. */
    suspend fun dosyaOku(token: String, repo: String, yol: String): UzakDosya? = withContext(Dispatchers.IO) {
        val url = repoUrl(repo, yol)
        val (sha, icerik, kodlama) = http.newCall(apiIstegi(url, token).get().build()).execute().use { y ->
            val govde = y.body?.string()
            if (y.code == 404) return@withContext null
            if (!y.isSuccessful) throw hata(y, govde)
            val kok = fmJson.parseToJsonElement(govde ?: "{}") as? JsonObject
                ?: throw HttpHatasi(y.code, "Beklenmeyen yanıt: $yol bir klasör")
            Triple(
                (kok["sha"] as? JsonPrimitive)?.contentOrNull ?: "",
                (kok["content"] as? JsonPrimitive)?.contentOrNull ?: "",
                (kok["encoding"] as? JsonPrimitive)?.contentOrNull ?: "",
            )
        }
        if (kodlama == "base64" && icerik.isNotEmpty()) {
            val baytlar = Base64.getMimeDecoder().decode(icerik)
            return@withContext UzakDosya(String(baytlar, StandardCharsets.UTF_8), sha)
        }
        // 1 MB üstü dosyalarda içerik gelmez; ham içerik ayrıca istenir.
        val ham = http.newCall(apiIstegi(url, token, "application/vnd.github.raw+json").get().build()).execute().use { y ->
            val govde = y.body?.string()
            if (!y.isSuccessful) throw hata(y, govde)
            govde ?: ""
        }
        UzakDosya(ham, sha)
    }

    /** Dosyayı yazar (yeni dosyada sha = null). Yeni sha döner. 409/422 → CakismaHatasi. */
    suspend fun dosyaYaz(token: String, repo: String, yol: String, icerik: String, sha: String?, mesaj: String): String =
        withContext(Dispatchers.IO) {
            val govde = buildJsonObject {
                put("message", mesaj)
                put("content", Base64.getEncoder().encodeToString(icerik.toByteArray(StandardCharsets.UTF_8)))
                if (sha != null) put("sha", sha)
            }
            val istek = apiIstegi(repoUrl(repo, yol), token)
                .put(govde.toString().toRequestBody(jsonTuru))
                .build()
            http.newCall(istek).execute().use { y ->
                val yanit = y.body?.string()
                if (!y.isSuccessful) throw hata(y, yanit)
                val kok = fmJson.parseToJsonElement(yanit ?: "{}") as? JsonObject
                val icerikNesnesi = kok?.get("content") as? JsonObject
                (icerikNesnesi?.get("sha") as? JsonPrimitive)?.contentOrNull ?: ""
            }
        }

    /** Klasördeki .json dosyalarının yollarını listeler. Klasör yoksa boş liste. */
    suspend fun klasorListele(token: String, repo: String, yol: String): List<String> = withContext(Dispatchers.IO) {
        http.newCall(apiIstegi(repoUrl(repo, yol), token).get().build()).execute().use { y ->
            val govde = y.body?.string()
            if (y.code == 404) return@withContext emptyList()
            if (!y.isSuccessful) throw hata(y, govde)
            val dizi = fmJson.parseToJsonElement(govde ?: "[]") as? JsonArray ?: return@withContext emptyList()
            dizi.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val tur = (o["type"] as? JsonPrimitive)?.contentOrNull
                val p = (o["path"] as? JsonPrimitive)?.contentOrNull
                if (tur == "file" && p != null && p.endsWith(".json")) p else null
            }
        }
    }

    /** Son yayın (herkese açık uygulama deposu). tag_name "v1.0.<n>" → n. */
    suspend fun sonSurum(sahip: String): SurumBilgisi? = withContext(Dispatchers.IO) {
        val istek = Request.Builder()
            .url("https://api.github.com/repos/$sahip/fm-uygulama/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "fm-mesai-android")
            .build()
        http.newCall(istek).execute().use { y ->
            val govde = y.body?.string()
            if (y.code == 404) return@withContext null
            if (!y.isSuccessful) throw hata(y, govde)
            val etiket = govde?.let { metinAlani(it, "tag_name") } ?: return@withContext null
            val n = Regex("(\\d+)\\s*$").find(etiket)?.groupValues?.get(1)?.toIntOrNull() ?: return@withContext null
            SurumBilgisi(etiket, n)
        }
    }

    /** Uzak dosya okunamadığında ağ hatası mı? (çevrimdışı kuyruğa alma kararı için) */
    fun agHatasiMi(e: Throwable): Boolean = e is IOException
}
