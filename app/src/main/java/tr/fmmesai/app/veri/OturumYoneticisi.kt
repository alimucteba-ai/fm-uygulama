package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.fmmesai.app.BuildConfig
import tr.fmmesai.app.kripto.CihazKasasi
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.KriptoHatasi
import java.io.IOException

class GirisHatasi(mesaj: String) : Exception(mesaj)

sealed interface BaslangicSonucu {
    data class Hazir(val oturum: Oturum, val cevrimdisi: Boolean) : BaslangicSonucu
    data class GirisGerekli(val mesaj: String?) : BaslangicSonucu
}

/** TASARIM §3.3 giriş akışı ve açılış kontrolleri. */
class OturumYoneticisi(
    private val github: GitHubIstemci,
    private val kasa: CihazKasasi,
    private val yerel: YerelDepo,
) {
    @Volatile
    var oturum: Oturum? = null
        private set

    val sahip: String get() = BuildConfig.GH_SAHIP

    val yapilandirildi: Boolean get() = sahip.isNotBlank() && sahip != "BELIRSIZ"

    private fun oturumuSakla(o: Oturum) {
        kasa.yaz(KASA_ADI, fmJson.encodeToString(Oturum.serializer(), o))
        oturum = o
    }

    private fun saklananOturum(): Oturum? = kasa.oku(KASA_ADI)?.let {
        try {
            fmJson.decodeFromString(Oturum.serializer(), it)
        } catch (e: Exception) {
            null
        }
    }

    /** Kullanıcı adı + şifre ile giriş. Hata durumunda GirisHatasi (Türkçe mesaj). */
    suspend fun giris(kullaniciAdi: String, sifre: String): Oturum {
        if (!yapilandirildi) throw GirisHatasi("Uygulama yapılandırılmamış (depo sahibi belirsiz). Yöneticinize başvurun.")
        val ad = FmKripto.kullaniciAdiNormal(kullaniciAdi)
        if (ad.isEmpty() || sifre.isEmpty()) throw GirisHatasi("Kullanıcı adı ve şifre gerekli.")
        val (kullanicilarJson, erisimJson) = try {
            Pair(
                github.acikDosya(sahip, "config/kullanicilar.json"),
                github.acikDosya(sahip, "config/erisim.enc"),
            )
        } catch (e: IOException) {
            throw GirisHatasi("İnternet bağlantısı yok. İlk giriş için internet gerekli.")
        } catch (e: HttpHatasi) {
            throw GirisHatasi("Kullanıcı listesi indirilemedi (${e.kod}).")
        }
        yerel.onbellekYaz("kullanicilar.json", kullanicilarJson)

        val cozum = try {
            withContext(Dispatchers.Default) { FmKripto.girisCoz(kullanicilarJson, erisimJson, ad, sifre) }
        } catch (e: KriptoHatasi) {
            val mesaj = when (e.message) {
                "Erişim dosyası çözülemedi" -> "Erişim dosyası çözülemedi. Yöneticinize başvurun."
                else -> e.message ?: "Kullanıcı adı veya şifre hatalı"
            }
            throw GirisHatasi(mesaj)
        }

        // Bu cihazda daha önce başka bir kullanıcı çalıştıysa onun yerel verileri silinir.
        val onceki = yerel.sonKullanici
        if (onceki != null && onceki != cozum.kullanici.kullanici) {
            yerel.hepsiniSil()
        }
        yerel.sonKullanici = cozum.kullanici.kullanici

        val o = Oturum(
            kullanici = cozum.kullanici.kullanici,
            ad = cozum.kullanici.ad,
            rol = cozum.kullanici.rol,
            k = FmKripto.b64(cozum.anahtar),
            token = cozum.erisim.token,
            veriRepo = cozum.erisim.veriRepo,
            h = cozum.hash,
        )
        oturumuSakla(o)
        return o
    }

    /**
     * Açılış kontrolü (TASARIM §3.3 adım 5):
     * - kullanıcı listeden silinmişse oturum kapatılır ve yerel veriler silinir,
     * - erisim.enc K ile çözülemezse yeniden giriş istenir,
     * - token yenilenmişse sessizce güncellenir,
     * - internet yoksa saklı oturumla devam edilir.
     */
    suspend fun baslangicKontrolu(): BaslangicSonucu {
        if (!yapilandirildi) return BaslangicSonucu.GirisGerekli(null)
        val o = saklananOturum() ?: return BaslangicSonucu.GirisGerekli(null)
        oturum = o
        try {
            val kullanicilarJson = github.acikDosya(sahip, "config/kullanicilar.json")
            val dosya = try {
                FmKripto.kullanicilarOku(kullanicilarJson)
            } catch (e: Exception) {
                null
            }
            if (dosya != null) {
                yerel.onbellekYaz("kullanicilar.json", kullanicilarJson)
                if (dosya.kullanicilar.none { it.h.equals(o.h, ignoreCase = true) }) {
                    tamCikis()
                    return BaslangicSonucu.GirisGerekli("Kullanıcı kaydınız kaldırıldı; oturum kapatıldı ve cihazdaki veriler silindi.")
                }
            }
            val erisimJson = github.acikDosya(sahip, "config/erisim.enc")
            val erisim = try {
                FmKripto.erisimCoz(FmKripto.erisimDosyasiOku(erisimJson), FmKripto.b64Coz(o.k))
            } catch (e: Exception) {
                // Anahtar değişmiş: yeniden giriş gerekli. Gönderilmemiş kayıtlar korunur.
                oturumuUnut()
                return BaslangicSonucu.GirisGerekli("Erişim anahtarları yenilendi. Lütfen yeniden giriş yapın.")
            }
            if (erisim.token != o.token || erisim.veriRepo != o.veriRepo) {
                oturumuSakla(o.copy(token = erisim.token, veriRepo = erisim.veriRepo))
            }
            return BaslangicSonucu.Hazir(oturum ?: o, cevrimdisi = false)
        } catch (e: IOException) {
            return BaslangicSonucu.Hazir(o, cevrimdisi = true)
        } catch (e: HttpHatasi) {
            // GitHub geçici hata verdi; saklı oturumla devam.
            return BaslangicSonucu.Hazir(o, cevrimdisi = true)
        }
    }

    /** Oturumu unutur, yerel kayıt kuyruğu korunur (aynı kullanıcı yeniden girince gönderilir). */
    fun oturumuUnut() {
        kasa.sil(KASA_ADI)
        oturum = null
    }

    /** Oturumu kapatır ve cihazdaki tüm verileri siler. */
    fun tamCikis() {
        kasa.hepsiniSil()
        yerel.hepsiniSil()
        oturum = null
    }

    private companion object {
        const val KASA_ADI = "oturum"
    }
}
