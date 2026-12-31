package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import tr.fmmesai.app.BuildConfig
import tr.fmmesai.app.kripto.DavetCozumu
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.GeciciSifre
import tr.fmmesai.app.kripto.GirisCozumu
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.IlkGiris
import tr.fmmesai.app.kripto.Kasa
import tr.fmmesai.app.kripto.KasaHatasi
import tr.fmmesai.app.kripto.KisiselErisim
import tr.fmmesai.app.kripto.KriptoHataTuru
import tr.fmmesai.app.kripto.KriptoHatasi
import tr.fmmesai.app.kripto.YerelHesap
import java.io.IOException
import java.time.OffsetDateTime

class GirisHatasi(mesaj: String) : Exception(mesaj)

sealed interface BaslangicSonucu {
    /** uyari: internet var ama sunucu isteği reddetti (nedeni). */
    data class Hazir(val oturum: Oturum, val cevrimdisi: Boolean, val uyari: String? = null) : BaslangicSonucu
    data class GirisGerekli(val mesaj: String?) : BaslangicSonucu
}

sealed interface GirisSonucu {
    data class Tamam(val oturum: Oturum) : GirisSonucu

    /** Geçici (sicil) şifreyle girildi: "Yeni şifre belirle" ekranı zorunlu. Oturum henüz saklanmadı. */
    class SifreBelirle(val cozum: IlkGiris) : GirisSonucu
}

/** TASARIM §3.3 (v2) giriş, şifre ve açılış akışları. */
class OturumYoneticisi(
    private val github: GitHubIstemci,
    private val ayar: AyarDeposu,
    private val kasa: Kasa,
    private val yerel: YerelDepo,
    private val hesaplar: HesapDeposu,
    val sahip: String = BuildConfig.GH_SAHIP,
    val biber: String = BuildConfig.FM_BIBER,
) {
    @Volatile
    var oturum: Oturum? = null
        private set

    val yapilandirildi: Boolean get() = sahip.isNotBlank() && sahip != "BELIRSIZ"

    fun ayarRepo(o: Oturum?): String = o?.ayarRepo?.takeIf { it.isNotBlank() } ?: ayar.varsayilanRepo(sahip)

    private fun oturumuSakla(o: Oturum) {
        try {
            kasa.yaz(KASA_ADI, fmJson.encodeToString(Oturum.serializer(), o))
        } catch (e: KasaHatasi) {
            // oturum açık kalır; uygulama kapanınca yeniden giriş gerekebilir
        }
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

    /** Kişisel depo erişimini (TASARIM §12.2) tazeler. Okunamazsa eldeki kalır; giriş ve açılış bundan etkilenmez. */
    suspend fun kisiselTazele() {
        val o = oturum?.takeIf { !it.calisan } ?: return
        val yeni = try {
            hesaplar.oku(o)?.erisim
        } catch (e: IOException) {
            return
        } catch (e: HttpHatasi) {
            return
        } catch (e: IslemHatasi) {
            return
        } catch (e: IllegalArgumentException) {
            return // JSON olmayan yanıt (ör. ağ vekilinin sayfası)
        }
        if (yeni != o.kisisel && oturum == o) oturumuSakla(o.copy(kisisel = yeni))
    }

    // ------------------------------------------------------------------ yalnız kendini gören personel (TASARIM §12.3)

    /** Yönetici eklerken kullanılan biçim: baştaki sıfırlar atılır. */
    private fun personelAdi(giris: String) = FmKripto.kullaniciAdiNormal(FmKurallari.sicilNormal(giris))

    private fun hesapAdi(kullanici: String) = "personel-" + FmKripto.kullaniciHash(kullanici)

    private fun yerelHesap(kullanici: String): YerelHesap? = kasa.oku(hesapAdi(kullanici))?.let {
        try {
            fmJson.decodeFromString(YerelHesap.serializer(), it)
        } catch (e: Exception) {
            null
        }
    }

    private fun hesabiSakla(h: YerelHesap) = kasa.yaz(hesapAdi(h.kullanici), fmJson.encodeToString(YerelHesap.serializer(), h))

    private fun calisanOturumu(h: YerelHesap, kp: ByteArray) = Oturum(
        kullanici = h.kullanici, ad = h.ad, rol = HesapKripto.ROL, k = "", token = "", veriRepo = "", h = h.pid,
        kisisel = h.erisim, kp = FmKripto.b64(kp), pid = h.pid,
    )

    private class Davet(val durum: DavetDurumu?, val sha: String?, val iptal: Boolean)

    private suspend fun davetDurumu(e: KisiselErisim, pid: String, kp: ByteArray): Davet {
        val yol = KisiselKurallari.davetYolu(pid)
        val d = github.dosyaOku(e.token, e.kisiselRepo, yol)
            ?: return Davet(null, null, iptal = github.dosyaOku(e.token, e.kisiselRepo, KisiselKurallari.iptalIsareti(pid)) != null)
        return Davet(KisiselKurallari.davetOku(kp, yol, d.icerik), d.sha, iptal = false)
    }

    private fun davetHatasi(d: Davet, cihaz: String?): String? = when {
        d.iptal -> "Bu davet iptal edilmiş veya yerine yenisi verilmiş. Yöneticinizden yeni davet isteyin."
        d.durum == null -> "Davet bulunamadı. Yöneticinizden yeni davet isteyin."
        d.durum.durum == DavetDurumu.KULLANILDI && d.durum.cihaz != cihaz ->
            "Bu davet daha önce kullanılmış. Siz kullanmadıysanız yöneticinize haber verin ve yeni davet isteyin."
        else -> null
    }

    /** "Davetim var": davet cihazda açılır, durumu denetlenir. Telefona henüz hiçbir şey yazılmaz. */
    suspend fun davetAc(mesaj: String, kullaniciAdi: String, ilkSifre: String): DavetCozumu {
        val ad = personelAdi(kullaniciAdi)
        if (ad.isEmpty() || ilkSifre.isBlank()) throw GirisHatasi("Sicil ve ilk şifre gerekli.")
        val davet = HesapKripto.davetBul(mesaj) ?: throw GirisHatasi("Davet metni eksik veya bozuk. Mesajın tamamını kopyalayın ya da kare kodu okutun.")
        val i = try {
            withContext(Dispatchers.Default) { HesapKripto.davetCoz(davet, ad, ilkSifre, biber) }
        } catch (e: KriptoHatasi) {
            throw GirisHatasi(
                if (e.tur == KriptoHataTuru.BIBER_YOK) girisMesaji(e)
                else "Davet açılamadı: sicil veya ilk şifre hatalı ya da davet size ait değil."
            )
        }
        if (HesapKripto.davetSuresiDoldu(i, OffsetDateTime.now())) throw GirisHatasi("Davetin süresi dolmuş (7 gün). Yöneticinizden yeni davet isteyin.")
        val cihaz = FmKripto.hex(FmKripto.rastgeleBayt(8))
        val d = try {
            davetDurumu(KisiselErisim(i.token, i.kisiselRepo), i.pid, FmKripto.b64Coz(i.kp))
        } catch (e: IOException) {
            throw GirisHatasi("İnternet bağlantısı yok. İlk giriş için internet gerekli.")
        } catch (e: HttpHatasi) {
            throw GirisHatasi(
                if (e.kod == 401) "Bu davet artık geçerli değil. Yöneticinizden yeni davet isteyin."
                else "Davet denetlenemedi (${e.kod}). Biraz sonra yeniden deneyin."
            )
        }
        davetHatasi(d, cihaz)?.let { throw GirisHatasi(it) }
        return DavetCozumu(ad, d.durum!!.ad, i, cihaz)
    }

    /** Daveti "kullanıldı" yapar (iki telefondan yalnız biri başarır), sonra hesabı telefona yazar. */
    private suspend fun davetTamamla(c: DavetCozumu, yeniSifre: String): Oturum {
        val e = KisiselErisim(c.icerik.token, c.icerik.kisiselRepo)
        val kp = FmKripto.b64Coz(c.icerik.kp)
        val yol = KisiselKurallari.davetYolu(c.icerik.pid)
        if (HesapKripto.davetSuresiDoldu(c.icerik, OffsetDateTime.now())) throw IslemHatasi("Davetin süresi doldu. Yöneticinizden yeni davet isteyin.")
        val h = withContext(Dispatchers.Default) { HesapKripto.yerelHesap(c.kullanici, c.ad, c.icerik.pid, e, kp, yeniSifre) }
        // Yazma başladıktan sonra yarıda kesilmez (ör. geri tuşu): davet yanar ama hesap telefona yazılmazdı.
        return withContext(NonCancellable) {
            var token = e.token
            yaz("Yanıt alınamadı. Bu ekrandan çıkmadan yeniden deneyin.") {
                var deneme = 0
                while (true) {
                    val d = davetDurumu(e, c.icerik.pid, kp)
                    davetHatasi(d, c.cihaz)?.let { throw IslemHatasi(it) }
                    d.durum!!.token?.takeIf { it.isNotBlank() }?.let { token = it } // davet beklerken yenilenmiş
                    if (d.durum.durum == DavetDurumu.KULLANILDI) break // önceki denemede yazılmış, yanıtı kaybolmuş
                    val yeni = d.durum.copy(durum = DavetDurumu.KULLANILDI, cihaz = c.cihaz, zaman = FmKurallari.simdi())
                    try {
                        github.dosyaYaz(e.token, e.kisiselRepo, yol, KisiselKurallari.davetZarfla(kp, yol, yeni), d.sha, "davet")
                        break
                    } catch (ex: CakismaHatasi) {
                        if (++deneme > 4) throw ex
                    }
                }
            }
            yerel.hepsiniSil()
            yerel.sonKullanici = calisanKimligi(c.kullanici)
            val son = h.copy(erisim = e.copy(token = token))
            try {
                hesabiSakla(son)
            } catch (ex: KasaHatasi) {
                throw IslemHatasi("Hesap telefona yazılamadı; depolama dolu olabilir. Yer açıp bu ekrandan çıkmadan yeniden deneyin.")
            }
            calisanOturumu(son, kp).also { oturumuSakla(it) }
        }
    }

    private fun calisanKimligi(kullanici: String) = "${HesapKripto.ROL}:$kullanici"

    /** Bu telefondaki personel hesabıyla giriş (çevrimdışı da olur). Hesap yoksa veya şifre uymuyorsa null. */
    private suspend fun yerelGiris(ad: String, sifre: String): GirisSonucu? {
        val h = yerelHesap(ad) ?: return null
        val kp = withContext(Dispatchers.Default) { HesapKripto.yerelAc(h, sifre) } ?: return null
        yerelSahibi(calisanKimligi(ad))
        oturumuSakla(calisanOturumu(h, kp))
        return when (val s = calisanBaslangici(oturum!!)) {
            is BaslangicSonucu.Hazir -> GirisSonucu.Tamam(s.oturum)
            is BaslangicSonucu.GirisGerekli -> throw GirisHatasi(s.mesaj ?: "Yeniden giriş yapın.")
        }
    }

    private suspend fun calisanBaslangici(ilk: Oturum): BaslangicSonucu {
        var o = ilk
        val e = o.kisisel
        val kp = try {
            FmKripto.b64Coz(o.kp.orEmpty()).takeIf { it.size == 32 }
        } catch (ex: Exception) {
            null
        }
        val pid = o.pid
        if (e == null || kp == null || pid.isNullOrEmpty()) {
            oturumuUnut()
            return BaslangicSonucu.GirisGerekli(null)
        }
        return try {
            val d = davetDurumu(e, pid, kp)
            if (d.iptal) {
                tamCikis()
                kasa.sil(hesapAdi(o.kullanici))
                return BaslangicSonucu.GirisGerekli(
                    "Bu telefondaki personel hesabı kapatıldı: size yeni davet verilmiş ya da yetkiniz değişmiş olabilir. Yöneticinize başvurun."
                )
            }
            d.durum?.let { s ->
                val yeni = o.copy(ad = s.ad, kisisel = e.copy(token = s.token?.takeIf { it.isNotBlank() } ?: e.token))
                if (yeni != o) {
                    o = yeni
                    oturumuSakla(o)
                    yerelHesap(o.kullanici)?.let {
                        try {
                            hesabiSakla(it.copy(ad = o.ad, erisim = o.kisisel!!))
                        } catch (ex: KasaHatasi) {
                            // bir sonraki açılışta yeniden denenir
                        }
                    }
                }
            }
            BaslangicSonucu.Hazir(o, cevrimdisi = false)
        } catch (ex: IOException) {
            BaslangicSonucu.Hazir(o, cevrimdisi = true)
        } catch (ex: HttpHatasi) {
            BaslangicSonucu.Hazir(
                o, cevrimdisi = true,
                uyari = if (ex.kod == 401) "Erişim süresi dolmuş; kayıtlı liste gösteriliyor. Yöneticinizden yeni davet isteyin."
                else "Sunucuya erişilemedi (${ex.kod}); kayıtlı liste gösteriliyor.",
            )
        } catch (ex: IllegalArgumentException) { // JSON olmayan yanıt (ör. ağ vekilinin sayfası)
            BaslangicSonucu.Hazir(o, cevrimdisi = true, uyari = "Sunucudan beklenmeyen yanıt geldi; kayıtlı liste gösteriliyor.")
        }
    }

    /** Uygulama açıkken: bu telefondaki personel hesabı kapatıldıysa oturum ve veriler silinir, gösterilecek ileti döner. */
    suspend fun calisanDenetle(): String? {
        val o = oturum?.takeIf { it.calisan } ?: return null
        return (calisanBaslangici(o) as? BaslangicSonucu.GirisGerekli)?.let { it.mesaj ?: "Yeniden giriş yapın." }
    }

    /** Cihazda başka bir kullanıcının veya aynı kişinin başka yetkisinin verisi varsa silinir. */
    private fun yerelSahibi(kimlik: String) {
        val onceki = yerel.sonKullanici
        if (onceki != kimlik) yerel.hepsiniSil()
        yerel.sonKullanici = kimlik
    }

    /** Kullanıcı adı + şifre ile giriş (TASARIM §3.3 adım 1-4). Hata durumunda GirisHatasi (Türkçe mesaj). */
    suspend fun giris(kullaniciAdi: String, sifre: String): GirisSonucu {
        if (!yapilandirildi) throw GirisHatasi("Uygulama yapılandırılmamış (depo sahibi belirsiz). Yöneticinize başvurun.")
        val ad = FmKripto.kullaniciAdiNormal(kullaniciAdi)
        if (ad.isEmpty() || sifre.isEmpty()) throw GirisHatasi("Kullanıcı adı ve şifre gerekli.")
        val personel = personelAdi(kullaniciAdi)
        yerelGiris(personel, sifre)?.let { return it }
        val telefonda = yerelHesap(personel) != null
        // Personel ilk şifresini davetsiz deniyor olabilir.
        fun iletisi(e: KriptoHatasi) = girisMesaji(e) +
            if (e.tur == KriptoHataTuru.HATALI_SIFRE && sifre.trim() == GeciciSifre.uret(ad)) ". Size davet verildiyse \"Davetim var\" düğmesini kullanın." else ""
        val repo = ayar.varsayilanRepo(sahip)
        val (kj, ej) = try {
            Pair(
                ayar.acikOku(repo, "kullanicilar.json") ?: throw GirisHatasi("Kullanıcı listesi bulunamadı. Yöneticinize başvurun."),
                ayar.acikOku(repo, "erisim.enc") ?: throw GirisHatasi("Erişim dosyası bulunamadı. Yöneticinize başvurun."),
            )
        } catch (e: IOException) {
            throw GirisHatasi(if (telefonda) "Kullanıcı adı veya şifre hatalı" else "İnternet bağlantısı yok. Giriş için internet gerekli.")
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
            if (taze == null) throw GirisHatasi(iletisi(e))
            try {
                coz(taze.first, taze.second, ad, sifre)
            } catch (e2: KriptoHatasi) {
                throw GirisHatasi(iletisi(e2))
            }
        }

        yerelSahibi(cozum.kullanici)
        kasa.sil(hesapAdi(cozum.kullanici)) // artık amir/yönetici: telefonda kalmış personel hesabı geçersiz

        if (cozum.gecici) return GirisSonucu.SifreBelirle(cozum)
        oturumuSakla(oturumOlustur(cozum))
        kisiselTazele()
        return GirisSonucu.Tamam(oturum!!)
    }

    /** İlk giriş / sıfırlama sonrası zorunlu yeni şifre (TASARIM §3.3 adım 2). */
    suspend fun yeniSifreBelirle(cozum: IlkGiris, yeniSifre: String): Oturum {
        AyarKurallari.sifreKuraliHatasi(yeniSifre, cozum.kullanici)?.let { throw IslemHatasi(it) }
        return when (cozum) {
            is DavetCozumu -> davetTamamla(cozum, yeniSifre)
            is GirisCozumu -> amirSifreBelirle(cozum, yeniSifre)
            else -> throw IslemHatasi("Yeniden giriş yapın.")
        }
    }

    /** Personelin şifresi yalnız bu telefondadır (§12.3). */
    private suspend fun calisanSifreDegistir(o: Oturum, eskiSifre: String, yeniSifre: String) {
        val h = yerelHesap(o.kullanici) ?: throw IslemHatasi("Bu telefondaki hesap okunamadı. Yöneticinizden yeni davet isteyin.")
        withContext(Dispatchers.Default) {
            val kp = HesapKripto.yerelAc(h, eskiSifre) ?: throw IslemHatasi("Mevcut şifre hatalı.")
            try {
                hesabiSakla(HesapKripto.yerelHesap(h.kullanici, h.ad, h.pid, h.erisim, kp, yeniSifre))
            } catch (e: KasaHatasi) {
                throw IslemHatasi("Şifre kaydedilemedi. ${e.message}")
            }
        }
    }

    private suspend fun amirSifreBelirle(cozum: GirisCozumu, yeniSifre: String): Oturum {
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
        oturumuSakla(oturumOlustur(cozum))
        kisiselTazele()
        return oturum!!
    }

    /** Ayarlar → Şifre değiştir (TASARIM §3.3 adım 6). */
    suspend fun sifreDegistir(eskiSifre: String, yeniSifre: String) {
        val o = oturum ?: throw IslemHatasi("Oturum açık değil.")
        AyarKurallari.sifreKuraliHatasi(yeniSifre, o.kullanici)?.let { throw IslemHatasi(it) }
        if (eskiSifre == yeniSifre) throw IslemHatasi("Yeni şifre eskisiyle aynı olamaz.")
        if (o.calisan) return calisanSifreDegistir(o, eskiSifre, yeniSifre)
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
    private suspend fun yaz(agIletisi: String = "İnternet bağlantısı yok. Şifre işlemi için internet gerekli.", blok: suspend () -> Unit) {
        try {
            blok()
        } catch (e: IslemHatasi) {
            throw e
        } catch (e: IOException) {
            throw IslemHatasi(agIletisi)
        } catch (e: HttpHatasi) {
            throw IslemHatasi("Şifre kaydedilemedi: ${e.message}")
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
        if (o.calisan) return calisanBaslangici(o)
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
                    return BaslangicSonucu.GirisGerekli("Kullanıcı kaydınız kaldırıldı veya yetkiniz değişti; oturum kapatıldı ve cihazdaki veriler silindi.")
                }
                if (kayit.gecici) {
                    oturumuUnut()
                    return BaslangicSonucu.GirisGerekli(SIFIRLANDI)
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
            kisiselTazele()
            return BaslangicSonucu.Hazir(oturum ?: o, cevrimdisi = false)
        } catch (e: IOException) {
            return BaslangicSonucu.Hazir(o, cevrimdisi = true)
        } catch (e: HttpHatasi) {
            // GitHub geçici hata verdi; saklı oturumla devam.
            return BaslangicSonucu.Hazir(o, cevrimdisi = true, uyari = "Sunucuya erişilemedi (${e.kod}); kayıtlı verilerle çalışılıyor.")
        }
    }

    /** Oturumu unutur, yerel kayıt kuyruğu korunur (aynı kullanıcı yeniden girince gönderilir). */
    fun oturumuUnut() {
        kasa.sil(KASA_ADI)
        oturum = null
    }

    /** Oturumu kapatır ve cihazdaki tüm verileri siler. Personelin şifresiyle kilitli hesabı kalır (yeniden girebilsin). */
    fun tamCikis() {
        oturum = null // önce: süren isteklerin yanıtı artık yazılmaz
        kasa.sil(KASA_ADI)
        yerel.hepsiniSil()
    }

    private companion object {
        const val KASA_ADI = "oturum"
        const val SIFIRLANDI =
            "Şifreniz sıfırlandı. Kullanıcı adınız ve yöneticinizin verdiği geçici şifreyle giriş yapıp yeni şifre belirleyin."
    }
}
