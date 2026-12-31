package tr.fmmesai.app.veri

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Ağdan veya önbellekten gelen veri. */
data class Veri<T>(val deger: T, val cevrimdisi: Boolean = false, val hata: String? = null)

enum class KaydetDurumu { GONDERILDI, SIRADA }

data class KaydetSonucu(val durum: KaydetDurumu, val hata: String? = null)

data class GonderimRaporu(val gonderilen: Int, val kalan: Int, val hata: String?)

/**
 * Veri deposu (fm-veri) işlemleri: personel, telafi türleri, kayıt dosyaları, çevrimdışı kuyruk.
 * Yazma kuralları TASARIM §4: dosya başına kullanıcı, sha ile PUT, 409/422'de yeniden oku-birleştir
 * (en çok 3 tekrar), yumuşak silme, commit mesajında isim yok.
 */
class KayitDeposu(
    private val github: GitHubIstemci,
    private val yerel: YerelDepo,
    private val oturumSaglayici: () -> Oturum?,
) {
    private val kuyrukKilidi = Mutex()

    private companion object {
        val KAYIT_YOLU = Regex("kayitlar/\\d{4}-\\d{2}/[^/]+\\.json")
    }
    private val _kuyruk = MutableStateFlow(yerel.kuyrukOku())
    val kuyruk: StateFlow<List<KuyrukOgesi>> = _kuyruk.asStateFlow()

    /** Kuyrukta "yetki yok" durumunda bekleyen kayıt id'leri (TASARIM §9.2; silinmez). */
    private val _yetkisiz = MutableStateFlow<Set<String>>(emptySet())
    val yetkisiz: StateFlow<Set<String>> = _yetkisiz.asStateFlow()

    private fun oturum(): Oturum {
        val o = oturumSaglayici() ?: throw IllegalStateException("Oturum açık değil")
        // Personel (calisan) veri deposuna hiçbir yoldan erişemez (TASARIM §12.1).
        if (o.calisan) throw IslemHatasi("Bu işlem için yetkiniz yok.")
        return o
    }

    /** Yalnız isteği başlatan oturum hâlâ açıksa cihaza yazar. */
    private fun sakla(o: Oturum, yaz: () -> Unit) =
        yerel.oturumAciksa({ oturumSaglayici()?.let { it.kullanici == o.kullanici && it.calisan == o.calisan } == true }, yaz)

    /** Kullanıcının yerleşkesi: meta + cihazdaki son personel listesi (TASARIM §9.2). */
    fun yerleskeBilgisi(o: Oturum = oturum()): YerleskeKurallari.Bilgi =
        YerleskeKurallari.kullaniciYerleskesi(o.metaYerleske, o.kullanici, onbellektenPersonelListesi())

    /** Kaydı yazma engeli (hat ve kayıt sahipliği, TASARIM §9.2 ve §11.1); yoksa null. */
    private fun yetkiHatasi(o: Oturum, kayit: Kayit): String? =
        YerleskeKurallari.kayitYetkiHatasi(o.rol, yerleskeBilgisi(o).yerleske, o.kullanici, kayit)

    /** Ham kayıt listesi (iki hat, tüm girenler) yalnız yöneticiye verilir; amir yalnız [amirRaporu] özetini alır. */
    private fun yoneticiGerekli() {
        if (!oturum().yonetici) throw IslemHatasi("Bu rapor yalnız yöneticiye açıktır")
    }

    private fun hataMetni(e: Throwable): String = when (e) {
        is IOException -> "İnternet bağlantısı yok"
        else -> e.message ?: e.javaClass.simpleName
    }

    /** Kapanan oturumdan sonra bellekteki kuyruğu diskle eşitler. */
    fun yenidenYukle() {
        _kuyruk.value = yerel.kuyrukOku()
    }

    // ------------------------------------------------------------------ personel ve ayarlar

    suspend fun personelGetir(): Veri<List<Personel>> {
        val o = oturum()
        return try {
            val d = github.dosyaOku(o.token, o.veriRepo, "personel.json")
                ?: return Veri(onbellektenPersonel() ?: emptyList(), hata = "Personel listesi (personel.json) veri deposunda yok.")
            val liste = fmJson.decodeFromString(PersonelDosyasi.serializer(), d.icerik).personel
            sakla(o) { yerel.onbellekYaz("personel.json", d.icerik) }
            Veri(liste)
        } catch (e: Exception) {
            val onbellek = onbellektenPersonel()
            Veri(onbellek ?: emptyList(), cevrimdisi = true, hata = hataMetni(e))
        }
    }

    private fun onbellektenPersonel(): List<Personel>? = yerel.onbellekOku("personel.json")?.let {
        try {
            fmJson.decodeFromString(PersonelDosyasi.serializer(), it).personel
        } catch (e: Exception) {
            null
        }
    }

    fun onbellektenPersonelListesi(): List<Personel> = onbellektenPersonel() ?: emptyList()

    suspend fun telafiTurleriGetir(): TelafiTurleri {
        val o = oturum()
        try {
            val d = github.dosyaOku(o.token, o.veriRepo, "ayarlar/telafi-turleri.json")
            if (d != null) {
                val t = fmJson.decodeFromString(TelafiTurleri.serializer(), d.icerik)
                if (t.tum.isNotEmpty() || t.sik.isNotEmpty()) {
                    sakla(o) { yerel.onbellekYaz("telafi-turleri.json", d.icerik) }
                    return t
                }
            }
        } catch (e: Exception) {
            // önbelleğe düş
        }
        return onbellektenTelafi()
    }

    fun onbellektenTelafi(): TelafiTurleri = yerel.onbellekOku("telafi-turleri.json")?.let {
        try {
            fmJson.decodeFromString(TelafiTurleri.serializer(), it).takeIf { t -> t.tum.isNotEmpty() || t.sik.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    } ?: TelafiVarsayilan.VARSAYILAN

    // ------------------------------------------------------------------ kayıt okuma

    private fun onbellekAdi(ay: String, kullanici: String) = "kayit_${ay}_$kullanici.json"

    private fun kuyruktakiler(filtre: (Kayit) -> Boolean): List<Kayit> = _kuyruk.value.map { it.kayit }.filter(filtre)

    /** Bir kullanıcının o aya ait kayıt dosyası (+ gönderilmemiş yerel değişiklikler). */
    suspend fun kullaniciAyKayitlari(ay: String, kullanici: String): Veri<List<Kayit>> {
        val o = oturum()
        val bekleyen = kuyruktakiler { it.giren == kullanici && FmKurallari.ay(it.tarih) == ay }
        return try {
            val d = github.dosyaOku(o.token, o.veriRepo, FmKurallari.kayitYolu(ay, kullanici))
            if (d != null) sakla(o) { yerel.onbellekYaz(onbellekAdi(ay, kullanici), d.icerik) }
            Veri(FmKurallari.bindir(FmKurallari.kayitlariOku(d?.icerik), bekleyen))
        } catch (e: Exception) {
            val onbellek = FmKurallari.kayitlariOku(yerel.onbellekOku(onbellekAdi(ay, kullanici)))
            Veri(FmKurallari.bindir(onbellek, bekleyen), cevrimdisi = true, hata = hataMetni(e))
        }
    }

    /** Ay klasöründeki tüm kullanıcı dosyaları (yönetici raporu ve çakışma kontrolü). */
    suspend fun ayTumKayitlari(ay: String): Veri<List<Kayit>> {
        yoneticiGerekli()
        return ayKayitlariOku(ay)
    }

    private suspend fun ayKayitlariOku(ay: String): Veri<List<Kayit>> {
        val o = oturum()
        val bekleyen = kuyruktakiler { FmKurallari.ay(it.tarih) == ay }
        return try {
            val yollar = github.klasorListele(o.token, o.veriRepo, "kayitlar/$ay")
            val dosyalar = coroutineScope {
                yollar.map { yol -> async { yol to github.dosyaOku(o.token, o.veriRepo, yol) } }.awaitAll()
            }
            val tum = mutableListOf<Kayit>()
            for ((yol, d) in dosyalar) {
                if (d == null) continue
                val kullanici = yol.substringAfterLast('/').removeSuffix(".json")
                sakla(o) { yerel.onbellekYaz(onbellekAdi(ay, kullanici), d.icerik) }
                tum += FmKurallari.kayitlariOku(d.icerik)
            }
            Veri(FmKurallari.bindir(tum, bekleyen))
        } catch (e: Exception) {
            val tum = yerel.onbellekAdlari("kayit_${ay}_").flatMap { ad ->
                FmKurallari.kayitlariOku(yerel.onbellekOku(ad))
            }
            Veri(FmKurallari.bindir(tum, bekleyen), cevrimdisi = true, hata = hataMetni(e))
        }
    }

    /**
     * Yıllık rapor verisi (TASARIM §9.3): git/trees (1 istek) → kayitlar/YYYY-MM/<kullanici>.json blob sha'ları →
     * yerel önbellekte olmayan blob'lar indirilir. ilerleme(islenenAy, 12). Ağ yoksa cihazdaki son ay dosyaları.
     */
    suspend fun yilKayitlari(yil: Int, ilerleme: (Int, Int) -> Unit): Veri<List<Kayit>> {
        yoneticiGerekli()
        return yilKayitlariOku(yil, ilerleme)
    }

    private suspend fun yilKayitlariOku(yil: Int, ilerleme: (Int, Int) -> Unit): Veri<List<Kayit>> {
        val o = oturum()
        val bekleyen = kuyruktakiler { it.tarih.startsWith("$yil-") }
        return try {
            val agac = github.agacListele(o.token, o.veriRepo)
            val kayitDosyalari = agac.filter { KAYIT_YOLU.matches(it.yol) }
            val tum = mutableListOf<Kayit>()
            val buYil = kayitDosyalari.filter { it.yol.startsWith("kayitlar/$yil-") }
            for (ay in 1..12) {
                val onEk = String.format(java.util.Locale.ROOT, "kayitlar/%04d-%02d/", yil, ay)
                for (d in buYil.filter { it.yol.startsWith(onEk) }) {
                    val icerik = yerel.blobOku(d.sha) ?: github.blobOku(o.token, o.veriRepo, d.sha).also { sakla(o) { yerel.blobYaz(d.sha, it) } }
                    tum += FmKurallari.kayitlariOku(icerik)
                }
                ilerleme(ay, 12)
            }
            // Önbellekte yalnız depoda hâlâ var olan kayıt blob'ları kalır.
            yerel.blobTemizle(kayitDosyalari.map { it.sha }.toSet())
            Veri(FmKurallari.bindir(tum, bekleyen))
        } catch (e: Exception) {
            val tum = yerel.onbellekAdlari("kayit_$yil-").flatMap { ad -> FmKurallari.kayitlariOku(yerel.onbellekOku(ad)) }
            ilerleme(12, 12)
            Veri(FmKurallari.bindir(tum, bekleyen), cevrimdisi = true, hata = hataMetni(e))
        }
    }

    /**
     * Vardiya amiri raporu (TASARIM §11): yalnız kişi başına toplamlar. Hat çağırandan alınmaz, oturumdan belirlenir.
     * deger = null: kullanıcının hattı tanımsız.
     */
    suspend fun amirRaporu(donem: AmirRaporHesabi.Donem, ilerleme: (Int, Int) -> Unit): Veri<AmirRaporHesabi.Ozet?> {
        val o = oturum()
        val personel = personelGetir()
        // personelGetir iptali yutar (önbelleğe düşer); bu arada çıkış yapıldıysa devam edilmez.
        currentCoroutineContext().ensureActive()
        val hat = yerleskeBilgisi(o).yerleske ?: return Veri(null, personel.cevrimdisi, personel.hata)
        val kayitlar = if (donem.ay != null) {
            ayKayitlariOku(String.format(java.util.Locale.ROOT, "%04d-%02d", donem.yil, donem.ay))
        } else {
            yilKayitlariOku(donem.yil, ilerleme)
        }
        return Veri(
            AmirRaporHesabi.hesapla(kayitlar.deger, personel.deger, hat, donem, java.time.LocalDate.now()),
            cevrimdisi = kayitlar.cevrimdisi || personel.cevrimdisi,
            hata = kayitlar.hata ?: personel.hata,
        )
    }

    // ------------------------------------------------------------------ kişisel depo eşitlemesi (TASARIM §12.5)

    /** Depodaki güncel personel listesi ve verilen yılların tüm kayıtları. Kuyruk katılmaz; ağ hatası çağırana çıkar. */
    internal suspend fun yayinVerisi(yillar: List<Int>): Pair<List<Personel>, List<Kayit>> {
        val o = oturum()
        val personel = github.dosyaOku(o.token, o.veriRepo, "personel.json")
            ?.let { fmJson.decodeFromString(PersonelDosyasi.serializer(), it.icerik).personel }
            ?: throw IslemHatasi("Personel listesi okunamadı.")
        val agac = github.agacListele(o.token, o.veriRepo)
        // Ağaç okunamadıysa boş gelir; herkese boş liste yayımlanmasın.
        if (agac.none { it.yol == "personel.json" }) throw IslemHatasi("Veri deposu okunamadı.")
        val kayitlar = agac
            .filter { d -> KAYIT_YOLU.matches(d.yol) && yillar.any { d.yol.startsWith("kayitlar/$it-") } }
            .flatMap { d ->
                val icerik = yerel.blobOku(d.sha) ?: github.blobOku(o.token, o.veriRepo, d.sha).also { sakla(o) { yerel.blobYaz(d.sha, it) } }
                FmKurallari.kayitlariOkuKati(icerik)
                    ?: throw IslemHatasi("Bir kayıt dosyası (${d.yol.split('/')[1]}) okunamadı; personel ekranları güncellenmedi.")
            }
        return personel to kayitlar
    }

    /** Ayın depodaki kayıtları (önbellek ve kuyruk olmadan); ağ hatası çağırana çıkar. */
    internal suspend fun ayKayitlariTaze(ay: String): List<Kayit> {
        val o = oturum()
        return github.klasorListele(o.token, o.veriRepo, "kayitlar/$ay")
            .flatMap { FmKurallari.kayitlariOku(github.dosyaOku(o.token, o.veriRepo, it)?.icerik) }
    }

    /**
     * Çakışma kontrolü için karşılaştırma kümesi: yönetici tüm dosyalar, amir kendi dosyası. Personel talebinden açılan
     * kayıtta (tumGirenler) amir için de tüm dosyalar: aynı mesai başka bir amirce girilmiş olabilir (TASARIM §12.6).
     */
    suspend fun cakismaKontrolu(yeni: Kayit, tumGirenler: Boolean = false): List<Kayit> {
        val o = oturum()
        val ay = FmKurallari.ay(yeni.tarih)
        val mevcut = if (o.yonetici || tumGirenler) ayKayitlariOku(ay).deger else kullaniciAyKayitlari(ay, o.kullanici).deger
        return FmKurallari.cakisanlar(yeni, mevcut)
    }

    // ------------------------------------------------------------------ yazma ve kuyruk

    private suspend fun kuyrugaEkle(o: Oturum, kayit: Kayit, islem: String) = kuyrukKilidi.withLock {
        val liste = _kuyruk.value.toMutableList()
        val sira = liste.indexOfFirst { it.kayit.id == kayit.id }
        if (sira >= 0) {
            val onceki = liste[sira].islem
            // Henüz gönderilmemiş yeni kayıt düzenlenirse hâlâ "ekle"dir; silme her zaman "sil".
            val yeniIslem = if (onceki == "ekle" && islem == "guncelle") "ekle" else islem
            liste[sira] = KuyrukOgesi(yeniIslem, kayit, o.kullanici)
        } else {
            liste += KuyrukOgesi(islem, kayit, o.kullanici)
        }
        sakla(o) { yerel.kuyrukYaz(liste) }
        _kuyruk.value = liste
    }

    /**
     * Kaydı kuyruğa alır ve hemen göndermeyi dener. Kaydetme anında yerleşke ve kayıt sahipliği yetkisi denetlenir:
     * yetkisizse kayıt yapılmaz, kuyruğa da alınmaz (IslemHatasi).
     */
    suspend fun kaydet(kayit: Kayit, islem: String): KaydetSonucu {
        val o = oturum()
        yetkiHatasi(o, kayit)?.let { throw IslemHatasi(it) }
        kuyrugaEkle(o, kayit, islem)
        val rapor = kuyruguGonder()
        val hala = _kuyruk.value.any { it.kayit.id == kayit.id }
        return if (hala) KaydetSonucu(KaydetDurumu.SIRADA, rapor.hata) else KaydetSonucu(KaydetDurumu.GONDERILDI)
    }

    /** Bekleyen tüm kayıtları göndermeyi dener. Ağ hatasında durur. Yerleşke yetkisi olmayanlar kuyrukta kalır. */
    suspend fun kuyruguGonder(): GonderimRaporu {
        val o = oturumSaglayici()?.takeIf { !it.calisan } ?: return GonderimRaporu(0, _kuyruk.value.size, null)
        return kuyrukKilidi.withLock {
            var gonderilen = 0
            var sonHata: String? = null
            val (gonderilecek, yetkisizler) = YerleskeKurallari.kuyrukAyir(_kuyruk.value.toList()) { yetkiHatasi(o, it.kayit) == null }
            _yetkisiz.value = yetkisizler.map { it.kayit.id }.toSet()
            yetkisizler.firstOrNull()?.let { sonHata = "${yetkisizler.size} kayıt: ${yetkiHatasi(o, it.kayit)}" }
            for (oge in gonderilecek) {
                try {
                    tekGonder(oge)
                    val kalan = _kuyruk.value.filterNot { it.kayit.id == oge.kayit.id }
                    sakla(o) { yerel.kuyrukYaz(kalan) }
                    _kuyruk.value = kalan
                    gonderilen++
                } catch (e: IOException) {
                    sonHata = "İnternet bağlantısı yok"
                    break
                } catch (e: HttpHatasi) {
                    sonHata = e.message
                    if (e.kod == 401 || e.kod == 403) break
                } catch (e: Exception) {
                    sonHata = hataMetni(e)
                }
            }
            GonderimRaporu(gonderilen, _kuyruk.value.size, sonHata)
        }
    }

    private suspend fun tekGonder(oge: KuyrukOgesi) {
        val o = oturum()
        val kayit = oge.kayit
        val yol = FmKurallari.kayitYolu(kayit)
        val mesaj = "FM: ${oge.yapan} ${kayit.tarih} ${kayit.sicil} ${oge.islem}"
        var tekrar = 0
        while (true) {
            val mevcut = github.dosyaOku(o.token, o.veriRepo, yol)
            val birlesim = FmKurallari.birlestir(mevcut?.icerik, kayit.giren, kayit)
            if (!birlesim.degisti) {
                mevcut?.let { m -> sakla(o) { yerel.onbellekYaz(onbellekAdi(FmKurallari.ay(kayit.tarih), kayit.giren), m.icerik) } }
                return
            }
            try {
                github.dosyaYaz(o.token, o.veriRepo, yol, birlesim.json, mevcut?.sha, mesaj)
                sakla(o) { yerel.onbellekYaz(onbellekAdi(FmKurallari.ay(kayit.tarih), kayit.giren), birlesim.json) }
                return
            } catch (e: CakismaHatasi) {
                tekrar++
                if (tekrar > 3) throw HttpHatasi(e.kod, "Kayıt dosyası 3 denemede güncellenemedi (çakışma). Daha sonra tekrar denenecek.")
            }
        }
    }
}
