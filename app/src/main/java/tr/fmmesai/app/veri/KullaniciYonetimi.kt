package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.GeciciSifre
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

    suspend fun listele(): List<KullaniciSatiri> = agla {
        val o = yonetici()
        val metin = ayar.tazeOku(oy.ayarRepo(o), "kullanicilar.json", o.token)
            ?: throw IslemHatasi("Kullanıcı listesi bulunamadı.")
        val dosya = try {
            FmKripto.kullanicilarOku(metin)
        } catch (e: Exception) {
            throw IslemHatasi("Kullanıcı listesi okunamadı.")
        }
        withContext(Dispatchers.Default) {
            AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, anahtar(o), OffsetDateTime.now())
        }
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

    /** Rol değiştirme: yalnızca meta yeniden yazılır. */
    suspend fun rolDegistir(satir: KullaniciSatiri, yeniRol: String) = agla {
        val o = yonetici()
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
    }

    /** Yerleşke ata (TASARIM §9.2): yalnız meta yeniden yazılır. yerleske = null → otomatik (personel listesinden). */
    suspend fun yerleskeAta(satir: KullaniciSatiri, yerleske: String?) = agla {
        val o = yonetici()
        val k = anahtar(o)
        val meta0 = satir.meta ?: throw IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); PC'den değiştirin.")
        val yeni = YerleskeKurallari.normal(yerleske)
        if (yeni != null && yeni !in YerleskeKurallari.YERLESKELER) throw IslemHatasi("Geçersiz yerleşke: $yeni")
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
        val etiket = satir.meta?.kullanici ?: ("h:" + satir.kayit.h.take(8))
        ayar.kullaniciGuncelle(o.token, oy.ayarRepo(o), "ayar: sil $etiket", satir.kayit.h) { dosya ->
            val satirlar = AyarKurallari.kullaniciSatirlari(dosya.kullanicilar, k, OffsetDateTime.now())
            AyarKurallari.yetkiKorumasi(satirlar, satir.kayit.h, o.h, null)?.let { throw IslemHatasi(it) }
            null
        }
    }
}
