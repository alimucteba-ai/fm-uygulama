package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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

/** git/trees girdisi (yalnız dosyalar). */
data class AgacDosyasi(val yol: String, val sha: String)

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

    /**
     * Herkese açık bir depodan (main dalı) ham dosya okur (raw.githubusercontent.com, token'sız).
     * repo = "sahip/depo". Önbelleği aşmak için ?t= eklenir. Dosya yoksa null.
     */
    suspend fun acikDosya(repo: String, yol: String): String? = withContext(Dispatchers.IO) {
        val url = "https://raw.githubusercontent.com/$repo/main/${yol.trimStart('/')}?t=${System.currentTimeMillis()}"
        val istek = Request.Builder().url(url)
            .header("User-Agent", "fm-mesai-android")
            .header("Cache-Control", "no-cache")
            .build()
        http.newCall(istek).execute().use { y ->
            val govde = y.body?.string()
            if (y.code == 404) return@withContext null
            if (!y.isSuccessful) throw hata(y, govde)
            govde ?: ""
        }
    }

    /**
     * Contents API ile ham içerik (raw önbelleği gecikirse; TASARIM §3.3/1). token null ise kimliksiz istek.
     * ref verilirse o commit'teki içerik okunur. Dosya yoksa null.
     */
    suspend fun apiHamDosya(repo: String, yol: String, token: String?, ref: String? = null): String? =
        withContext(Dispatchers.IO) {
            val url = repoUrl(repo, yol) + (ref?.let { "?ref=$it" } ?: "")
            val b = Request.Builder().url(url)
                .header("Accept", "application/vnd.github.raw+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "fm-mesai-android")
            if (token != null) b.header("Authorization", "Bearer $token")
            http.newCall(b.get().build()).execute().use { y ->
                val govde = y.body?.string()
                if (y.code == 404) return@withContext null
                if (!y.isSuccessful) throw hata(y, govde)
                govde ?: ""
            }
        }

    // ------------------------------------------------------------------ Git Data API (fm-ayar, §3.5)

    private fun gitUrl(repo: String, yol: String) = "https://api.github.com/repos/$repo/git/$yol"

    private suspend fun gitIstek(token: String, url: String, yontem: String, govde: JsonObject?): JsonObject =
        withContext(Dispatchers.IO) {
            val b = apiIstegi(url, token)
            when (yontem) {
                "GET" -> b.get()
                "POST" -> b.post((govde ?: JsonObject(emptyMap())).toString().toRequestBody(jsonTuru))
                "PATCH" -> b.patch((govde ?: JsonObject(emptyMap())).toString().toRequestBody(jsonTuru))
                else -> error("yöntem: $yontem")
            }
            http.newCall(b.build()).execute().use { y ->
                val yanit = y.body?.string()
                if (!y.isSuccessful) throw hata(y, yanit)
                fmJson.parseToJsonElement(yanit ?: "{}") as? JsonObject ?: JsonObject(emptyMap())
            }
        }

    private fun alan(o: JsonObject?, vararg yol: String): String? {
        var e: JsonElement? = o
        for (a in yol) e = (e as? JsonObject)?.get(a)
        return (e as? JsonPrimitive)?.contentOrNull
    }

    /** main dalının işaret ettiği commit sha. */
    suspend fun anaDalSha(token: String, repo: String): String =
        alan(gitIstek(token, gitUrl(repo, "ref/heads/main"), "GET", null), "object", "sha")
            ?: throw HttpHatasi(0, "Depoda main dalı okunamadı")

    /** Commit'in ağaç sha'sı. */
    suspend fun commitAgaci(token: String, repo: String, commitSha: String): String =
        alan(gitIstek(token, gitUrl(repo, "commits/$commitSha"), "GET", null), "tree", "sha")
            ?: throw HttpHatasi(0, "Depoda commit ağacı okunamadı")

    /**
     * Tek commit'lik geçmişle yazar: blob → ağaç (base_tree ile diğer dosyalar korunur) → commit (parents: []) →
     * ref'i yeniden okur; değişmemişse PATCH force. Ref değişmişse CakismaHatasi (çağıran baştan tekrar eder).
     */
    suspend fun tekCommitYaz(
        token: String,
        repo: String,
        beklenenSha: String,
        agacSha: String,
        dosyalar: Map<String, String>,
        mesaj: String,
        yarisKorumali: Boolean = false,
    ): String {
        val girdiler = dosyalar.map { (yol, icerik) ->
            val blob = gitIstek(
                token, gitUrl(repo, "blobs"), "POST",
                buildJsonObject {
                    put("content", Base64.getEncoder().encodeToString(icerik.toByteArray(StandardCharsets.UTF_8)))
                    put("encoding", "base64")
                },
            )
            val blobSha = alan(blob, "sha") ?: throw HttpHatasi(0, "Blob oluşturulamadı")
            buildJsonObject {
                put("path", yol)
                put("mode", "100644")
                put("type", "blob")
                put("sha", blobSha)
            }
        }
        val agac = gitIstek(
            token, gitUrl(repo, "trees"), "POST",
            buildJsonObject {
                put("base_tree", agacSha)
                put("tree", JsonArray(girdiler))
            },
        )
        val yeniAgac = alan(agac, "sha") ?: throw HttpHatasi(0, "Ağaç oluşturulamadı")
        suspend fun commit(ebeveynler: List<String>): String = alan(
            gitIstek(
                token, gitUrl(repo, "commits"), "POST",
                buildJsonObject {
                    put("message", mesaj)
                    put("tree", yeniAgac)
                    put("parents", JsonArray(ebeveynler.map { JsonPrimitive(it) }))
                    put("author", commitKimligi())
                    put("committer", commitKimligi())
                },
            ),
            "sha",
        ) ?: throw HttpHatasi(0, "Commit oluşturulamadı")

        suspend fun dal(sha: String, zorla: Boolean) = gitIstek(
            token, gitUrl(repo, "refs/heads/main"), "PATCH",
            buildJsonObject {
                put("sha", sha)
                put("force", zorla)
            },
        )

        val yeniCommit = commit(emptyList())
        if (yarisKorumali) {
            // Önce zorlamasız ilerletme: arada başkası yazdıysa GitHub reddeder (CakismaHatasi), yazması ezilmez.
            // Sonra geçmiş yeniden tek commit'e indirilir; başkası bu arada yazdıysa o indirir.
            val ara = commit(listOf(beklenenSha))
            dal(ara, zorla = false)
            try {
                if (anaDalSha(token, repo) == ara) dal(yeniCommit, zorla = true)
            } catch (e: IOException) {
                // yazma tamamlandı; geçmişi bir sonraki yazma temizler
            } catch (e: HttpHatasi) {
                // aynı
            }
            return yeniCommit
        }
        if (anaDalSha(token, repo) != beklenenSha) throw CakismaHatasi(409)
        dal(yeniCommit, zorla = true)
        return yeniCommit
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

    /**
     * Commit yazarı/committer'ı açıkça verilir. Verilmezse GitHub, token sahibinin hesabındaki
     * gerçek e-postayı yazar ve bu herkese açık fm-ayar deposunda görünür (gizlilik).
     */
    private fun commitKimligi(): JsonObject = buildJsonObject {
        put("name", "FM Mesai")
        put("email", "fm-mesai@users.noreply.github.com")
    }

    /** Dosyayı yazar (yeni dosyada sha = null). Yeni sha döner. 409/422 → CakismaHatasi. */
    suspend fun dosyaYaz(token: String, repo: String, yol: String, icerik: String, sha: String?, mesaj: String): String =
        withContext(Dispatchers.IO) {
            val govde = buildJsonObject {
                put("message", mesaj)
                put("content", Base64.getEncoder().encodeToString(icerik.toByteArray(StandardCharsets.UTF_8)))
                if (sha != null) put("sha", sha)
                put("author", commitKimligi())
                put("committer", commitKimligi())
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

    /**
     * Değişen dosyaları tek commit'te, geçmişi koruyarak ve zorlamadan yazar (TASARIM §12.5). null içerik = sil.
     * Dal bu arada ilerlediyse CakismaHatasi; çağıran taze veriyle baştan hesaplar.
     */
    suspend fun topluYaz(token: String, repo: String, ebeveyn: String, degisen: Map<String, String?>, mesaj: String) {
        val girdiler = degisen.map { (yol, icerik) ->
            buildJsonObject {
                put("path", yol)
                put("mode", "100644")
                put("type", "blob")
                if (icerik == null) put("sha", JsonNull) else put("content", icerik)
            }
        }
        val agac = gitIstek(
            token, gitUrl(repo, "trees"), "POST",
            buildJsonObject {
                put("base_tree", commitAgaci(token, repo, ebeveyn))
                put("tree", JsonArray(girdiler))
            },
        )
        val commit = gitIstek(
            token, gitUrl(repo, "commits"), "POST",
            buildJsonObject {
                put("message", mesaj)
                put("tree", alan(agac, "sha") ?: throw HttpHatasi(0, "Ağaç oluşturulamadı"))
                put("parents", JsonArray(listOf(JsonPrimitive(ebeveyn))))
                put("author", commitKimligi())
                put("committer", commitKimligi())
            },
        )
        gitIstek(
            token, gitUrl(repo, "refs/heads/main"), "PATCH",
            buildJsonObject {
                put("sha", alan(commit, "sha") ?: throw HttpHatasi(0, "Commit oluşturulamadı"))
                put("force", false)
            },
        )
    }

    /** Deponun (veya verilen commit'in) tüm ağacı tek istekte — yalnız dosya (blob) girdileri. */
    suspend fun agacListele(token: String, repo: String, ref: String = "main"): List<AgacDosyasi> = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$repo/git/trees/$ref?recursive=1"
        http.newCall(apiIstegi(url, token).get().build()).execute().use { y ->
            val govde = y.body?.string()
            if (y.code == 404 || y.code == 409) return@withContext emptyList() // boş depo
            if (!y.isSuccessful) throw hata(y, govde)
            val kok = fmJson.parseToJsonElement(govde ?: "{}") as? JsonObject ?: return@withContext emptyList()
            val dizi = kok["tree"] as? JsonArray ?: return@withContext emptyList()
            dizi.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val tur = (o["type"] as? JsonPrimitive)?.contentOrNull
                val p = (o["path"] as? JsonPrimitive)?.contentOrNull
                val s = (o["sha"] as? JsonPrimitive)?.contentOrNull
                if (tur == "blob" && p != null && s != null) AgacDosyasi(p, s) else null
            }
        }
    }

    /** Blob içeriği (git/blobs/{sha}, ham). */
    suspend fun blobOku(token: String, repo: String, sha: String): String = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$repo/git/blobs/$sha"
        http.newCall(apiIstegi(url, token, "application/vnd.github.raw+json").get().build()).execute().use { y ->
            val govde = y.body?.string()
            if (!y.isSuccessful) throw hata(y, govde)
            govde ?: ""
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
