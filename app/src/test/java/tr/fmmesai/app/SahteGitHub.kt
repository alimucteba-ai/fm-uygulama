package tr.fmmesai.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import tr.fmmesai.app.kripto.Kasa
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64

/** Bellek içi GitHub: kullanılan uçların davranışı ve token yetkileri. Her istek kaydedilir. */
class SahteGitHub : Interceptor {
    class Commit(val agac: String, val ebeveyn: List<String>, val mesaj: String)
    data class Istek(val token: String?, val yontem: String, val repo: String, val yol: String)

    inner class Depo(val acik: Boolean) {
        val bloblar = HashMap<String, String>()
        val agaclar = HashMap<String, Map<String, String>>()
        val commitler = HashMap<String, Commit>()
        var ana = ""
        fun dosyalar(ref: String = ana): Map<String, String> = agaclar.getValue(commitler.getValue(ref).agac)
        fun oku(yol: String): String? = dosyalar()[yol]?.let { bloblar[it] }
        fun blob(icerik: String): String = sha("blob$icerik").also { bloblar[it] = icerik }
        fun agac(d: Map<String, String>): String = sha("tree" + d.toSortedMap()).also { agaclar[it] = d }
        fun commit(agac: String, ebeveyn: List<String>, mesaj: String): String =
            sha("commit${sayac++}$agac").also { commitler[it] = Commit(agac, ebeveyn, mesaj) }

        /** Başka bir cihazın yazması. */
        fun yaz(yol: String, icerik: String?, mesaj: String = "dis") {
            val d = (if (ana.isEmpty()) emptyMap() else dosyalar()).toMutableMap()
            if (icerik == null) d.remove(yol) else d[yol] = blob(icerik)
            ana = commit(agac(d), listOf(ana).filter { it.isNotEmpty() }, mesaj)
        }
    }

    private var sayac = 0
    val depolar = HashMap<String, Depo>()
    val yetkiler = HashMap<String, Set<String>>()
    val istekler = mutableListOf<Istek>()
    var agYok = false

    /** Sıradaki dal/dosya yazmasından hemen önce bir kez çalışır (eşzamanlı yazma benzetimi). */
    var yazmadanOnce: (() -> Unit)? = null

    val istemci: OkHttpClient = OkHttpClient.Builder().addInterceptor(this).build()

    private fun sha(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun yanit(r: Request, kod: Int, govde: String) = Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(kod).message("x")
        .body(govde.toResponseBody("application/json".toMediaType())).build()

    @Synchronized
    override fun intercept(chain: Interceptor.Chain): Response {
        if (agYok) throw IOException("ağ yok")
        val r = chain.request()
        val token = r.header("Authorization")?.removePrefix("Bearer ")
        val p = r.url.pathSegments
        if (r.url.host == "raw.githubusercontent.com") {
            val repo = "${p[0]}/${p[1]}"
            istekler += Istek(null, "GET", repo, p.drop(3).joinToString("/"))
            val icerik = depolar[repo]?.takeIf { it.acik }?.oku(p.drop(3).joinToString("/")) ?: return yanit(r, 404, "")
            return yanit(r, 200, icerik)
        }
        val repo = "${p[1]}/${p[2]}"
        val yol = p.drop(3).joinToString("/")
        istekler += Istek(token, r.method, repo, yol)
        val d = depolar[repo] ?: return yanit(r, 404, "{}")
        val yetkili = token != null && repo in yetkiler[token].orEmpty()
        if (token != null && token !in yetkiler) return yanit(r, 401, "{}")
        if (!yetkili && !(d.acik && r.method == "GET")) return yanit(r, 404, "{}")
        val govde = r.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }?.let { Json.parseToJsonElement(it).jsonObject }
        val ham = r.header("Accept")?.contains("raw") == true
        fun m(ad: String) = (govde?.get(ad) as? JsonPrimitive)?.contentOrNull
        return when {
            p[3] == "contents" && r.method == "GET" -> {
                val dy = p.drop(4).joinToString("/")
                val ref = r.url.queryParameter("ref")
                val dosyalar = d.dosyalar(ref ?: d.ana)
                val s = dosyalar[dy]
                when {
                    s != null && ham -> yanit(r, 200, d.bloblar.getValue(s))
                    s != null -> yanit(r, 200, buildJsonObject {
                        put("sha", s)
                        put("content", Base64.getEncoder().encodeToString(d.bloblar.getValue(s).toByteArray()))
                        put("encoding", "base64")
                    }.toString())
                    dosyalar.keys.any { it.startsWith("$dy/") } -> yanit(r, 200, buildJsonArray {
                        dosyalar.keys.filter { it.startsWith("$dy/") && '/' !in it.removePrefix("$dy/") }
                            .forEach { add(buildJsonObject { put("type", "file"); put("path", it) }) }
                    }.toString())
                    else -> yanit(r, 404, "{}")
                }
            }
            p[3] == "contents" && r.method == "PUT" -> {
                yazmadanOnce?.also { yazmadanOnce = null }?.invoke()
                val dy = p.drop(4).joinToString("/")
                val eski = d.dosyalar()[dy]
                if (eski != null && m("sha") == null) return yanit(r, 422, "{}")
                if (eski != m("sha")) return yanit(r, 409, "{}")
                d.yaz(dy, String(Base64.getDecoder().decode(m("content"))), m("message")!!)
                yanit(r, 200, "{\"content\":{\"sha\":\"${d.dosyalar()[dy]}\"}}")
            }
            yol == "git/ref/heads/main" -> yanit(r, 200, "{\"object\":{\"sha\":\"${d.ana}\"}}")
            yol.startsWith("git/commits/") -> yanit(r, 200, "{\"tree\":{\"sha\":\"${d.commitler.getValue(p[5]).agac}\"}}")
            yol.startsWith("git/blobs/") -> yanit(r, 200, d.bloblar.getValue(p[5]))
            yol.startsWith("git/trees/") -> yanit(r, 200, buildJsonObject {
                put("tree", buildJsonArray {
                    d.dosyalar(if (p[5] == "main") d.ana else p[5]).forEach { (y, s) ->
                        add(buildJsonObject { put("path", y); put("type", "blob"); put("sha", s) })
                    }
                })
            }.toString())
            yol == "git/blobs" -> yanit(r, 201, "{\"sha\":\"${d.blob(String(Base64.getDecoder().decode(m("content"))))}\"}")
            yol == "git/trees" -> {
                val y = d.agaclar.getValue(m("base_tree")!!).toMutableMap()
                (govde!!["tree"] as JsonArray).map { it.jsonObject }.forEach { o ->
                    val dy = o.getValue("path").jsonPrimitive.content
                    when {
                        o["sha"] is JsonNull -> if (y.remove(dy) == null) return yanit(r, 422, "{}")
                        o["sha"] != null -> y[dy] = o.getValue("sha").jsonPrimitive.content
                        else -> y[dy] = d.blob(o.getValue("content").jsonPrimitive.content)
                    }
                }
                yanit(r, 201, "{\"sha\":\"${d.agac(y)}\"}")
            }
            yol == "git/commits" ->
                yanit(r, 201, "{\"sha\":\"${d.commit(m("tree")!!, govde!!.getValue("parents").jsonArray.map { it.jsonPrimitive.content }, m("message")!!)}\"}")
            yol == "git/refs/heads/main" -> {
                yazmadanOnce?.also { yazmadanOnce = null }?.invoke()
                val c = m("sha")!!
                if (m("force") != "true" && d.ana !in d.commitler.getValue(c).ebeveyn) return yanit(r, 422, "{}")
                d.ana = c
                yanit(r, 200, "{}")
            }
            else -> yanit(r, 500, "{\"message\":\"sahte uç yok: $yol\"}")
        }
    }
}

class BellekKasa : Kasa {
    val icerik = HashMap<String, String>()
    var dolu = false
    override fun yaz(ad: String, deger: String) { if (dolu) throw tr.fmmesai.app.kripto.KasaHatasi() else icerik[ad] = deger }
    override fun oku(ad: String): String? = icerik[ad]
    override fun sil(ad: String) { icerik.remove(ad) }
    override fun hepsiniSil() = icerik.clear()
}

/** YerelDepo'nun kullandığı kadar Context. */
class SahteContext(private val kok: File) : ContextWrapper(null) {
    private val tercihler = HashMap<String, SahteTercih>()
    override fun getFilesDir(): File = kok
    override fun getSharedPreferences(ad: String, kip: Int): SharedPreferences = tercihler.getOrPut(ad) { SahteTercih() }
}

class SahteTercih : SharedPreferences {
    private val d = HashMap<String, Any?>()
    override fun getAll(): MutableMap<String, *> = d
    override fun getString(k: String, v: String?): String? = d[k] as String? ?: v
    override fun getStringSet(k: String, v: MutableSet<String>?): MutableSet<String>? = v
    override fun getInt(k: String, v: Int): Int = d[k] as Int? ?: v
    override fun getLong(k: String, v: Long): Long = d[k] as Long? ?: v
    override fun getFloat(k: String, v: Float): Float = d[k] as Float? ?: v
    override fun getBoolean(k: String, v: Boolean): Boolean = d[k] as Boolean? ?: v
    override fun contains(k: String): Boolean = k in d
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private fun koy(k: String, v: Any?) = apply { d[k] = v }
        override fun putString(k: String, v: String?) = koy(k, v)
        override fun putStringSet(k: String, v: MutableSet<String>?) = koy(k, v)
        override fun putInt(k: String, v: Int) = koy(k, v)
        override fun putLong(k: String, v: Long) = koy(k, v)
        override fun putFloat(k: String, v: Float) = koy(k, v)
        override fun putBoolean(k: String, v: Boolean) = koy(k, v)
        override fun remove(k: String) = this.also { d.remove(k) }
        override fun clear() = this.also { d.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }
}
