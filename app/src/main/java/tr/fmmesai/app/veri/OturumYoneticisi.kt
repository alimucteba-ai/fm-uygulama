package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.fmmesai.app.BuildConfig
import tr.fmmesai.app.kripto.CihazKasasi
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.GirisCozumu
import tr.fmmesai.app.kripto.KriptoHataTuru
import tr.fmmesai.app.kripto.KriptoHatasi
import java.io.IOException
import java.time.OffsetDateTime

class GirisHatasi(mesaj: String) : Exception(mesaj)

sealed interface BaslangicSonucu {
    data class Hazir(val oturum: Oturum, val cevrimdisi: Boolean) : BaslangicSonucu
    data class GirisGerekli(val mesaj: String?) : BaslangicSonucu
}

sealed interface GirisSonucu {
    data class Tamam(val oturum: Oturum) : GirisSonucu

    /** Geçici (sicil) şifreyle girildi: "Yeni şifre belirle" ekranı zorunlu. Oturum henüz saklanmadı. */
    class SifreBelirle(val cozum: GirisCozumu) : GirisSonucu
}

/** TASARIM §3.3 (v2) giriş, şifre ve açılış akışları. */
class OturumYoneticisi(
    private val github: GitHubIstemci,
    private val ayar: AyarDeposu,
    private val kasa: CihazKasasi,
    private val yerel: YerelDepo,
) {
    @Volatile
    var oturum: Oturum? = null
        private set

    val sahip: String get() = BuildConfig.GH_SAHIP
    val biber: String get() = BuildConfig.FM_BIBER

    val yapilandirildi: Boolean get() = sahip.isNotBlank() && sahip != "BELIRSIZ"

    fun ayarRepo(o: Oturum?): String = o?.ayarRepo?.takeIf { it.isNotBlank() } ?: ayar.varsayilanRepo(sahip)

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

    private fun girisMesaji(e: KriptoHatasi): String = when (e.tur) {
        KriptoHataTuru.HATALI_SIFRE -> "Kullanıcı adı veya şifre hatalı"
        KriptoHataTuru.SURESI_DOLDU -> "Geçici şifrenin süresi doldu, yöneticinize şifre sıfırlatın."
        KriptoHataTuru.BIBER_YOK -> "Bu uygulama sürümü geçici şifreyle girişi desteklemiyor (yapılandırma eksik). Yöneticinize başvurun."
        KriptoHataTuru.ERISIM -> "Erişim dosyası çözülemedi. Yöneticinize başvurun."
        KriptoHataTuru.LISTE -> "Kullanıcı listesi okunamadı. Yöneticinize başvurun."
        KriptoHataTuru.ANAHTAR -> "Kullanıcı bilgisi çözülemedi. Yöneticinize başvurun."
    }

    private suspend fun coz(kj: String, ej: String, ad: String, sifre: String): GirisCozumu =
        withContext(Dispatchers.Default) { FmKripto.girisCoz(kj, ej, ad, sifre, biber, OffsetDateTime.now()) }

    private fun oturumOlustur(c: GirisCozumu): Oturum = Oturum(
        kullanici = c.kullanici,
        ad = c.ad,
        rol = c.rol,
        k = FmKripto.b64(c.anahtar),
        token = c.erisim.token,
        veriRepo = c.erisim.veriRepo,
        h = c.hash,
        ayarRepo = c.erisim.ayarRepo?.takeIf { it.isNotBlank() } ?: ayar.varsayilanRepo(sahip),
        metaYerleske = YerleskeKurallari.normal(c.yerleske),
    )

    /** Kullanıcı adı + şifre ile giriş (TASARIM §3.3 adım 1-4). Hata durumunda GirisHatasi (Türkçe mesaj). */
    suspend fun giris(kullaniciAdi: String, sifre: String): GirisSonucu {
        if (!yapilandirildi) throw GirisHatasi("Uygulama yapılandırılmamış (depo sahibi belirsiz). Yöneticinize başvurun.")
        val ad = FmKripto.kullaniciAdiNormal(kullaniciAdi)
        if (ad.isEmpty() || sifre.isEmpty()) throw GirisHatasi("Kullanıcı adı ve şifre gerekli.")
        val repo = ayar.varsayilanRepo(sahip)
        val (kj, ej) = try {
            Pair(
                ayar.acikOku(repo, "kullanicilar.json") ?: throw GirisHatasi("Kullanıcı listesi bulunamadı. Yöneticinize başvurun."),
                ayar.acikOku(repo, "erisim.enc") ?: throw GirisHatasi("Erişim dosyası bulunamadı. Yöneticinize başvurun."),
            )
        } catch (e: IOException) {
            throw GirisHatasi("İnternet bağlantısı yok. Giriş için internet gerekli.")
        } catch (e: HttpHatasi) {
            throw GirisHatasi("Kullanıcı listesi indirilemedi (${e.kod}).")
        }
        yerel.onbellekYaz("kullanicilar.json", kj)

        val cozum = try {
            coz(kj, ej, ad, sifre)
        } catch (e: KriptoHatasi) {
            // Raw önbelleği gecikmiş olabilir (yeni eklenen / sıfırlanan kullanıcı): API'den taze veriyle bir kez daha dene.
            val taze = if (e.tur == KriptoHataTuru.HATALI_SIFRE || e.tur == KriptoHataTuru.ERISIM) {
                try {
                    val kj2 = github.apiHamDosya(repo, "kullanicilar.json", null)
                    val ej2 = github.apiHamDosya(repo, "erisim.enc", null)
                    if (kj2 != null && ej2 != null && (kj2 != kj || ej2 != ej)) Pair(kj2, ej2) else null
                } catch (ex: Exception) {
                    null
                }
            } else {
                null
            }
            if (taze == null) throw GirisHatasi(girisMesaji(e))
            try {
                coz(taze.first, taze.second, ad, sifre)
            } catch (e2: KriptoHatasi) {
                throw GirisHatasi(girisMesaji(e2))
            }
        }

        // Bu cihazda daha önce başka bir kullanıcı çalıştıysa onun yerel verileri silinir.
        val onceki = yerel.sonKullanici
        if (onceki != null && onceki != cozum.kullanici) {
            yerel.hepsiniSil()
        }
        yerel.sonKullanici = cozum.kullanici

        if (cozum.gecici) return GirisSonucu.SifreBelirle(cozum)
        val o = oturumOlustur(cozum)
        oturumuSakla(o)
        return GirisSonucu.Tamam(o)
    }

    /** İlk giriş / sıfırlama sonrası zorunlu yeni şifre (TASARIM §3.3 adım 2). */
    suspend fun yeniSifreBelirle(cozum: GirisCozumu, yeniSifre: String): Oturum {
        AyarKurallari.sifreKuraliHatasi(yeniSifre, cozum.kullanici)?.let { throw IslemHatasi(it) }
        val repo = cozum.erisim.ayarRepo?.takeIf { it.isNotBlank() } ?: ayar.varsayilanRepo(sahip)
        yaz {
            ayar.kullaniciGuncelle(cozum.erisim.token, repo, "ayar: sifre-belirle ${cozum.kullanici}", cozum.hash) { dosya ->
                val mevcut = dosya.kullanicilar.firstOrNull { it.h.equals(cozum.hash, ignoreCase = true) }
                    ?: throw IslemHatasi("Kullanıcı kaydınız bulunamadı. Yöneticinize başvurun.")
                if (!mevcut.gecici || mevcut.ct != cozum.kayit.ct) {
                    throw IslemHatasi("Kaydınız bu sırada değişti. Lütfen yeniden giriş yapın.")
                }
                FmKripto.kaliciKayit(mevcut, cozum.kullanici, cozum.anahtar, yeniSifre, OffsetDateTime.now())
            }
        }
        val o = oturumOlustur(cozum)
        oturumuSakla(o)
        return o
    }

    /** Ayarlar → Şifre değiştir (TASARIM §3.3 adım 6). */
    suspend fun sifreDegistir(eskiSifre: String, yeniSifre: String) {
        val o = oturum ?: throw IslemHatasi("Oturum açık değil.")
        AyarKurallari.sifreKuraliHatasi(yeniSifre, o.kullanici)?.let { throw IslemHatasi(it) }
        if (eskiSifre == yeniSifre) throw IslemHatasi("Yeni şifre eskisiyle aynı olamaz.")
        val k = FmKripto.b64Coz(o.k)
        yaz {
            ayar.kullaniciGuncelle(o.token, ayarRepo(o), "ayar: sifre-degistir ${o.kullanici}", o.h) { dosya ->
                val mevcut = dosya.kullanicilar.firstOrNull { it.h.equals(o.h, ignoreCase = true) }
                    ?: throw IslemHatasi("Kullanıcı kaydınız bulunamadı.")
                if (mevcut.gecici) throw IslemHatasi("Şifreniz sıfırlanmış. Oturumu kapatıp geçici şifreyle giriş yapın.")
                val bilgi = try {
                    FmKripto.kullaniciCoz(mevcut, eskiSifre, biber, OffsetDateTime.now())
                } catch (e: KriptoHatasi) {
                    throw IslemHatasi("Mevcut şifre hatalı.")
                }
                if (bilgi.k != o.k) throw IslemHatasi("Erişim anahtarları yenilenmiş. Oturumu kapatıp yeniden giriş yapın.")
                FmKripto.kaliciKayit(mevcut, o.kullanici, k, yeniSifre, OffsetDateTime.now())
            }
        }
    }

    /** Yazma hatalarını kullanıcı mesajına çevirir. */
    private suspend fun yaz(blok: suspend () -> Unit) {
        try {
            blok()
        } catch (e: IslemHatasi) {
            throw e
        } catch (e: IOException) {
            throw IslemHatasi("İnternet bağlantısı yok. Şifre işlemi için internet gerekli.")
        } catch (e: HttpHatasi) {
            throw IslemHatasi("Ayar deposuna yazılamadı: ${e.message}")
        }
    }

    /**
     * Açılış kontrolü (TASARIM §3.3 adım 5):
     * - kayıt silinmişse oturum kapatılır ve yerel veriler silinir,
     * - kayıt geçiciye dönmüşse (şifre sıfırlandı) oturum kapatılır, ilk giriş akışı başlar,
     * - meta veya erisim.enc cihazdaki K ile çözülemezse (anahtar yenilendi) yeniden giriş istenir,
     * - rol/ad meta'dan, token erisim.enc'ten güncellenir,
     * - internet yoksa saklı oturumla devam edilir.
     */
    suspend fun baslangicKontrolu(): BaslangicSonucu {
        if (!yapilandirildi) return BaslangicSonucu.GirisGerekli(null)
        var o = saklananOturum() ?: return BaslangicSonucu.GirisGerekli(null)
        oturum = o
        val k = try {
            FmKripto.b64Coz(o.k)
        } catch (e: Exception) {
            oturumuUnut()
            return BaslangicSonucu.GirisGerekli(null)
        }
        try {
            val repo = ayarRepo(o)
            val kj = ayar.tazeOku(repo, "kullanicilar.json", o.token)
            val dosya = kj?.let {
                try {
                    FmKripto.kullanicilarOku(it)
                } catch (e: Exception) {
                    null
                }
            }
            if (dosya != null && kj != null) {
                yerel.onbellekYaz("kullanicilar.json", kj)
                val kayit = dosya.kullanicilar.firstOrNull { it.h.equals(o.h, ignoreCase = true) }
                if (kayit == null) {
                    tamCikis()
                    return BaslangicSonucu.GirisGerekli("Kullanıcı kaydınız kaldırıldı; oturum kapatıldı ve cihazdaki veriler silindi.")
                }
                if (kayit.gecici) {
                    oturumuUnut()
                    return BaslangicSonucu.GirisGerekli(
                        "Şifreniz sıfırlandı. Kullanıcı adınız ve yöneticinizin verdiği geçici şifreyle giriş yapıp yeni şifre belirleyin."
                    )
                }
                val meta = try {
                    FmKripto.metaCoz(kayit, k)
                } catch (e: KriptoHatasi) {
                    oturumuUnut()
                    return BaslangicSonucu.GirisGerekli("Erişim anahtarları yenilendi. Lütfen yeniden giriş yapın.")
                }
                val metaYerleske = YerleskeKurallari.normal(meta?.yerleske)
                if (meta != null && (meta.rol != o.rol || meta.ad != o.ad || metaYerleske != o.metaYerleske)) {
                    o = o.copy(rol = meta.rol, ad = meta.ad, metaYerleske = metaYerleske)
                    oturumuSakla(o)
                }
            }
            val ej = ayar.tazeOku(repo, "erisim.enc", o.token)
            if (ej != null) {
                val erisim = try {
                    FmKripto.erisimCoz(FmKripto.erisimDosyasiOku(ej), k)
                } catch (e: Exception) {
                    oturumuUnut()
                    return BaslangicSonucu.GirisGerekli("Erişim anahtarları yenilendi. Lütfen yeniden giriş yapın.")
                }
                val yeniAyar = erisim.ayarRepo?.takeIf { it.isNotBlank() } ?: repo
                if (erisim.token != o.token || erisim.veriRepo != o.veriRepo || yeniAyar != o.ayarRepo) {
                    o = o.copy(token = erisim.token, veriRepo = erisim.veriRepo, ayarRepo = yeniAyar)
                    oturumuSakla(o)
                }
            }
            return BaslangicSonucu.Hazir(o, cevrimdisi = false)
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
