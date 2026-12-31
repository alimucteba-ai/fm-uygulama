package tr.fmmesai.app.kripto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Değer diske yazılamadı (depolama dolu vb.). */
class KasaHatasi : Exception("Telefona yazılamadı; depolama dolu olabilir.")

/** Oturumun saklandığı şifreli alan. yaz: KasaHatasi verebilir. */
interface Kasa {
    fun yaz(ad: String, deger: String)
    fun oku(ad: String): String?
    fun sil(ad: String)
    fun hepsiniSil()
}

/**
 * Oturum bilgilerini (K, token, veri deposu) Android Keystore'daki donanım destekli bir AES anahtarıyla
 * şifreleyerek SharedPreferences'ta saklar (TASARIM §3.3 adım 4). Anahtar cihazdan dışarı çıkmaz.
 */
class CihazKasasi(context: Context) : Kasa {

    private val prefs = context.getSharedPreferences("fm_kasa", Context.MODE_PRIVATE)

    private fun anahtar(): SecretKey {
        val ks = KeyStore.getInstance(SAGLAYICI).apply { load(null) }
        (ks.getKey(TAKMA_AD, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, SAGLAYICI)
        kg.init(
            KeyGenParameterSpec.Builder(
                TAKMA_AD,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    override fun yaz(ad: String, deger: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, anahtar())
        val ct = c.doFinal(deger.toByteArray(StandardCharsets.UTF_8))
        // hemen diske: davet yalnız bir kez kullanılabilir, hesap kaybolmasın
        val yazildi = prefs.edit()
            .putString(ad, FmKripto.b64(c.iv) + ":" + FmKripto.b64(ct))
            .commit()
        if (!yazildi) throw KasaHatasi()
    }

    /** Değer yoksa veya çözülemezse (ör. cihaz değişikliği) null döner. */
    override fun oku(ad: String): String? {
        val kayit = prefs.getString(ad, null) ?: return null
        return try {
            val parcalar = kayit.split(":")
            if (parcalar.size != 2) return null
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, anahtar(), GCMParameterSpec(128, FmKripto.b64Coz(parcalar[0])))
            String(c.doFinal(FmKripto.b64Coz(parcalar[1])), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    override fun sil(ad: String) {
        prefs.edit().remove(ad).apply()
    }

    override fun hepsiniSil() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val SAGLAYICI = "AndroidKeyStore"
        const val TAKMA_AD = "fm_mesai_oturum_anahtari"
    }
}
