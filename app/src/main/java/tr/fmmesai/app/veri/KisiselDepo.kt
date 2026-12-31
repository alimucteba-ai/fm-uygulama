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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.HesapKaydi
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.HesapMeta
import tr.fmmesai.app.kripto.HesaplarDosyasi
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth

/** fm-hesap/hesaplar.json okuma ve tek commit'lik yazma (TASARIM §12.3, §3.5). */
class HesapDeposu(private val github: GitHubIstemci, private val ayar: AyarDeposu) {

    fun varsayilanRepo(sahip: String) = "$sahip/fm-hesap"

    private fun coz(metin: String?): HesaplarDosyasi = try {
        metin?.let { HesapKripto.oku(it) } ?: HesaplarDosyasi()
    } catch (e: Exception) {
        throw IslemHatasi("Personel hesap listesi okunamadı.")
    }

    suspend fun oku(repo: String, token: String): HesaplarDosyasi = coz(ayar.tazeOku(repo, DOSYA, token))

    /**
     * Kimliksiz okuma (giriş). Depo yoksa null. api = false: raw (gecikebilir; hatada null, ardından API denenir),
     * true: API (taze; HTTP hatası çağırana çıkar ki "şifre hatalı" sanılmasın).
     */
    suspend fun acikOku(repo: String, api: Boolean): HesaplarDosyasi? {
        if (api) return github.apiHamDosya(repo, DOSYA, null)?.let { coz(it) }
        return try {
            github.acikDosya(repo, DOSYA)?.let { coz(it) }
        } catch (e: IOException) {
            throw e
        } catch (e: HttpHatasi) {
            null
        } catch (e: IslemHatasi) {
            null
        }
    }

    /** Taze okuma; dosya yoksa null. */
    suspend fun okuVarsa(repo: String, token: String): HesaplarDosyasi? = ayar.tazeOku(repo, DOSYA, token)?.let { coz(it) }

    /** Yalnız `h` kaydını değiştirir; hesapla null dönerse siler. Arada başkası yazarsa taze veriyle yeniden (en çok 3). */
    suspend fun guncelle(token: String, repo: String, mesaj: String, h: String, hesapla: (HesapKaydi?) -> HesapKaydi?) {
        var deneme = 0
        while (true) {
            val sha = github.anaDalSha(token, repo)
            val agac = github.commitAgaci(token, repo, sha)
            val d = coz(github.apiHamDosya(repo, DOSYA, token, ref = sha))
            val yeni = withContext(Dispatchers.Default) { hesapla(HesapKripto.bul(d, h)) }
            val liste = d.hesaplar.filterNot { it.h.equals(h, ignoreCase = true) } + listOfNotNull(yeni)
            // Aynı h'li okunamayan kayıt yenisiyle değişir; diğerleri korunur.
            val bozuk = d.okunamayan.filterNot { e ->
                (((e as? JsonObject)?.get("h")) as? JsonPrimitive)?.contentOrNull.equals(h, ignoreCase = true)
            }
            try {
                val metin = HesapKripto.yaz(d.copy(hesaplar = liste, okunamayan = bozuk))
                github.tekCommitYaz(token, repo, sha, agac, mapOf(DOSYA to metin), mesaj, yarisKorumali = true)
                return
            } catch (e: CakismaHatasi) {
                if (++deneme > 3) throw IslemHatasi("Hesap deposu aynı anda başka bir işlemle değişti. Lütfen tekrar deneyin.")
            }
        }
    }

    private companion object {
        const val DOSYA = "hesaplar.json"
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

    /** tam: bütün hesaplar çözülebildi (eksik listeyle dosya temizlenmesin). */
    private class Kisiler(val metalar: List<HesapMeta>, val tam: Boolean)

    private suspend fun kisiler(o: Oturum): Kisiler {
        val k = FmKripto.b64Coz(o.k)
        val d = hesaplar.oku(o.kisisel!!.hesapRepo, o.kisisel.token)
        val m = d.hesaplar.mapNotNull { HesapKripto.metaCoz(it, k) }
        return Kisiler(m, tam = d.okunamayan.isEmpty() && m.size == d.hesaplar.size)
    }

    /** Her personelin dosyalarını fm-veri'ye eşitler; yazılan dosya sayısını döner. Ağ hatası çağırana çıkar. */
    suspend fun yayimla(): Int = yayinKilidi.withLock {
        val o = oturum() ?: return 0
        val e = o.kisisel!!
        val k = FmKripto.b64Coz(o.k)
        var deneme = 0
        while (true) {
            // Sıra önemli (§12.5): önce hedefin ref'i, sonra kaynak. Böylece eski veri yeninin üstüne yazılamaz.
            val ref = github.anaDalSha(e.token, e.kisiselRepo)
            val kisiler = kisiler(o)
            val metalar = kisiler.metalar
            val agac = github.agacListele(e.token, e.kisiselRepo, ref).associate { it.yol to it.sha }
            val silinecek = if (kisiler.tam) KisiselKurallari.temizlenecekler(agac.keys, metalar.map { it.pid }.toSet()) else emptyList()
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

    private suspend fun degistir(mesaj: String, hesapla: (yollar: List<String>) -> Map<String, String?>) {
        val o = oturum() ?: return
        val e = o.kisisel!!
        var deneme = 0
        while (true) {
            val ref = github.anaDalSha(e.token, e.kisiselRepo)
            val degisen = hesapla(github.agacListele(e.token, e.kisiselRepo, ref).map { it.yol })
            if (degisen.isEmpty()) return
            try {
                github.topluYaz(e.token, e.kisiselRepo, ref, degisen, mesaj)
                return
            } catch (ex: CakismaHatasi) {
                if (++deneme > 3) throw ex
            }
        }
    }

    /** Hesap silinmeden önce: temizlik yarıda kalırsa sonraki eşitleme tamamlar. */
    suspend fun silmeIsaretle(pid: String) = degistir("isaret") { yollar ->
        val y = KisiselKurallari.silmeIsareti(pid)
        if (y in yollar) emptyMap() else mapOf(y to "silinecek")
    }

    /** Silinen hesabın kişisel dosyaları, talepleri ve işareti. */
    suspend fun dosyalariSil(pid: String) = degistir("temizle") { yollar ->
        yollar.filter { KisiselKurallari.kisininDosyasiMi(it, pid) }.associateWith { null }
    }

    /** Son üç ayın bu kullanıcıya ait talepleri: açıklar üstte, sonra yeniden eskiye. */
    suspend fun talepler(): List<GelenTalep> {
        val o = oturum() ?: return emptyList()
        val e = o.kisisel!!
        val k = FmKripto.b64Coz(o.k)
        val kisiler = kisiler(o).metalar.associateBy { it.pid }
        val buAy = YearMonth.from(bugun())
        val aylar = (0L..2L).map { buAy.minusMonths(it).toString() }
        val dosyalar = github.agacListele(e.token, e.kisiselRepo).filter {
            val p = it.yol.split('/')
            p.size == 4 && p[0] == "t" && p[1] in kisiler && p[2] in aylar
        }
        val acilan = paralel(dosyalar) { d ->
            val m = kisiler.getValue(d.yol.split('/')[1])
            KisiselKurallari.talepOku(FmKripto.b64Coz(m.kp), d.yol, blob(o, d.sha))?.talepler.orEmpty().map { Triple(m, d.yol, it) }
        }.flatten()
        val kayitHaritasi = acilan.filter { it.third.duzeltme }.map { FmKurallari.ay(it.third.tarih) }.distinct()
            .flatMap { kayitlar.ayKayitlariTaze(it) }.let { KisiselKurallari.tekille(it) }.associateBy { it.id }
        val kabuller = bekleyenKabuller().map { it.yol to it.olusturma }.toSet()
        val kimligim = HesapKripto.sorumluKimligi(k, o.kullanici)
        val sonuc = acilan.mapNotNull { (m, yol, t) ->
            // Başkasının kaydı için düzeltme istenemez: sicil uyuşmuyorsa kayıt yok sayılır.
            val kayit = t.kayitId?.let { kayitHaritasi[it] }?.takeIf { FmKurallari.sicilNormal(it.sicil) == FmKurallari.sicilNormal(m.kullanici) }
            if (!TalepKurallari.banaMi(t, kayit, o.rol, o.kullanici, kimligim)) null
            else GelenTalep(m, yol, t, kayit?.takeIf { !it.silindi }, kabulBekliyor = t.acik && (yol to t.olusturma) in kabuller)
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
                val m = kisiler(o).metalar.firstOrNull { it.pid == b.pid }
                val k = karar(b, kayit, o)
                when {
                    k == KabulKarari.DEGISMIS -> uyarilar += "Kayıt başka bir cihazda değişmiş; talep açık bırakıldı."
                    k == KabulKarari.KABUL && m != null -> kapat(o, b.yol, FmKripto.b64Coz(m.kp), b.olusturma, TalepKurallari.KABUL, null)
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

    /** Kurallar taze veriyle burada da denetlenir (ekran denetimi atlansa bile, §12.6). */
    suspend fun gonder(t: Talep) = agIletisiyle {
        val e = erisim()
        TalepKurallari.ayHatasi(t.tarih, bugun())?.let { throw IslemHatasi(it) }
        val yilYolu = KisiselKurallari.yilYolu(e.pid, t.tarih.take(4).toInt())
        val listem = github.dosyaOku(e.token, e.repo, yilYolu)?.let { KisiselKurallari.yilOku(e.kp, yilYolu, it.icerik) }?.kayitlar.orEmpty()
        val kayit = if (t.duzeltme) listem.firstOrNull { it.id == t.kayitId } else null
        val sorumlular = if (t.duzeltme) emptyList() else profil().deger?.sorumlular.orEmpty()
        TalepKurallari.gonderimHatasi(t, kayit, ayTalepleri(e, FmKurallari.ay(t.tarih)), sorumlular, bugun(), listem)
            ?.let { throw IslemHatasi(it) }
        val gonderilecek = t.copy(eskiBaslangic = kayit?.baslangic, eskiBitis = kayit?.bitis)
        talepYaz(github, e.token, e.repo, TalepKurallari.yol(e.pid, t), e.kp) { TalepKurallari.ekle(it, gonderilecek) }
    }

    suspend fun geriCek(t: Talep) = agIletisiyle {
        val e = erisim()
        talepYaz(github, e.token, e.repo, TalepKurallari.yol(e.pid, t), e.kp) {
            TalepKurallari.kapat(it, t.olusturma, TalepKurallari.GERI, null, null, FmKurallari.simdi())
        }
    }
}
