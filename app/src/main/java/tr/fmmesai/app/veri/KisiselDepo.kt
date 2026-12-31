package tr.fmmesai.app.veri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.HesapKaydi
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.HesaplarDosyasi
import tr.fmmesai.app.kripto.KisiselErisim
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth

/** Açılmış hesap listesi. okunamayan: çözülemeyen kayıt sayısı. */
class HesapListesi(val erisim: KisiselErisim, val metalar: List<HesapMeta>, val okunamayan: Int)

/** fm-veri/personel-hesaplari.json (TASARIM §12.2). Yalnız amir/yönetici oturumuyla. */
class HesapDeposu(private val github: GitHubIstemci) {

    private class Acik(val dosya: HesaplarDosyasi, val erisim: KisiselErisim, val cozulen: List<Pair<HesapKaydi, HesapMeta?>>)

    private fun ac(metin: String, k: ByteArray): Acik {
        val d = try {
            HesapKripto.oku(metin)
        } catch (e: Exception) {
            throw IslemHatasi("Personel hesap listesi okunamadı.")
        }
        val e = HesapKripto.erisimCoz(d.erisim, k)
            ?: throw IslemHatasi("Erişim anahtarları yenilenmiş. Oturumu kapatıp yeniden giriş yapın.")
        return Acik(d, e, d.hesaplar.map { it to HesapKripto.metaCoz(it, k) })
    }

    /** Dosya yoksa (kişisel depo kurulmamış) null. */
    suspend fun oku(o: Oturum): HesapListesi? {
        val d = github.dosyaOku(o.token, o.veriRepo, DOSYA) ?: return null
        val a = ac(d.icerik, FmKripto.b64Coz(o.k))
        val m = a.cozulen.mapNotNull { it.second }
        return HesapListesi(a.erisim, m, a.dosya.okunamayan.size + a.cozulen.size - m.size)
    }

    /**
     * Listeyi taze içerik üzerinden değiştirir; yalnız değişen kayıt yeniden şifrelenir, çözülemeyenler korunur.
     * Arada başkası yazarsa yeniden (en çok 4 kez).
     */
    suspend fun guncelle(o: Oturum, mesaj: String, degistir: (List<HesapMeta>) -> List<HesapMeta>) {
        val k = FmKripto.b64Coz(o.k)
        var deneme = 0
        while (true) {
            val d = github.dosyaOku(o.token, o.veriRepo, DOSYA) ?: throw IslemHatasi("Personel hesap listesi bulunamadı; PC'den kurulum yapılmalı.")
            val a = ac(d.icerik, k)
            val eski = a.cozulen.mapNotNull { it.second }
            val yeni = degistir(eski)
            if (yeni == eski) return
            val duran = a.cozulen.filter { (_, m) -> m == null || m in yeni }.map { it.first }
            val yazilan = yeni.filter { it !in eski }.map { HesapKripto.metaSifrele(k, it) }
            try {
                github.dosyaYaz(o.token, o.veriRepo, DOSYA, HesapKripto.yaz(a.dosya.copy(hesaplar = duran + yazilan)), d.sha, mesaj)
                return
            } catch (e: CakismaHatasi) {
                if (++deneme > 4) throw IslemHatasi("Hesap listesi aynı anda başka bir işlemle değişti. Lütfen tekrar deneyin.")
            }
        }
    }

    companion object {
        const val DOSYA = "personel-hesaplari.json"
    }
}

/** Amir/yönetici ekranındaki talep. kayit: düzeltilecek kaydın güncel hâli (silinmiş/bulunamamışsa null). */
data class GelenTalep(
    val meta: HesapMeta,
    val yol: String,
    val talep: Talep,
    val kayit: Kayit?,
    /** Kaydı girildi; kabul kararı gönderilmeyi bekliyor (ikinci kez açılmasın). */
    val kabulBekliyor: Boolean = false,
) {
    val bekliyor: Boolean get() = talep.acik && !kabulBekliyor
}

/** Kayıt fm-veri'ye ulaşınca kabul edilecek talep (çevrimdışı kaydetmede cihazda bekler). */
@Serializable
data class BekleyenKabul(
    val yol: String,
    val pid: String,
    val olusturma: String,
    val kayitId: String,
    val ay: String,
    val guncellemeZamani: String,
    val baslangic: String,
    val bitis: String,
    /** Cihazda beklemeye başladığı an (süre sınırı için). */
    val eklenme: String,
)

/** Kişisel depo (fm-kisisel) — amir/yönetici tarafı: eşitleme (§12.5) ve talepler (§12.6). */
class KisiselDepo(
    private val github: GitHubIstemci,
    private val yerel: YerelDepo,
    private val ayar: AyarDeposu,
    private val hesaplar: HesapDeposu,
    private val kayitlar: KayitDeposu,
    private val ayarRepo: (Oturum) -> String,
    private val oturumSaglayici: () -> Oturum?,
    private val bugun: () -> LocalDate = TalepKurallari::bugun,
) {
    private val yayinKilidi = Mutex()
    private val kabulKilidi = Mutex()

    private val _acikTalep = MutableStateFlow(0)
    /** Bu kullanıcıyı bekleyen açık talep sayısı (menü rozeti). */
    val acikTalep: StateFlow<Int> = _acikTalep.asStateFlow()

    /** Kişisel depo kuruluysa amir/yönetici oturumu; değilse null. */
    private fun oturum(): Oturum? = oturumSaglayici()?.takeIf { !it.calisan && it.kisisel != null }

    fun sifirla() {
        _acikTalep.value = 0
    }

    private suspend fun <T, R> paralel(liste: List<T>, islem: suspend (T) -> R): List<R> =
        liste.chunked(8).flatMap { parca -> coroutineScope { parca.map { async { islem(it) } }.awaitAll() } }

    private suspend fun blob(o: Oturum, sha: String): String =
        yerel.kisiselBlobOku(sha) ?: github.blobOku(o.kisisel!!.token, o.kisisel.kisiselRepo, sha).also { sakla(o) { yerel.kisiselBlobYaz(sha, it) } }

    private fun sakla(o: Oturum, yaz: () -> Unit) =
        yerel.oturumAciksa({ oturumSaglayici()?.let { it.kullanici == o.kullanici && it.calisan == o.calisan } == true }, yaz)

    private suspend fun kisiler(o: Oturum): List<HesapMeta> = hesaplar.oku(o)?.metalar.orEmpty()

    /** Depodaki bütün yollar. Depoya erişilemiyorsa (silinmiş, yetkisiz) boş liste değil hata. */
    suspend fun dosyalar(): Set<String> = agac(oturum() ?: throw IslemHatasi("Oturum açık değil.")).keys

    private suspend fun agac(o: Oturum): Map<String, String> =
        github.agacListele(o.kisisel!!.token, o.kisisel.kisiselRepo).associate { it.yol to it.sha }
            .ifEmpty { throw HttpHatasi(404, "Kişisel depo okunamadı (404)") } // README hep vardır

    /** Açık klasörler: her hesap ve yeni daveti yarıda kaldığı için hâlâ önceki klasörüyle çalışan telefon (§12.3). */
    private fun acikKlasorler(metalar: List<HesapMeta>, yollar: Set<String>): List<HesapMeta> = metalar.flatMap { m ->
        listOf(m) + m.eski.filter { KisiselKurallari.davetYolu(it.pid) in yollar }.map { m.copy(pid = it.pid, kp = it.kp, eski = emptyList()) }
    }.filter { KisiselKurallari.iptalIsareti(it.pid) !in yollar }

    /** Her personelin dosyalarını fm-veri'ye eşitler; yazılan dosya sayısını döner. Ağ hatası çağırana çıkar. */
    suspend fun yayimla(): Int = yayinKilidi.withLock {
        val o = oturum() ?: return 0
        val e = o.kisisel!!
        val k = FmKripto.b64Coz(o.k)
        var deneme = 0
        while (true) {
            // Sıra önemli (§12.5): önce hedefin ref'i, sonra kaynak. Böylece eski veri yeninin üstüne yazılamaz.
            val ref = github.anaDalSha(e.token, e.kisiselRepo)
            val hepsi = kisiler(o)
            val agac = github.agacListele(e.token, e.kisiselRepo, ref).associate { it.yol to it.sha }
            val metalar = acikKlasorler(hepsi, agac.keys)
            val silinecek = KisiselKurallari.temizlenecekler(agac.keys)
            if (metalar.isEmpty() && silinecek.isEmpty()) return 0
            val kl = ayar.tazeOku(ayarRepo(o), "kullanicilar.json", o.token) ?: throw IslemHatasi("Kullanıcı listesi bulunamadı.")
            val girebilenler = FmKripto.kullanicilarOku(kl).kullanicilar.filter { !it.gecici }.mapNotNull {
                try {
                    FmKripto.metaCoz(it, k)
                } catch (ex: Exception) {
                    null
                }
            }
            val yil = bugun().year
            val yillar = listOf(yil - 1, yil)
            val (personel, tum) = kayitlar.yayinVerisi(yillar)
            val yollar = metalar.flatMap { m ->
                listOf(KisiselKurallari.profilYolu(m.pid)) + yillar.map { KisiselKurallari.yilYolu(m.pid, it) }
            }.filter { it in agac }
            val mevcut = paralel(yollar) { it to blob(o, agac.getValue(it)) }.toMap()
            yerel.kisiselBlobTemizle(agac.values.toSet())
            val simdi = FmKurallari.simdi()
            val farklar: Map<String, String?> = withContext(Dispatchers.Default) {
                metalar.flatMap { m ->
                    KisiselKurallari.farklar(
                        FmKripto.b64Coz(m.kp),
                        KisiselKurallari.profil(m, girebilenler, personel, k, simdi),
                        m.pid,
                        yillar.map { KisiselKurallari.yilDosyasi(m.kullanici, it, tum, simdi) },
                    ) { mevcut[it] }.entries
                }.associate { it.key to it.value }
            } + silinecek.associateWith { null }
            if (farklar.isEmpty()) return 0
            try {
                github.topluYaz(e.token, e.kisiselRepo, ref, farklar, "yayim")
                return farklar.size
            } catch (ex: CakismaHatasi) {
                if (++deneme > 3) throw IslemHatasi("Personel ekranları güncellenemedi (çakışma). Daha sonra yeniden denenecek.")
            }
        }
        @Suppress("UNREACHABLE_CODE")
        0
    }

    /** fm-kisisel'i tek commit'te değiştirir; dal bu arada ilerlediyse taze ağaçla baştan. */
    private suspend fun degistir(mesaj: String, hesapla: suspend (o: Oturum, agac: Map<String, String>) -> Map<String, String?>) {
        val o = oturum() ?: throw IslemHatasi("Oturum açık değil.")
        val e = o.kisisel!!
        var deneme = 0
        while (true) {
            val ref = github.anaDalSha(e.token, e.kisiselRepo)
            val degisen = hesapla(o, github.agacListele(e.token, e.kisiselRepo, ref).associate { it.yol to it.sha })
            if (degisen.isEmpty()) return
            try {
                github.topluYaz(e.token, e.kisiselRepo, ref, degisen, mesaj)
                return
            } catch (ex: CakismaHatasi) {
                if (++deneme > 3) throw IslemHatasi("Kişisel depo şu an yazılamadı (çakışma). Tekrar deneyin.")
            }
        }
    }

    private fun kapatma(agac: Map<String, String>, pid: String): Map<String, String?> {
        val silinen: Map<String, String?> = agac.keys.filter { KisiselKurallari.kisininDosyasiMi(it, pid) }.associateWith { null }
        val isaret = KisiselKurallari.iptalIsareti(pid)
        return if (isaret in agac) silinen else silinen + (isaret to "iptal")
    }

    /**
     * Davetin deposu tarafı, tek commit (§12.3 adım 2): davet durumu yazılır; önceki davetlerin açık/kapalı talepleri yeni
     * anahtarla yeni klasöre taşınır, eski klasörler kapatılır. Bundan sonra eski telefon ve eski davet geçersizdir.
     */
    suspend fun davetYaz(meta: HesapMeta) = degistir("davet") { o, agac ->
        if (KisiselKurallari.iptalIsareti(meta.pid) in agac) throw IslemHatasi("Bu kişiye bu sırada başka bir davet verilmiş. Listeyi yenileyin.")
        val kp = FmKripto.b64Coz(meta.kp)
        val sonuc = LinkedHashMap<String, String?>()
        for (e in meta.eski.filter { KisiselKurallari.iptalIsareti(it.pid) !in agac }) {
            for ((yol, sha) in agac.filterKeys { it.startsWith(KisiselKurallari.talepKlasoru(e.pid)) }) {
                val yeniYol = KisiselKurallari.talepKlasoru(meta.pid) + yol.removePrefix(KisiselKurallari.talepKlasoru(e.pid))
                if (yeniYol in agac || yeniYol in sonuc) continue
                val d = KisiselKurallari.talepOku(FmKripto.b64Coz(e.kp), yol, blob(o, sha)) ?: continue
                sonuc[yeniYol] = KisiselKurallari.talepZarfla(kp, yeniYol, d)
            }
            sonuc += kapatma(agac, e.pid)
        }
        val yol = KisiselKurallari.davetYolu(meta.pid)
        sonuc[yol] = KisiselKurallari.davetZarfla(kp, yol, DavetDurumu(ad = meta.ad, sonGecerlilik = meta.davetSon.orEmpty()))
        sonuc
    }

    /** Hesabın kişisel dosyalarını siler ve kalıcı iptal işaretini koyar (tek commit). Yeniden çağrılabilir. */
    suspend fun kapat(meta: HesapMeta) = degistir("iptal") { _, agac ->
        val pidler = listOf(meta.pid) + meta.eski.map { it.pid }.filter { p -> agac.keys.any { KisiselKurallari.kisininDosyasiMi(it, p) } }
        pidler.fold(emptyMap<String, String?>()) { t, p -> t + kapatma(agac, p) }
    }

    /** Kullanıcı listesi için: pid → davet durumu. iptal: kapatma yarıda kalmış hesaplar. */
    class DavetDurumlari(val durumlar: Map<String, DavetDurumu>, val iptal: Set<String>)

    suspend fun davetDurumlari(metalar: List<HesapMeta>): DavetDurumlari {
        val o = oturum() ?: return DavetDurumlari(emptyMap(), emptySet())
        val agac = agac(o)
        val durumlar = paralel(metalar) { m ->
            val yol = KisiselKurallari.davetYolu(m.pid)
            m.pid to agac[yol]?.let { KisiselKurallari.davetOku(FmKripto.b64Coz(m.kp), yol, blob(o, it)) }
        }
        return DavetDurumlari(
            durumlar.mapNotNull { (p, d) -> d?.let { p to it } }.toMap(),
            metalar.map { it.pid }.filter { KisiselKurallari.iptalIsareti(it) in agac }.toSet(),
        )
    }

    /** Son üç ayın bu kullanıcıya ait talepleri: açıklar üstte, sonra yeniden eskiye. */
    suspend fun talepler(): List<GelenTalep> {
        val o = oturum() ?: return emptyList()
        val e = o.kisisel!!
        val k = FmKripto.b64Coz(o.k)
        val tumDosyalar = github.agacListele(e.token, e.kisiselRepo)
        val kisiler = acikKlasorler(kisiler(o), tumDosyalar.mapTo(HashSet()) { it.yol }).associateBy { it.pid }
        val buAy = YearMonth.from(bugun())
        val aylar = (0L..2L).map { buAy.minusMonths(it).toString() }
        val dosyalar = tumDosyalar.filter {
            val p = it.yol.split('/')
            p.size == 4 && p[0] == "t" && p[1] in kisiler && p[2] in aylar
        }
        val acilan = paralel(dosyalar) { d ->
            val m = kisiler.getValue(d.yol.split('/')[1])
            KisiselKurallari.talepOku(FmKripto.b64Coz(m.kp), d.yol, blob(o, d.sha))?.talepler.orEmpty().map { Triple(m, d.yol, it) }
        }.flatten()
        val kayitHaritasi = acilan.filter { it.third.duzeltme }.map { FmKurallari.ay(it.third.tarih) }.distinct()
            .flatMap { kayitlar.ayKayitlariTaze(it) }.let { KisiselKurallari.tekille(it) }.associateBy { it.id }
        val kabuller = bekleyenKabuller().map { talepKimligi(it.yol) to it.olusturma }.toSet()
        val kimligim = HesapKripto.sorumluKimligi(k, o.kullanici)
        val sonuc = acilan.mapNotNull { (m, yol, t) ->
            // Başkasının kaydı için düzeltme istenemez: sicil uyuşmuyorsa kayıt yok sayılır.
            val kayit = t.kayitId?.let { kayitHaritasi[it] }?.takeIf { FmKurallari.sicilNormal(it.sicil) == FmKurallari.sicilNormal(m.kullanici) }
            if (!TalepKurallari.banaMi(t, kayit, o.rol, o.kullanici, kimligim)) null
            else GelenTalep(m, yol, t, kayit?.takeIf { !it.silindi }, kabulBekliyor = t.acik && (talepKimligi(yol) to t.olusturma) in kabuller)
        }.sortedWith(compareBy<GelenTalep> { !it.bekliyor }.thenByDescending { it.talep.olusturma })
        _acikTalep.value = sonuc.count { it.bekliyor }
        return sonuc
    }

    private suspend fun kapat(o: Oturum, yol: String, kp: ByteArray, olusturma: String, durum: String, gerekce: String?) {
        val e = o.kisisel!!
        talepYaz(github, e.token, e.kisiselRepo, yol, kp) { TalepKurallari.kapat(it, olusturma, durum, o.ad, gerekce, FmKurallari.simdi()) }
    }

    suspend fun reddet(g: GelenTalep, gerekce: String) {
        val o = oturum() ?: throw IslemHatasi("Oturum açık değil.")
        agIletisiyle { kapat(o, g.yol, FmKripto.b64Coz(g.meta.kp), g.talep.olusturma, TalepKurallari.RET, gerekce) }
    }

    // ------------------------------------------------------------------ kabul: kayıt depoya ulaşınca

    private val kabulTuru = ListSerializer(BekleyenKabul.serializer())

    /** Klasörden bağımsız kimlik: yeni davette talep başka klasöre taşınır. */
    private fun talepKimligi(yol: String) = yol.split('/').drop(2).joinToString("/")

    private fun bekleyenKabuller(): List<BekleyenKabul> = yerel.onbellekOku(KABUL_DOSYASI)?.let {
        try {
            fmJson.decodeFromString(kabulTuru, it)
        } catch (e: Exception) {
            null
        }
    }.orEmpty()

    private fun kabulleriYaz(o: Oturum, l: List<BekleyenKabul>) =
        sakla(o) { yerel.onbellekYaz(KABUL_DOSYASI, fmJson.encodeToString(kabulTuru, l)) }

    /** Talep hâlâ açık mı (kaydetmeden hemen önce)? Ağ yoksa null. */
    suspend fun acikMi(g: GelenTalep): Boolean? {
        val o = oturum() ?: return null
        return try {
            val d = github.dosyaOku(o.kisisel!!.token, o.kisisel.kisiselRepo, g.yol) ?: return false
            KisiselKurallari.talepOku(FmKripto.b64Coz(g.meta.kp), g.yol, d.icerik)?.talepler.orEmpty()
                .any { it.acik && it.olusturma == g.talep.olusturma }
        } catch (e: IOException) {
            null
        } catch (e: HttpHatasi) {
            null
        }
    }

    /** Kaydetmeden ÖNCE çağrılır: uygulama arada kapanırsa kayıt gidip talep açık kalmasın. */
    suspend fun kabulBeklet(g: GelenTalep, kayit: Kayit) = kabulKilidi.withLock {
        val o = oturum() ?: return@withLock
        val yeni = BekleyenKabul(
            g.yol, g.meta.pid, g.talep.olusturma, kayit.id, FmKurallari.ay(kayit.tarih), kayit.guncellemeZamani,
            kayit.baslangic, kayit.bitis, FmKurallari.simdi(),
        )
        kabulleriYaz(o, bekleyenKabuller().filterNot { it.yol == yeni.yol && it.olusturma == yeni.olusturma } + yeni)
        _acikTalep.value = (_acikTalep.value - 1).coerceAtLeast(0)
    }

    /** Kayıt yapılamadıysa (yetki) bekleyen karar geri alınır. */
    suspend fun kabulVazgec(g: GelenTalep) = kabulKilidi.withLock {
        val o = oturum() ?: return@withLock
        kabulleriYaz(o, bekleyenKabuller().filterNot { it.yol == g.yol && it.olusturma == g.talep.olusturma })
        _acikTalep.value += 1
    }

    private enum class KabulKarari { KABUL, BEKLE, DEGISMIS }

    /** Depodaki kayıt, talep için girilen kayıt mı? Henüz görünmüyorsa beklenir; sonradan başkası başka saat yazdıysa kabul edilmez. */
    private fun karar(b: BekleyenKabul, kayit: Kayit?, o: Oturum): KabulKarari {
        if (kayit == null) return KabulKarari.BEKLE
        val fark = KisiselKurallari.zaman(kayit.guncellemeZamani).compareTo(KisiselKurallari.zaman(b.guncellemeZamani))
        return when {
            fark < 0 -> KabulKarari.BEKLE
            kayit.silindi -> KabulKarari.DEGISMIS
            fark == 0 && kayit.guncellemeZamani == b.guncellemeZamani -> KabulKarari.KABUL
            kayit.baslangic == b.baslangic && kayit.bitis == b.bitis -> KabulKarari.KABUL
            kayit.guncelleyen == o.kullanici -> KabulKarari.KABUL
            else -> KabulKarari.DEGISMIS
        }
    }

    private fun suresiGecti(b: BekleyenKabul): Boolean =
        KisiselKurallari.zaman(FmKurallari.simdi()) - KisiselKurallari.zaman(b.eklenme) > KABUL_AZAMI_SN

    /**
     * Kaydı depoya ulaşmış talepleri kabul eder. Geçici sorunda (ağ, okunamayan liste, çakışma) karar cihazda kalır.
     * Kullanıcıya gösterilecek uyarıları döner.
     */
    suspend fun kabulleriIsle(): List<String> = kabulKilidi.withLock {
        val o = oturum() ?: return emptyList()
        val uyarilar = mutableListOf<String>()
        for (b in bekleyenKabuller()) {
            if (kayitlar.kuyruk.value.any { it.kayit.id == b.kayitId }) continue
            try {
                val kayit = kayitlar.ayKayitlariTaze(b.ay).let { KisiselKurallari.tekille(it) }.firstOrNull { it.id == b.kayitId }
                val hepsi = kisiler(o)
                val m = hepsi.firstOrNull { it.pid == b.pid }
                    ?: acikKlasorler(hepsi, dosyalar()).firstOrNull { it.pid == b.pid }
                    ?: hepsi.firstOrNull { m -> m.eski.any { it.pid == b.pid } } // talep yeni klasöre taşınmış
                val k = karar(b, kayit, o)
                when {
                    k == KabulKarari.DEGISMIS -> uyarilar += "Kayıt başka bir cihazda değişmiş; talep açık bırakıldı."
                    k == KabulKarari.KABUL && m != null -> kapat(o, b.yol.replace(b.pid, m.pid), FmKripto.b64Coz(m.kp), b.olusturma, TalepKurallari.KABUL, null)
                    !suresiGecti(b) -> continue
                    else -> uyarilar += "Bir talebin kaydı bulunamadı; talep açık bırakıldı."
                }
            } catch (e: IOException) {
                break
            } catch (e: HttpHatasi) {
                break
            } catch (e: TalepKapandi) {
                uyarilar += "Kayıt kaydedildi, ancak talep: ${e.message}"
            } catch (e: IslemHatasi) {
                continue
            }
            kabulleriYaz(o, bekleyenKabuller() - b)
        }
        uyarilar
    }

    private companion object {
        const val KABUL_DOSYASI = "talep-kabul.json"
        const val KABUL_AZAMI_SN = 7L * 24 * 60 * 60
    }
}

/** Ağ ve GitHub hatalarını kullanıcı iletisine çevirir. */
internal suspend fun <T> agIletisiyle(blok: suspend () -> T): T = try {
    blok()
} catch (e: IOException) {
    throw IslemHatasi("İnternet bağlantısı yok veya yanıt alınamadı. Talep listesini yenileyin; işlem görünmüyorsa tekrar deneyin.")
} catch (e: HttpHatasi) {
    throw IslemHatasi("İşlem yapılamadı: ${e.message}")
}

/** Talep dosyasını taze içerik üzerinden değiştirir; çakışmada yeniden okur (en çok 4 kez). */
internal suspend fun talepYaz(
    github: GitHubIstemci,
    token: String,
    repo: String,
    yol: String,
    kp: ByteArray,
    degistir: (TalepDosyasi?) -> TalepDosyasi,
) {
    var deneme = 0
    while (true) {
        val d = github.dosyaOku(token, repo, yol)
        val eski = d?.let { KisiselKurallari.talepOku(kp, yol, it.icerik) }
        val yeni = degistir(eski)
        if (yeni == eski) return // daha önce yazılmış, yanıtı kaybolmuş
        try {
            github.dosyaYaz(token, repo, yol, KisiselKurallari.talepZarfla(kp, yol, yeni), d?.sha, "talep")
            return
        } catch (e: CakismaHatasi) {
            if (++deneme > 4) throw IslemHatasi("Talep şu an yazılamadı, tekrar deneyin.")
        }
    }
}

/** Personelin kendi verisi (TASARIM §12.7). Yalnız fm-kisisel'e ve kendi klasörüne erişir. */
class CalisanDepo(
    private val github: GitHubIstemci,
    private val yerel: YerelDepo,
    private val oturumSaglayici: () -> Oturum?,
    private val bugun: () -> LocalDate = TalepKurallari::bugun,
) {
    private class Erisim(val token: String, val repo: String, val pid: String, val kp: ByteArray)

    private fun erisim(): Erisim {
        val o = oturumSaglayici()?.takeIf { it.calisan } ?: throw IslemHatasi("Oturum açık değil.")
        val e = o.kisisel ?: throw IslemHatasi("Erişim bilgisi eksik. Yeniden giriş yapın.")
        return Erisim(e.token, e.kisiselRepo, o.pid.orEmpty(), FmKripto.b64Coz(o.kp.orEmpty()))
    }

    /** Dosyayı okur; ağ yoksa cihazdaki şifreli kopyayı kullanır. deger null: henüz yayımlanmamış. */
    private suspend fun <T> oku(yol: String, ac: (ByteArray, String, String) -> T?): Veri<T?> {
        val e = erisim()
        val ad = "kisisel_$yol"
        return try {
            val zarf = github.dosyaOku(e.token, e.repo, yol)?.icerik
                ?: return Veri(yerel.onbellekOku(ad)?.let { ac(e.kp, yol, it) })
            val deger = ac(e.kp, yol, zarf) ?: return Veri(null, hata = "Veriniz okunamadı. Bir sonraki eşitlemede düzelir.")
            yerel.oturumAciksa({ oturumSaglayici()?.pid == e.pid }) { yerel.onbellekYaz(ad, zarf) }
            Veri(deger)
        } catch (ex: IOException) {
            Veri(yerel.onbellekOku(ad)?.let { ac(e.kp, yol, it) }, cevrimdisi = true, hata = "İnternet bağlantısı yok")
        } catch (ex: HttpHatasi) {
            Veri(yerel.onbellekOku(ad)?.let { ac(e.kp, yol, it) }, cevrimdisi = true, hata = ex.message)
        }
    }

    suspend fun profil(): Veri<ProfilDosyasi?> = oku(KisiselKurallari.profilYolu(erisim().pid), KisiselKurallari::profilOku)

    suspend fun yil(yil: Int): Veri<YilDosyasi?> = oku(KisiselKurallari.yilYolu(erisim().pid, yil), KisiselKurallari::yilOku)

    private suspend fun ayTalepleri(e: Erisim, ay: String): List<Talep> =
        github.klasorListele(e.token, e.repo, "t/${e.pid}/$ay").flatMap { yol ->
            github.dosyaOku(e.token, e.repo, yol)?.let { KisiselKurallari.talepOku(e.kp, yol, it.icerik) }?.talepler.orEmpty()
        }

    /** Son üç ayın kendi talepleri: açıklar üstte. */
    suspend fun talepler(): Veri<List<Talep>> {
        val e = erisim()
        val ay = YearMonth.from(bugun())
        return try {
            Veri((0L..2L).flatMap { ayTalepleri(e, ay.minusMonths(it).toString()) }
                .sortedWith(compareBy<Talep> { !it.acik }.thenByDescending { it.olusturma }))
        } catch (ex: IOException) {
            Veri(emptyList(), cevrimdisi = true, hata = "İnternet bağlantısı yok")
        } catch (ex: HttpHatasi) {
            Veri(emptyList(), cevrimdisi = true, hata = ex.message)
        }
    }

    /** Hesap kapatılmış ya da yeni davet verilmişse klasöre yazılan talep kimseye ulaşmaz. */
    private suspend fun kapandiysaDur(e: Erisim) {
        if (github.dosyaOku(e.token, e.repo, KisiselKurallari.iptalIsareti(e.pid)) != null) {
            throw IslemHatasi("Bu telefondaki hesabınız kapatıldı; talep gönderilmedi. Yöneticinizden yeni davet isteyin.")
        }
    }

    /** Kurallar taze veriyle burada da denetlenir (ekran denetimi atlansa bile, §12.6). */
    suspend fun gonder(t: Talep) = agIletisiyle {
        val e = erisim()
        TalepKurallari.ayHatasi(t.tarih, bugun())?.let { throw IslemHatasi(it) }
        kapandiysaDur(e)
        val yilYolu = KisiselKurallari.yilYolu(e.pid, t.tarih.take(4).toInt())
        val listem = github.dosyaOku(e.token, e.repo, yilYolu)?.let { KisiselKurallari.yilOku(e.kp, yilYolu, it.icerik) }?.kayitlar.orEmpty()
        val kayit = if (t.duzeltme) listem.firstOrNull { it.id == t.kayitId } else null
        val sorumlular = if (t.duzeltme) emptyList() else profil().deger?.sorumlular.orEmpty()
        TalepKurallari.gonderimHatasi(t, kayit, ayTalepleri(e, FmKurallari.ay(t.tarih)), sorumlular, bugun(), listem)
            ?.let { throw IslemHatasi(it) }
        val gonderilecek = t.copy(eskiBaslangic = kayit?.baslangic, eskiBitis = kayit?.bitis)
        talepYaz(github, e.token, e.repo, TalepKurallari.yol(e.pid, t), e.kp) { TalepKurallari.ekle(it, gonderilecek) }
        kapandiysaDur(e) // yazarken kapatıldıysa da "gönderildi" denmez
    }

    suspend fun geriCek(t: Talep) = agIletisiyle {
        val e = erisim()
        talepYaz(github, e.token, e.repo, TalepKurallari.yol(e.pid, t), e.kp) {
            TalepKurallari.kapat(it, t.olusturma, TalepKurallari.GERI, null, null, FmKurallari.simdi())
        }
    }
}
