package tr.fmmesai.app.veri

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Android'e bağımlı olmayan iş kuralları (TASARIM §4, §6). JVM birim testleriyle sınanır.
 */
object FmKurallari {

    /** En uzun FM süresi: 16 saat. */
    const val AZAMI_DK = 16 * 60

    private val zamanBicimi: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx")
    private val csvTarih: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val csvZaman: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

    // ---------------------------------------------------------------- zaman ve süre

    fun simdi(): String = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(zamanBicimi)

    fun saat(dk: Int): String = String.format(Locale.ROOT, "%02d:%02d", dk / 60, dk % 60)

    /** "HH:mm" → gün içi dakika. */
    fun saatDk(s: String): Int {
        val p = s.trim().split(":")
        require(p.size == 2) { "Saat biçimi SS:DD olmalı: $s" }
        val h = p[0].toInt()
        val m = p[1].toInt()
        require(h in 0..23 && m in 0..59) { "Geçersiz saat: $s" }
        return h * 60 + m
    }

    /** Gece yarısını geçen FM: bitiş ≤ başlangıç. */
    fun ertesiGun(baslangic: String, bitis: String): Boolean = saatDk(bitis) <= saatDk(baslangic)

    fun sureDk(baslangic: String, bitis: String): Int {
        val b = saatDk(baslangic)
        val e = saatDk(bitis)
        return if (e <= b) e + 1440 - b else e - b
    }

    /** Süre kuralı ihlali varsa Türkçe hata metni, yoksa null. */
    fun sureHatasi(baslangic: String, bitis: String): String? {
        if (saatDk(baslangic) == saatDk(bitis)) return "Başlangıç ve bitiş saati aynı olamaz (süre 0 dk)."
        val s = sureDk(baslangic, bitis)
        if (s <= 0) return "FM süresi 0 dakika olamaz."
        if (s > AZAMI_DK) return "FM süresi 16 saati geçemez (girilen: ${sureMetni(s)})."
        return null
    }

    fun sureMetni(dk: Int): String = if (dk % 60 == 0) "${dk / 60} sa" else "${dk / 60} sa ${dk % 60} dk"

    /** Saat cinsinden, 2 ondalık, virgüllü (Türkçe Excel). */
    fun saatOndalik(dk: Int): String = String.format(Locale.ROOT, "%.2f", dk / 60.0).replace('.', ',')

    /** "YYYY-MM-DD" → "YYYY-MM" (kayıt dosyasının ay klasörü). */
    fun ay(tarih: String): String = tarih.substring(0, 7)

    fun kayitYolu(kayit: Kayit): String = "kayitlar/${ay(kayit.tarih)}/${kayit.giren}.json"

    fun kayitYolu(ay: String, kullanici: String): String = "kayitlar/$ay/$kullanici.json"

    // ---------------------------------------------------------------- çakışma

    private fun aralik(k: Kayit): LongRange? = try {
        val bas = LocalDate.parse(k.tarih).toEpochDay() * 1440 + saatDk(k.baslangic)
        val sure = if (k.sureDk > 0) k.sureDk else sureDk(k.baslangic, k.bitis)
        bas until bas + sure
    } catch (e: Exception) {
        null
    }

    /** Aynı sicil için zaman aralığı kesişen (silinmemiş, farklı id'li) kayıtlar. Gece yarısını geçenler dahil. */
    fun cakisanlar(yeni: Kayit, mevcut: Collection<Kayit>): List<Kayit> {
        val a = aralik(yeni) ?: return emptyList()
        val sicil = sicilNormal(yeni.sicil)
        return mevcut.filter { k ->
            if (k.silindi || k.id == yeni.id || sicilNormal(k.sicil) != sicil) return@filter false
            val b = aralik(k) ?: return@filter false
            a.first < b.last + 1 && b.first < a.last + 1
        }
    }

    // ---------------------------------------------------------------- arama

    /** Türkçe karakterlere duyarsız arama için normalleştirme (İ/I/ı/i → i, ş → s, ...). */
    fun aramaNormal(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                'İ', 'I', 'ı', 'i' -> sb.append('i')
                'Ş', 'ş' -> sb.append('s')
                'Ğ', 'ğ' -> sb.append('g')
                'Ü', 'ü' -> sb.append('u')
                'Ö', 'ö' -> sb.append('o')
                'Ç', 'ç' -> sb.append('c')
                'Â', 'â' -> sb.append('a')
                'Î', 'î' -> sb.append('i')
                'Û', 'û' -> sb.append('u')
                '̇' -> Unit // birleşik üst nokta
                else -> sb.append(c.lowercaseChar())
            }
        }
        return sb.toString().trim()
    }

    fun personelEslesir(p: Personel, sorgu: String): Boolean {
        val q = aramaNormal(sorgu)
        if (q.isEmpty()) return true
        val ad = aramaNormal(p.ad)
        val parcalar = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return parcalar.all { parca -> ad.contains(parca) || p.sicil.contains(parca) || sicilNormal(p.sicil).contains(parca) }
    }

    /** SAP PERNR ile aynı: baştaki sıfırlar atılır (koordinasyon.md §3). */
    fun sicilNormal(s: String): String {
        val t = s.trim()
        if (t.isEmpty() || !t.all { it in '0'..'9' }) return t // fm_cek.py o_sicil ile aynı
        return t.trimStart('0').ifEmpty { "0" }
    }

    /** Satır sonları ve art arda boşluklar tek boşluğa (fm_cek.py: " ".join(s.split())). */
    fun tekSatir(s: String): String {
        val sb = StringBuilder(s.length)
        var bosluk = false
        for (c in s) {
            if (c.isWhitespace()) {
                bosluk = sb.isNotEmpty()
            } else {
                if (bosluk) sb.append(' ')
                bosluk = false
                sb.append(c)
            }
        }
        return sb.toString()
    }

    fun yerleskeNormal(s: String): String = s.trim().uppercase(Locale.ROOT)

    // ---------------------------------------------------------------- dosya birleştirme

    /** Dosyanın tamamı okunabiliyorsa kayıtlar; bozuk dosyada veya tek bozuk kayıtta null (eksik liste yayımlanmasın). */
    fun kayitlariOkuKati(icerik: String): List<Kayit>? {
        val dizi = try {
            (fmJson.parseToJsonElement(icerik) as? JsonObject)?.get("kayitlar") as? JsonArray
        } catch (e: Exception) {
            null
        } ?: return null
        val ayri = dizi.map { e -> (e as? JsonObject)?.get("id").let { metin(it) } }.distinct().size
        return kayitlariOku(icerik).takeIf { it.size == ayri }
    }

    /** Kayıt dosyasındaki kayıtları okur; bozuk tek kayıtlar atlanır. */
    fun kayitlariOku(metin: String?): List<Kayit> {
        if (metin.isNullOrBlank()) return emptyList()
        val kok = try {
            fmJson.parseToJsonElement(metin) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val dizi = kok["kayitlar"] as? JsonArray ?: return emptyList()
        val liste = dizi.mapNotNull { e ->
            try {
                fmJson.decodeFromJsonElement(Kayit.serializer(), e)
            } catch (ex: Exception) {
                null
            }
        }
        // Aynı id iki kez varsa sonuncusu geçerli.
        return LinkedHashMap<String, Kayit>().apply { liste.forEach { put(it.id, it) } }.values.toList()
    }

    private fun metin(e: JsonElement?): String? = (e as? JsonPrimitive)?.contentOrNull

    private fun zamanOku(s: String?): OffsetDateTime? = try {
        if (s.isNullOrBlank()) null else OffsetDateTime.parse(s)
    } catch (e: Exception) {
        null
    }

    class BirlesimSonucu(val json: String, val degisti: Boolean)

    /**
     * Kaydı dosya içeriğiyle `id` üzerinden birleştirir (TASARIM §4: 409/422 sonrası yeniden oku-birleştir).
     * Uzak kopya yereldekinden daha yeni güncellenmişse uzak kopya korunur (degisti = false).
     * Dosyadaki bilinmeyen alanlar korunur.
     */
    fun birlestir(mevcutJson: String?, dosyaSahibi: String, kayit: Kayit): BirlesimSonucu {
        val kok: JsonObject = mevcutJson?.takeIf { it.isNotBlank() }?.let {
            try {
                fmJson.parseToJsonElement(it) as? JsonObject
            } catch (e: Exception) {
                null
            }
        } ?: JsonObject(emptyMap())

        val dizi: MutableList<JsonElement> = (kok["kayitlar"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        val yeni = fmJson.encodeToJsonElement(Kayit.serializer(), kayit).jsonObject
        val sira = dizi.indexOfFirst { metin((it as? JsonObject)?.get("id")) == kayit.id }
        if (sira >= 0) {
            val eski = dizi[sira] as JsonObject
            val eskiZaman = zamanOku(metin(eski["guncelleme_zamani"]))
            val yeniZaman = zamanOku(kayit.guncellemeZamani)
            if (eskiZaman != null && yeniZaman != null && eskiZaman.isAfter(yeniZaman)) {
                return BirlesimSonucu(mevcutJson ?: "", false)
            }
            if (eski == JsonObject(eski + yeni)) {
                return BirlesimSonucu(mevcutJson ?: "", false)
            }
            dizi[sira] = JsonObject(eski + yeni)
        } else {
            dizi.add(yeni)
        }
        val surum = (kok["surum"] as? JsonPrimitive)?.intOrNull ?: 1
        val yeniKok = JsonObject(
            LinkedHashMap<String, JsonElement>().apply {
                put("surum", JsonPrimitive(surum))
                put("kullanici", JsonPrimitive(dosyaSahibi))
                putAll(kok.filterKeys { it != "surum" && it != "kullanici" && it != "kayitlar" })
                put("kayitlar", JsonArray(dizi))
            }
        )
        return BirlesimSonucu(fmJson.encodeToString(JsonObject.serializer(), yeniKok) + "\n", true)
    }

    /** Kayıt listesine (aynı id) yerel sürümü bindirir. */
    fun bindir(liste: List<Kayit>, yerel: Collection<Kayit>): List<Kayit> {
        if (yerel.isEmpty()) return liste
        val harita = LinkedHashMap<String, Kayit>()
        liste.forEach { harita[it.id] = it }
        yerel.forEach { harita[it.id] = it }
        return harita.values.toList()
    }

    // ---------------------------------------------------------------- rapor

    fun personelOzetleri(kayitlar: List<Kayit>): List<PersonelOzeti> =
        kayitlar.filter { !it.silindi }
            .groupBy { sicilNormal(it.sicil) }
            .map { (sicil, liste) ->
                val sirali = liste.sortedWith(compareBy<Kayit>({ it.tarih }, { it.baslangic }))
                PersonelOzeti(
                    sicil = sicil,
                    ad = sirali.last().ad,
                    yerleske = sirali.last().yerleske,
                    toplamDk = liste.sumOf { it.sureDk },
                    adet = liste.size,
                    kayitlar = sirali,
                )
            }
            .sortedWith(compareBy<PersonelOzeti>({ aramaNormal(it.ad) }, { it.sicil }))

    // ---------------------------------------------------------------- CSV (TASARIM §6, koordinasyon.md §3)

    val CSV_BASLIKLAR = listOf(
        "Kayit_ID", "Yerleske", "Sicil_No", "Ad_Soyad", "Tarih", "FM_Baslangic", "FM_Bitis", "Ertesi_Gun",
        "Sure_Saat", "FM_Telafi_Turu", "Aciklama", "Giren_Kullanici", "Giren_Ad", "Giris_Zamani", "Durum",
    )

    fun csvDosyaAdi(ay: String, bugun: LocalDate): String = "FM-APP_${ay}_$bugun.csv"

    private fun csvAlan(s: String): String {
        val gerek = s.contains(';') || s.contains('"') || s.contains('\n') || s.contains('\r')
        return if (gerek) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun csvTarihi(tarih: String): String = try {
        LocalDate.parse(tarih).format(csvTarih)
    } catch (e: Exception) {
        tarih
    }

    private fun csvZamani(zaman: String): String = zamanOku(zaman)?.format(csvZaman) ?: zaman

    /**
     * UTF-8 BOM, `;` ayırıcı, `\r\n` satır sonu, gerekirse çift tırnak (Python csv QUOTE_MINIMAL ile aynı).
     * Aciklama'daki satır sonları tek boşluğa çevrilir (TASARIM §6).
     * Silinmiş kayıtlar varsayılan olarak dahil edilmez. Sıralama: Tarih, Sicil_No (sayısal), FM_Baslangic.
     */
    fun csvOlustur(kayitlar: List<Kayit>, silinenlerDahil: Boolean = false): String {
        val sb = StringBuilder()
        sb.append('﻿')
        sb.append(CSV_BASLIKLAR.joinToString(";")).append("\r\n")
        val secili = kayitlar.filter { silinenlerDahil || !it.silindi }.sortedWith(
            compareBy<Kayit>(
                { it.tarih },
                { sicilNormal(it.sicil).toLongOrNull() ?: Long.MAX_VALUE },
                { sicilNormal(it.sicil) },
                { it.baslangic },
            )
        )
        for (k in secili) {
            val alanlar = listOf(
                k.id,
                k.yerleske,
                sicilNormal(k.sicil),
                k.ad,
                csvTarihi(k.tarih),
                k.baslangic,
                k.bitis,
                if (k.ertesiGun) "E" else "H",
                saatOndalik(k.sureDk),
                k.telafiTuru,
                tekSatir(k.aciklama),
                k.giren,
                k.girenAd,
                csvZamani(k.girisZamani),
                if (k.silindi) "SILINDI" else "AKTIF",
            )
            sb.append(alanlar.joinToString(";") { csvAlan(it) }).append("\r\n")
        }
        return sb.toString()
    }
}
