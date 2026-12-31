package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.KullaniciKaydi
import tr.fmmesai.app.kripto.KullanicilarDosyasi
import java.io.IOException

/** Kullanıcıya gösterilecek işlem hatası (Türkçe mesaj). */
open class IslemHatasi(mesaj: String) : Exception(mesaj)

/** Talep bu sırada kapanmış: yeniden denemek sonucu değiştirmez. */
class TalepKapandi(mesaj: String) : IslemHatasi(mesaj)

/** surum.json (fm-ayar): zorunlu alt sınır. */
data class SurumSiniri(val enAz: Int, val not: String?)

/**
 * `fm-ayar` deposu (herkese açık, tek commit'lik geçmiş) — TASARIM §3.1, §3.3, §3.5, §5.
 */
class AyarDeposu(private val github: GitHubIstemci, private val yerel: YerelDepo) {

    fun varsayilanRepo(sahip: String) = "$sahip/fm-ayar"

    /** Token'sız okuma: önce raw, bulunamaz/hata verirse Contents API (kimliksiz). Ağ yoksa IOException. */
    suspend fun acikOku(repo: String, yol: String): String? {
        try {
            github.acikDosya(repo, yol)?.let { return it }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            // API ile dene
        }
        return github.apiHamDosya(repo, yol, null)
    }

    /** Taze okuma: token varsa Contents API (önbelleksiz), başarısızsa açık okuma. */
    suspend fun tazeOku(repo: String, yol: String, token: String?): String? {
        if (token != null) {
            try {
                return github.apiHamDosya(repo, yol, token)
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                // token geçersiz olabilir (yenilenmiş); açık okumaya düş
            }
        }
        return acikOku(repo, yol)
    }

    /**
     * kullanicilar.json içindeki tek `hash` kaydını günceller (TASARIM §3.5):
     * ref → ağaç → o commit'teki dosya → hesapla (taze veriyle) → blob/ağaç/commit (parents: []) → ref kontrolü → PATCH force.
     * Ref arada değişmişse en çok 3 kez baştan denenir. hesapla null dönerse kayıt silinir.
     * hesapla içindeki doğrulama hataları IslemHatasi olarak fırlatılmalıdır.
     * İşlem notu sabittir (MESAJ); çağıran metin veremez.
     */
    suspend fun kullaniciGuncelle(
        token: String,
        repo: String,
        hash: String,
        hesapla: (KullanicilarDosyasi) -> KullaniciKaydi?,
    ) {
        var deneme = 0
        while (true) {
            val sha = github.anaDalSha(token, repo)
            val agac = github.commitAgaci(token, repo, sha)
            val metin = github.apiHamDosya(repo, "kullanicilar.json", token, ref = sha)
            val dosya = metin?.let {
                try {
                    FmKripto.kullanicilarOku(it)
                } catch (e: Exception) {
                    throw IslemHatasi("Ayar deposundaki kullanıcı listesi okunamadı.")
                }
            } ?: KullanicilarDosyasi(surum = 2)
            // PBKDF2 (210000 tur) ana iş parçacığını kilitlemesin.
            val yeni = withContext(Dispatchers.Default) { hesapla(dosya) }
            val json = AyarKurallari.kullaniciDegistir(metin, hash, yeni)
            try {
                github.tekCommitYaz(token, repo, sha, agac, mapOf("kullanicilar.json" to json), MESAJ)
                yerel.onbellekYaz("kullanicilar.json", json)
                return
            } catch (e: CakismaHatasi) {
                deneme++
                if (deneme > 3) throw IslemHatasi("Ayar deposu aynı anda başka bir işlemle değişti. Lütfen tekrar deneyin.")
            }
        }
    }

    /** surum.json → en_az_versionCode (yoksa 0). Ağ hatasında IOException. */
    suspend fun surumSiniri(sahip: String): SurumSiniri {
        val metin = github.acikDosya(varsayilanRepo(sahip), "surum.json") ?: return SurumSiniri(0, null)
        return try {
            val o = fmJson.parseToJsonElement(metin) as? JsonObject ?: return SurumSiniri(0, null)
            SurumSiniri(
                enAz = (o["en_az_versionCode"] as? JsonPrimitive)?.intOrNull ?: 0,
                not = (o["not"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
            )
        } catch (e: Exception) {
            SurumSiniri(0, null)
        }
    }

    companion object {
        /** Depo herkese açık: işlem notunda kimlik (kullanıcı adı, ad, hash) ve işlem türü bulunmaz (TASARIM §3.5). */
        const val MESAJ = "ayar: guncelle"
    }
}
