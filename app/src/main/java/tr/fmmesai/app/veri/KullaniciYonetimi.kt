package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.fmmesai.app.kripto.DavetIcerigi
import tr.fmmesai.app.kripto.EskiAnahtar
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.GeciciSifre
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.KisiselErisim
import tr.fmmesai.app.kripto.KullaniciKaydi
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.veri.AyarKurallari.KullaniciSatiri
import java.io.IOException
import java.time.OffsetDateTime

/** Ekleme / sıfırlama sonucu: yöneticiye gösterilecek kullanıcı adı ve geçici şifre. davet: yalnız personel hesabında (§12.3). */
data class GeciciGiris(val kullanici: String, val geciciSifre: String, val davet: String? = null)

/**
 * Yönetici "Kullanıcılar" işlemleri (TASARIM §3.4). Tüm yazmalar fm-ayar'a tek commit'lik geçmişle (§3.5).
 * Korumalar yazma anında taze veriyle yeniden denetlenir.
 */
class KullaniciYonetimi(
    private val ayar: AyarDeposu,
    private val oy: OturumYoneticisi,
    private val hesaplar: HesapDeposu,
    private val kisisel: KisiselDepo,
) {
    private fun yonetici(): Oturum {
        val o = oy.oturum ?: throw IslemHatasi("Oturum açık değil.")
        if (!o.yonetici) throw IslemHatasi("Bu işlem yalnızca yöneticiler içindir.")
        return o
    }

    /** Kişisel depo erişimi tazelenmiş oturum (PC'den yeni kurulmuş veya token'ı yenilenmiş olabilir). */
    private suspend fun tazeYonetici(): Oturum {
        yonetici()
        oy.kisiselTazele()
        return yonetici()
    }

    private fun anahtar(o: Oturum): ByteArray = FmKripto.b64Coz(o.k)

    private suspend fun <T> agla(blok: suspend () -> T): T = try {
        blok()
    } catch (e: IslemHatasi) {
        throw e
    } catch (e: IOException) {
        throw IslemHatasi("İnternet bağlantısı yok.")
    } catch (e: HttpHatasi) {
        throw IslemHatasi("Ayar deposuna erişilemedi: ${e.message}")
    }

    /** Personel hesapları okunamadıysa son listelemenin uyarısı; amir/yönetici satırları yine gösterilir (§12.9). */
    var personelUyarisi: String? = null
        private set

    suspend fun listele(): List<KullaniciSatiri> = agla {
        val o = tazeYonetici()
        val metin = ayar.tazeOku(oy.ayarRepo(o), "kullanicilar.json", o.token)
            ?: throw IslemHatasi("Kullanıcı listesi bulunamadı.")
        val dosya = try {
            FmKripto.kullanicilarOku(metin)
        } catch (e: Exception) {
            throw IslemHatasi("Kullanıcı listesi okunamadı.")
        }
        personelUyarisi = null
        val simdi = OffsetDateTime.now()
        val personelSatirlari = personelSatirlari(o, simdi)
        withContext(Dispatchers.Default) {
            AyarKurallari.satirSirasi(AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, anahtar(o), simdi) + personelSatirlari)
        }
    }

    /** Personel satırları okunamasa da amir/yönetici satırları gösterilir; nedeni personelUyarisi'nda. */
    private suspend fun personelSatirlari(o: Oturum, simdi: OffsetDateTime): List<KullaniciSatiri> {
        val l = try {
            hesaplar.oku(o) ?: return emptyList()
        } catch (e: IslemHatasi) {
            personelUyarisi = "Personel hesapları gösterilemiyor: ${e.message}"
            return emptyList()
        } catch (e: HttpHatasi) {
            personelUyarisi = "Personel hesapları gösterilemiyor: ${e.message}"
            return emptyList()
        } catch (e: IOException) {
            personelUyarisi = "Personel hesapları gösterilemiyor: bağlantı kurulamadı."
            return emptyList()
        } catch (e: IllegalArgumentException) {
            personelUyarisi = "Personel hesapları gösterilemiyor: sunucudan beklenmeyen yanıt geldi."
            return emptyList()
        }
        if (l.okunamayan > 0) personelUyarisi = "${l.okunamayan} personel hesabı okunamadı; PC'den onarılmalı."
        val d = try {
            kisisel.davetDurumlari(l.metalar)
        } catch (e: HttpHatasi) {
            personelUyarisi = "Davet durumları okunamadı: ${e.message}"
            null
        } catch (e: IOException) {
            personelUyarisi = "Davet durumları okunamadı: bağlantı kurulamadı."
            null
        } catch (e: IllegalArgumentException) {
            personelUyarisi = "Davet durumları okunamadı: sunucudan beklenmeyen yanıt geldi."
            null
        }
        return AyarKurallari.calisanSatirlari(l.metalar, d, simdi)
    }

    // ------------------------------------------------------------------ yalnız kendini gören personel (TASARIM §12)

    private fun kisiselErisim(o: Oturum): KisiselErisim = o.kisisel
        ?: throw IslemHatasi("Kişisel depo kurulmadı. \"Personel (yalnız kendini görür)\" hesabı için önce PC'den kurulum yapılmalı.")

    private suspend fun amirKaydi(o: Oturum, kullanici: String): KullaniciKaydi? {
        val metin = ayar.tazeOku(oy.ayarRepo(o), "kullanicilar.json", o.token) ?: throw IslemHatasi("Kullanıcı listesi bulunamadı.")
        val h = FmKripto.kullaniciHash(kullanici)
        return FmKripto.kullanicilarOku(metin).kullanicilar.firstOrNull { it.h.equals(h, ignoreCase = true) }
    }

    private fun ayniKisi(m: HesapMeta, kullanici: String) =
        FmKripto.kullaniciAdiNormal(FmKurallari.sicilNormal(m.kullanici)) == FmKripto.kullaniciAdiNormal(FmKurallari.sicilNormal(kullanici))

    private enum class Hesap { YENI, VAR, FARKETMEZ }

    /**
     * Yeni davet (§12.3): yeni anahtar ve klasör, 7 gün. Önce hesap listesi, sonra kişisel depo yazılır; ikincisi olmazsa
     * davet gösterilmez ve kişinin önceki hesabı çalışmayı sürdürür. Döndükten sonra önceki davet ve telefon geçersizdir.
     */
    private suspend fun davetUret(o: Oturum, kullaniciAdi: String, ad: String, yerleske: String?, kosul: Hesap): GeciciGiris {
        val kullanici = FmKurallari.sicilNormal(kullaniciAdi) // girişte de baştaki sıfırlar atılır
        val e = kisiselErisim(o)
        val son = OffsetDateTime.now().plusDays(FmKripto.GECICI_GUN)
        val kp = FmKripto.b64(HesapKripto.yeniKp())
        val pid = HesapKripto.yeniPid()
        var meta: HesapMeta? = null
        // Kişisel depo yazılamayacaksa (bağlantı, yetki) hiçbir şey değişmeden durulur.
        val dosyalar = try {
            kisisel.dosyalar()
        } catch (ex: IOException) {
            throw IslemHatasi("Davet hazırlanamadı: İnternet bağlantısı yok. Hiçbir şey değişmedi.")
        } catch (ex: HttpHatasi) {
            throw IslemHatasi("Davet hazırlanamadı: ${ex.message}. Hiçbir şey değişmedi.")
        }
        hesaplar.guncelle(o, if (kosul == Hesap.VAR) "hesap: davet" else "hesap: ekle") { l ->
            // Yazma işlenmiş, yanıtı kaybolmuş ve istek yeniden gönderilmişse kayıt zaten listededir.
            l.firstOrNull { it.pid == pid }?.let { meta = it; return@guncelle l }
            val eski = l.firstOrNull { ayniKisi(it, kullanici) }
            if (eski != null && kosul == Hesap.YENI) throw IslemHatasi("Bu sicil için kullanıcı zaten var. Listeden \"Yeni davet\" verin.")
            if (eski == null && kosul == Hesap.VAR) throw IslemHatasi("Kullanıcı bulunamadı (başka biri silmiş olabilir).")
            val yeni = HesapMeta(
                kullanici, eski?.ad ?: ad.trim(), kp = kp, pid = pid,
                yerleske = if (eski != null) eski.yerleske else YerleskeKurallari.normal(yerleske),
                davetSon = FmKripto.zamanMetni(son),
                // Dosyası olan (çalışan telefon) hiç listeden düşmesin diye öne alınır. Kapatılmışlar da kalır:
                // amirin bekleyen kabulü, yeni klasöre taşınmış talebi eski pid'den bulur.
                eski = eski?.let { listOf(EskiAnahtar(it.pid, it.kp)) + it.eski }.orEmpty()
                    .sortedByDescending { e -> dosyalar.any { KisiselKurallari.kisininDosyasiMi(it, e.pid) } }
                    .take(ESKI_AZAMI),
            )
            meta = yeni
            l.filterNot { ayniKisi(it, kullanici) } + yeni
        }
        try {
            kisisel.davetYaz(meta!!)
        } catch (ex: IOException) {
            throw IslemHatasi("Davet hazırlanamadı: bağlantı koptu. Kişinin önceki telefonu kapanmış olabilir; listeden hemen \"Yeni davet\" verin.")
        } catch (ex: HttpHatasi) {
            throw IslemHatasi("Davet hazırlanamadı: ${ex.message}. Listeden \"Yeni davet\" verin.")
        }
        val ilkSifre = GeciciSifre.uret(kullanici)
        val icerik = DavetIcerigi(pid, kp, e.token, e.kisiselRepo, son.toEpochSecond())
        val davet = withContext(Dispatchers.Default) { HesapKripto.davetOlustur(kullanici, ilkSifre, icerik, oy.biber) }
        return GeciciGiris(kullanici, ilkSifre, davet)
    }

    /** Önce telefon ve dosyalar kapanır (iptal işareti), sonra kayıt listeden çıkar; yarıda kalırsa yeniden silinir (§12.8). */
    private suspend fun calisanSil(o: Oturum, pid: String) {
        kisiselErisim(o)
        val m = hesaplar.oku(o)?.metalar?.firstOrNull { it.pid == pid } ?: throw IslemHatasi("Kullanıcı bulunamadı (başka biri değiştirmiş olabilir). Listeyi yenileyin.")
        kisisel.kapat(m)
        hesaplar.guncelle(o, "hesap: sil") { l ->
            if (l.none { it.pid == pid } && l.any { ayniKisi(it, m.kullanici) }) {
                throw IslemHatasi("Bu kişiye bu sırada yeni davet verilmiş; kişi silinmedi. Listeyi yenileyip yeniden silin.")
            }
            l.filterNot { it.pid == pid }
        }
    }

    /** Yetki değişimi iki hesap dosyası arasında: önce yeni hesap açılır, sonra eskisi silinir (§12.8). */
    private suspend fun hesapTasi(o: Oturum, satir: KullaniciSatiri, yeniRol: String): GeciciGiris? {
        kisiselErisim(o)
        biberGerekli()
        val m = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok; PC'den değiştirin.")
        val k = anahtar(o)
        if (satir.calisan) {
            // Yarıda kalmış değişim: ilk girişi yapılmış amir/yönetici kaydı ezilmez (yetki düşmesin), yalnız personel hesabı kapanır.
            val amir = amirKaydi(o, m.kullanici)
            if (amir?.gecici == false) {
                calisanSil(o, satir.kayit.h)
                val rol = try {
                    FmKripto.metaCoz(amir, k)?.rol
                } catch (e: Exception) {
                    null
                }
                if (rol != yeniRol) {
                    throw IslemHatasi("Personel hesabı kapatıldı. Kişinin amir/yönetici hesabı zaten vardı ve yetkisi değiştirilmedi; gerekiyorsa listeden değiştirin.")
                }
                return null
            }
            val geciciSifre = GeciciSifre.uret(m.kullanici)
            val hash = FmKripto.kullaniciHash(m.kullanici)
            ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: ekle ${m.kullanici}", hash) { dosya ->
                if (dosya.kullanicilar.any { it.h.equals(hash, ignoreCase = true) && !it.gecici }) {
                    throw IslemHatasi("Kullanıcı bu sırada değişti. Listeyi yenileyip tekrar deneyin.")
                }
                val meta = KullaniciMeta(m.kullanici, m.ad, yeniRol, YerleskeKurallari.normal(m.yerleske))
                FmKripto.geciciKayit(m.kullanici, geciciSifre, k, meta, oy.biber, OffsetDateTime.now())
            }
            calisanSil(o, satir.kayit.h)
            return GeciciGiris(m.kullanici, geciciSifre)
        }
        AyarKurallari.yetkiKorumasi(listele().filter { !it.calisan }, satir.kayit.h, o.h, yeniRol)?.let { throw IslemHatasi(it) }
        val sonuc = davetUret(o, m.kullanici, m.ad, m.yerleske, Hesap.FARKETMEZ)
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: sil ${m.kullanici}", satir.kayit.h) { dosya ->
            val satirlar = AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, k, OffsetDateTime.now())
            AyarKurallari.yetkiKorumasi(satirlar, satir.kayit.h, o.h, yeniRol)?.let { throw IslemHatasi(it) }
            null
        }
        return sonuc
    }

    private fun biberGerekli() {
        if (oy.biber.isBlank()) throw IslemHatasi("Bu uygulama sürümü geçici şifre oluşturamıyor (yapılandırma eksik).")
    }

    /** Yeni kullanıcı: kullanıcı adı = sicil, geçici şifre GeciciSifre.uret(), 7 gün. */
    suspend fun ekle(sicil: String, ad: String, rol: String, yerleske: String? = null): GeciciGiris = agla {
        val o = tazeYonetici()
        biberGerekli()
        val kullanici = FmKripto.kullaniciAdiNormal(FmKurallari.sicilNormal(sicil))
        if (!FmKripto.kullaniciAdiGecerli(kullanici)) throw IslemHatasi("Sicil yalnızca rakam/harf içermeli.")
        if (ad.isBlank()) throw IslemHatasi("Ad soyad gerekli.")
        if (rol == HesapKripto.ROL) {
            kisiselErisim(o)
            if (amirKaydi(o, kullanici) != null) throw IslemHatasi("Bu sicil için kullanıcı zaten var; listeden yetkisini değiştirin.")
            return@agla davetUret(o, kullanici, ad, yerleske, Hesap.YENI)
        }
        val personelHesabi = try {
            hesaplar.oku(o)?.metalar.orEmpty().any { ayniKisi(it, kullanici) }
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: IslemHatasi) {
            false // personel listesi bozuksa amir eklemek engellenmez
        }
        if (personelHesabi) throw IslemHatasi("Bu sicil için personel hesabı var; listeden yetkisini değiştirin.")
        val hash = FmKripto.kullaniciHash(kullanici)
        val k = anahtar(o)
        val geciciSifre = GeciciSifre.uret(kullanici)
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: ekle $kullanici", hash) { dosya ->
            if (dosya.kullanicilar.any { it.h.equals(hash, ignoreCase = true) }) {
                throw IslemHatasi("Bu sicil için kullanıcı zaten var.")
            }
            val meta = KullaniciMeta(kullanici, ad.trim(), rol, YerleskeKurallari.normal(yerleske))
            FmKripto.geciciKayit(kullanici, geciciSifre, k, meta, oy.biber, OffsetDateTime.now())
        }
        GeciciGiris(kullanici, geciciSifre)
    }

    /** Şifre sıfırlama (personelde yeni davet): kayıt geçici kayıtla değiştirilir (geçici şifre GeciciSifre.uret(), 7 gün). */
    suspend fun sifreSifirla(satir: KullaniciSatiri): GeciciGiris = agla {
        val o = tazeYonetici()
        biberGerekli()
        if (satir.kayit.h.equals(o.h, ignoreCase = true)) {
            throw IslemHatasi("Kendi şifrenizi Ayarlar → Şifre değiştir bölümünden değiştirin.")
        }
        val k = anahtar(o)
        val meta0 = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); PC'den sıfırlayın.")
        if (satir.calisan) return@agla davetUret(o, meta0.kullanici, meta0.ad, null, Hesap.VAR)
        val geciciSifre = GeciciSifre.uret(meta0.kullanici)
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: sifre-sifirla ${meta0.kullanici}", satir.kayit.h) { dosya ->
            val mevcut = dosya.kullanicilar.firstOrNull { it.h.equals(satir.kayit.h, ignoreCase = true) }
                ?: throw IslemHatasi("Kullanıcı bulunamadı (başka biri silmiş olabilir).")
            if (!FmKripto.kullaniciHash(meta0.kullanici).equals(mevcut.h, ignoreCase = true)) {
                throw IslemHatasi("Kullanıcı bilgisi kayıtla uyuşmuyor; PC'den sıfırlayın.")
            }
            val meta = try {
                FmKripto.metaCoz(mevcut, k)
            } catch (e: Exception) {
                null
            } ?: meta0
            FmKripto.geciciKayit(meta0.kullanici, geciciSifre, k, meta.copy(kullanici = meta0.kullanici), oy.biber, OffsetDateTime.now())
        }
        GeciciGiris(meta0.kullanici, geciciSifre)
    }

    /** Rol değiştirme: amir ↔ yönetici arasında yalnız meta yazılır; personele/personelden geçişte yeni geçici giriş döner. */
    suspend fun rolDegistir(satir: KullaniciSatiri, yeniRol: String): GeciciGiris? = agla {
        val o = tazeYonetici()
        if (satir.calisan && yeniRol == HesapKripto.ROL) return@agla null
        if (satir.calisan || yeniRol == HesapKripto.ROL) return@agla hesapTasi(o, satir, yeniRol)
        val k = anahtar(o)
        val meta0 = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); PC'den değiştirin.")
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: rol ${meta0.kullanici}", satir.kayit.h) { dosya ->
            val satirlar = AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, k, OffsetDateTime.now())
            AyarKurallari.yetkiKorumasi(satirlar, satir.kayit.h, o.h, yeniRol)?.let { throw IslemHatasi(it) }
            val mevcut = dosya.kullanicilar.first { it.h.equals(satir.kayit.h, ignoreCase = true) }
            val meta = satirlar.first { it.kayit.h.equals(satir.kayit.h, ignoreCase = true) }.meta ?: meta0
            val (iv, ct) = FmKripto.metaSifrele(k, meta.copy(rol = yeniRol))
            mevcut.copy(metaIv = iv, meta = ct, guncelleme = FmKripto.zamanMetni(OffsetDateTime.now()))
        }
        null
    }

    /** Yerleşke ata (TASARIM §9.2): yalnız meta yeniden yazılır. yerleske = null → otomatik (personel listesinden). */
    suspend fun yerleskeAta(satir: KullaniciSatiri, yerleske: String?) = agla {
        val o = tazeYonetici()
        val k = anahtar(o)
        val meta0 = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); PC'den değiştirin.")
        val yeni = YerleskeKurallari.normal(yerleske)
        if (yeni != null && yeni !in YerleskeKurallari.YERLESKELER) throw IslemHatasi("Geçersiz yerleşke: $yeni")
        if (satir.calisan) {
            hesaplar.guncelle(o, "hesap: yerleske") { l ->
                if (l.none { it.pid == satir.kayit.h }) throw IslemHatasi("Kullanıcı bulunamadı (başka biri değiştirmiş olabilir). Listeyi yenileyin.")
                l.map { if (it.pid == satir.kayit.h) it.copy(yerleske = yeni) else it }
            }
            return@agla
        }
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: yerleske ${meta0.kullanici}", satir.kayit.h) { dosya ->
            val mevcut = dosya.kullanicilar.firstOrNull { it.h.equals(satir.kayit.h, ignoreCase = true) }
                ?: throw IslemHatasi("Kullanıcı bulunamadı (başka biri silmiş olabilir).")
            val meta = try {
                FmKripto.metaCoz(mevcut, k)
            } catch (e: Exception) {
                null
            } ?: meta0
            val (iv, ct) = FmKripto.metaSifrele(k, meta.copy(yerleske = yeni))
            mevcut.copy(metaIv = iv, meta = ct, guncelleme = FmKripto.zamanMetni(OffsetDateTime.now()))
        }
    }

    /** Silme: kayıt çıkarılır. */
    suspend fun sil(satir: KullaniciSatiri) = agla {
        val o = tazeYonetici()
        val k = anahtar(o)
        if (satir.calisan) return@agla calisanSil(o, satir.kayit.h)
        val etiket = satir.meta?.kullanici ?: ("h:" + satir.kayit.h.take(8))
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: sil $etiket", satir.kayit.h) { dosya ->
            val satirlar = AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, k, OffsetDateTime.now())
            AyarKurallari.yetkiKorumasi(satirlar, satir.kayit.h, o.h, null)?.let { throw IslemHatasi(it) }
            null
        }
    }

    private companion object {
        const val ESKI_AZAMI = 5
    }
}
