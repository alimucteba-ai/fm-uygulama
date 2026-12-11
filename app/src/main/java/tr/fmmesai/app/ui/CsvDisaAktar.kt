package tr.fmmesai.app.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File

/** CSV dosyalarını paylaşma ve İndirilenler'e kaydetme (TASARIM §5.6). */
object CsvDisaAktar {

    private const val MIME = "text/csv"

    /** Önbellekteki dosyayı FileProvider ile Paylaş menüsüne verir. */
    fun paylas(context: Context, dosyaAdi: String, icerik: String) {
        val dizin = File(context.cacheDir, "disa-aktar").apply { mkdirs() }
        // Eski dışa aktarımlar birikmesin (kişisel veri).
        dizin.listFiles()?.forEach { it.delete() }
        val dosya = File(dizin, dosyaAdi)
        dosya.writeText(icerik, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.dosyalar", dosya)
        val gonder = Intent(Intent.ACTION_SEND).apply {
            type = MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, dosyaAdi)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(gonder, "CSV paylaş").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    /** Android 10+ : MediaStore ile doğrudan İndirilenler klasörüne yazar. */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun indirilenlereKaydet(context: Context, dosyaAdi: String, icerik: String): Boolean {
        val cozucu = context.contentResolver
        val degerler = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, dosyaAdi)
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = cozucu.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, degerler) ?: return false
        return try {
            cozucu.openOutputStream(uri)?.use { it.write(icerik.toByteArray(Charsets.UTF_8)) } ?: return false
            degerler.clear()
            degerler.put(MediaStore.Downloads.IS_PENDING, 0)
            cozucu.update(uri, degerler, null, null)
            true
        } catch (e: Exception) {
            cozucu.delete(uri, null, null)
            false
        }
    }

    /** Android 8-9: kullanıcının seçtiği konuma (Belge oluşturma ekranı) yazar. */
    fun uriyeYaz(context: Context, uri: Uri, icerik: String): Boolean = try {
        context.contentResolver.openOutputStream(uri)?.use { it.write(icerik.toByteArray(Charsets.UTF_8)) } != null
    } catch (e: Exception) {
        false
    }
}
