package tr.fmmesai.app.veri

import android.content.Context
import java.io.File

/**
 * Uygulamanın özel klasöründe önbellek ve çevrimdışı kuyruk. Kişisel veri cihaz dışına çıkmaz;
 * oturum kapatılınca veya kullanıcı listeden çıkarılınca tamamı silinir.
 */
class YerelDepo(context: Context) {

    private val kokDizin = File(context.filesDir, "fm")
    private val onbellekDizin = File(kokDizin, "onbellek")
    private val kuyrukDosyasi = File(kokDizin, "kuyruk.json")
    private val prefs = context.getSharedPreferences("fm_ayarlar", Context.MODE_PRIVATE)

    private fun guvenliAd(ad: String): String = ad.replace(Regex("[^A-Za-z0-9._-]"), "_")

    @Synchronized
    private fun yazAtomik(hedef: File, icerik: String) {
        hedef.parentFile?.mkdirs()
        val gecici = File(hedef.parentFile, hedef.name + ".tmp")
        gecici.writeText(icerik, Charsets.UTF_8)
        if (!gecici.renameTo(hedef)) {
            hedef.delete()
            gecici.renameTo(hedef)
        }
    }

    fun onbellekYaz(ad: String, icerik: String) = yazAtomik(File(onbellekDizin, guvenliAd(ad)), icerik)

    fun onbellekOku(ad: String): String? {
        val f = File(onbellekDizin, guvenliAd(ad))
        return if (f.exists()) f.readText(Charsets.UTF_8) else null
    }

    /** Ön eki tutan önbellek dosyalarının adları. */
    fun onbellekAdlari(onEk: String): List<String> {
        val ek = guvenliAd(onEk)
        return onbellekDizin.listFiles()?.map { it.name }?.filter { it.startsWith(ek) && !it.endsWith(".tmp") } ?: emptyList()
    }

    // ---- Yıllık rapor blob önbelleği (sha → içerik; kişisel veri cihazda kalır, oturum kapanınca silinir)
    private val blobDizin = File(kokDizin, "blob")

    fun blobOku(sha: String): String? {
        val f = File(blobDizin, guvenliAd(sha))
        return if (f.exists()) f.readText(Charsets.UTF_8) else null
    }

    fun blobYaz(sha: String, icerik: String) = yazAtomik(File(blobDizin, guvenliAd(sha)), icerik)

    /** Ağaçta artık olmayan blob'ları siler. */
    fun blobTemizle(kalacak: Set<String>) {
        blobDizin.listFiles()?.forEach { if (it.name !in kalacak && !it.name.endsWith(".tmp")) it.delete() }
    }

    // ---- Kişisel depo zarfları (sha → şifreli zarf; TASARIM §12.5)
    private val kisiselBlobDizin = File(kokDizin, "kisisel-blob")

    fun kisiselBlobOku(sha: String): String? {
        val f = File(kisiselBlobDizin, guvenliAd(sha))
        return if (f.exists()) f.readText(Charsets.UTF_8) else null
    }

    fun kisiselBlobYaz(sha: String, icerik: String) = yazAtomik(File(kisiselBlobDizin, guvenliAd(sha)), icerik)

    fun kisiselBlobTemizle(kalacak: Set<String>) {
        kisiselBlobDizin.listFiles()?.forEach { if (it.name !in kalacak && !it.name.endsWith(".tmp")) it.delete() }
    }

    fun kuyrukOku(): List<KuyrukOgesi> {
        if (!kuyrukDosyasi.exists()) return emptyList()
        return try {
            fmJson.decodeFromString(KuyrukDosyasi.serializer(), kuyrukDosyasi.readText(Charsets.UTF_8)).ogeler
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun kuyrukYaz(ogeler: List<KuyrukOgesi>) {
        yazAtomik(kuyrukDosyasi, fmJson.encodeToString(KuyrukDosyasi.serializer(), KuyrukDosyasi(ogeler)))
    }

    var sonYerleske: String
        get() = prefs.getString("son_yerleske", "M2") ?: "M2"
        set(v) = prefs.edit().putString("son_yerleske", v).apply()

    /** Bu cihazda en son oturum açan kullanıcı (farklı kullanıcı girerse yerel veriler silinir). */
    var sonKullanici: String?
        get() = prefs.getString("son_kullanici", null)
        set(v) = prefs.edit().putString("son_kullanici", v).apply()

    // Güncelleme denetimi (kişisel veri değil; oturum kapanınca silinmez).
    private val surumPrefs = context.getSharedPreferences("fm_guncelleme", Context.MODE_PRIVATE)

    var sonGuncellemeKontrolu: Long
        get() = surumPrefs.getLong("son_kontrol", 0L)
        set(v) = surumPrefs.edit().putLong("son_kontrol", v).apply()

    var ertelenenSurum: Int
        get() = surumPrefs.getInt("ertelenen_surum", -1)
        set(v) = surumPrefs.edit().putInt("ertelenen_surum", v).apply()

    var ertelemeZamani: Long
        get() = surumPrefs.getLong("erteleme_zamani", 0L)
        set(v) = surumPrefs.edit().putLong("erteleme_zamani", v).apply()

    /**
     * Ağ yanıtını yalnız onu isteyen oturum hâlâ açıksa yazar. hepsiniSil ile aynı kilidi kullanır: çıkıştan sonra gelen
     * yanıt, telefonu sonra kullanan kişiye veri bırakamaz (TASARIM §12.1).
     */
    @Synchronized
    fun oturumAciksa(acik: () -> Boolean, yaz: () -> Unit) {
        if (acik()) yaz()
    }

    /** Kullanıcıya ait tüm yerel veriyi siler (önbellek, kuyruk, ayarlar). */
    @Synchronized
    fun hepsiniSil() {
        kokDizin.deleteRecursively()
        prefs.edit().clear().apply()
    }
}
