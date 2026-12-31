package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.GeciciSifre
import tr.fmmesai.app.kripto.HesapKaydi
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.HesaplarDosyasi
import tr.fmmesai.app.kripto.KisiselErisim
import tr.fmmesai.app.kripto.KullaniciKaydi
import tr.fmmesai.app.kripto.KullaniciMeta
import tr.fmmesai.app.veri.AyarKurallari.KullaniciSatiri
import java.io.IOException
import java.time.OffsetDateTime

/** Ekleme / sıfırlama sonucu: yöneticiye gösterilecek kullanıcı adı ve geçici şifre. */
data class GeciciGiris(val kullanici: String, val geciciSifre: String)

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
        val o = yonetici()
        val metin = ayar.tazeOku(oy.ayarRepo(o), "kullanicilar.json", o.token)
            ?: throw IslemHatasi("Kullanıcı listesi bulunamadı.")
        val dosya = try {
            FmKripto.kullanicilarOku(metin)
        } catch (e: Exception) {
            throw IslemHatasi("Kullanıcı listesi okunamadı.")
        }
        var uyari: String? = null
        val personelHesaplari = o.kisisel?.let {
            try {
                val d = hesaplar.oku(it.hesapRepo, it.token)
                if (d.okunamayan.isNotEmpty()) uyari = "${d.okunamayan.size} personel hesabı okunamadı; PC'den onarılmalı."
                d.hesaplar
            } catch (e: IslemHatasi) {
                uyari = "Personel hesapları gösterilemiyor: ${e.message} PC'den onarılmalı."
                emptyList()
            } catch (e: HttpHatasi) {
                uyari = "Personel hesapları gösterilemiyor: ${e.message}"
                emptyList()
            }
        }.orEmpty()
        personelUyarisi = uyari
        withContext(Dispatchers.Default) {
            val simdi = OffsetDateTime.now()
            AyarKurallari.satirSirasi(
                AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, anahtar(o), simdi) +
                    AyarKurallari.calisanSatirlari(personelHesaplari, anahtar(o), simdi)
            )
        }
    }

    // ------------------------------------------------------------------ yalnız kendini gören personel (TASARIM §12)

    private fun kisiselErisim(o: Oturum): KisiselErisim = o.kisisel
        ?: throw IslemHatasi("Kişisel depo kurulmadı. \"Personel (yalnız kendini görür)\" hesabı için önce PC'den kurulum yapılmalı.")

    private suspend fun amirKaydi(o: Oturum, kullanici: String): KullaniciKaydi? {
        val metin = ayar.tazeOku(oy.ayarRepo(o), "kullanicilar.json", o.token) ?: throw IslemHatasi("Kullanıcı listesi bulunamadı.")
        val h = FmKripto.kullaniciHash(kullanici)
        return FmKripto.kullanicilarOku(metin).kullanicilar.firstOrNull { it.h.equals(h, ignoreCase = true) }
    }

    /** varsaKalsin: yarıda kalmış rol değişiminde önceden açılmış hesap korunur. */
    private suspend fun calisanEkle(o: Oturum, kullanici: String, ad: String, yerleske: String?, varsaKalsin: Boolean): GeciciGiris {
        val e = kisiselErisim(o)
        val k = anahtar(o)
        val geciciSifre = GeciciSifre.uret(kullanici)
        hesaplar.guncelle(e.token, e.hesapRepo, "hesap: ekle", HesapKripto.hesapHash(oy.biber, kullanici)) { mevcut ->
            if (mevcut != null && !varsaKalsin) throw IslemHatasi("Bu sicil için kullanıcı zaten var.")
            val eskiMeta = mevcut?.let { HesapKripto.metaCoz(it, k) }
            val meta = eskiMeta ?: HesapMeta(
                kullanici, ad.trim(), kp = FmKripto.b64(HesapKripto.yeniKp()), pid = HesapKripto.yeniPid(),
                yerleske = YerleskeKurallari.normal(yerleske),
            )
            HesapKripto.geciciHesap(meta, geciciSifre, k, e, oy.biber, OffsetDateTime.now())
        }
        return GeciciGiris(kullanici, geciciSifre)
    }

    private fun calisanMeta(mevcut: HesapKaydi?, k: ByteArray): HesapMeta {
        if (mevcut == null) throw IslemHatasi("Kullanıcı bulunamadı (başka biri silmiş olabilir).")
        return HesapKripto.metaCoz(mevcut, k) ?: throw IslemHatasi("Personel hesabı okunamadı; silip yeniden ekleyin.")
    }

    private suspend fun calisanSil(o: Oturum, h: String) {
        val e = kisiselErisim(o)
        // Önce işaret, sonra hesap, sonra dosyalar: nerede kesilirse kesilsin ya yeniden denenir ya da eşitleme tamamlar.
        val pid = HesapKripto.bul(hesaplar.oku(e.hesapRepo, e.token), h)?.let { HesapKripto.metaCoz(it, anahtar(o)) }?.pid
        pid?.let { kisisel.silmeIsaretle(it) }
        hesaplar.guncelle(e.token, e.hesapRepo, "hesap: sil", h) { null }
        try {
            pid?.let { kisisel.dosyalariSil(it) }
        } catch (ex: IOException) {
            // hesap kapandı; dosyaları sonraki eşitleme siler
        } catch (ex: HttpHatasi) {
            // aynı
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
            if (amirKaydi(o, m.kullanici)?.gecici == false) {
                calisanSil(o, satir.kayit.h)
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
        val sonuc = calisanEkle(o, m.kullanici, m.ad, m.yerleske, varsaKalsin = true)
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
        val o = yonetici()
        biberGerekli()
        val kullanici = FmKripto.kullaniciAdiNormal(FmKurallari.sicilNormal(sicil))
        if (!FmKripto.kullaniciAdiGecerli(kullanici)) throw IslemHatasi("Sicil yalnızca rakam/harf içermeli.")
        if (ad.isBlank()) throw IslemHatasi("Ad soyad gerekli.")
        if (rol == HesapKripto.ROL) {
            kisiselErisim(o)
            if (amirKaydi(o, kullanici) != null) throw IslemHatasi("Bu sicil için kullanıcı zaten var; listeden yetkisini değiştirin.")
            return@agla calisanEkle(o, kullanici, ad, yerleske, varsaKalsin = false)
        }
        o.kisisel?.let { e ->
            val d = try {
                hesaplar.oku(e.hesapRepo, e.token)
            } catch (ex: IslemHatasi) {
                HesaplarDosyasi() // personel listesi bozuksa amir eklemek engellenmez (§12.9)
            }
            if (HesapKripto.bul(d, HesapKripto.hesapHash(oy.biber, kullanici)) != null) {
                throw IslemHatasi("Bu sicil için personel hesabı var; listeden yetkisini değiştirin.")
            }
        }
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

    /** Şifre sıfırlama: kayıt geçici kayıtla değiştirilir (geçici şifre GeciciSifre.uret(), 7 gün). */
    suspend fun sifreSifirla(satir: KullaniciSatiri): GeciciGiris = agla {
        val o = yonetici()
        biberGerekli()
        if (satir.kayit.h.equals(o.h, ignoreCase = true)) {
            throw IslemHatasi("Kendi şifrenizi Ayarlar → Şifre değiştir bölümünden değiştirin.")
        }
        val k = anahtar(o)
        val meta0 = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); PC'den sıfırlayın.")
        val geciciSifre = GeciciSifre.uret(meta0.kullanici)
        if (satir.calisan) {
            val e = kisiselErisim(o)
            hesaplar.guncelle(e.token, e.hesapRepo, "hesap: sifirla", satir.kayit.h) { mevcut ->
                HesapKripto.geciciHesap(calisanMeta(mevcut, k), geciciSifre, k, e, oy.biber, OffsetDateTime.now())
            }
            return@agla GeciciGiris(meta0.kullanici, geciciSifre)
        }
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
        val o = yonetici()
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
        val o = yonetici()
        val k = anahtar(o)
        val meta0 = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); PC'den değiştirin.")
        val yeni = YerleskeKurallari.normal(yerleske)
        if (yeni != null && yeni !in YerleskeKurallari.YERLESKELER) throw IslemHatasi("Geçersiz yerleşke: $yeni")
        if (satir.calisan) {
            val e = kisiselErisim(o)
            hesaplar.guncelle(e.token, e.hesapRepo, "hesap: yerleske", satir.kayit.h) { mevcut ->
                val meta = calisanMeta(mevcut, k)
                HesapKripto.metaYaz(mevcut!!, meta.copy(yerleske = yeni), k).copy(guncelleme = FmKripto.zamanMetni(OffsetDateTime.now()))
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
        val o = yonetici()
        val k = anahtar(o)
        if (satir.calisan) return@agla calisanSil(o, satir.kayit.h)
        val etiket = satir.meta?.kullanici ?: ("h:" + satir.kayit.h.take(8))
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: sil $etiket", satir.kayit.h) { dosya ->
            val satirlar = AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, k, OffsetDateTime.now())
            AyarKurallari.yetkiKorumasi(satirlar, satir.kayit.h, o.h, null)?.let { throw IslemHatasi(it) }
            null
        }
    }
}
