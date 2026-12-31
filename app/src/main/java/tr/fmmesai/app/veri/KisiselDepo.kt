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

    /** Kimliksiz okuma (giriş). api = false: raw (gecikebilir), true: API (taze). Depo yoksa veya okunamazsa null. */
    suspend fun acikOku(repo: String, api: Boolean): HesaplarDosyasi? = try {
        (if (api) github.apiHamDosya(repo, DOSYA, null) else github.acikDosya(repo, DOSYA))?.let { HesapKripto.oku(it) }
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        null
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
            try {
                github.tekCommitYaz(token, repo, sha, agac, mapOf(DOSYA to HesapKripto.yaz(d.copy(hesaplar = liste))), mesaj)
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
        yerel.kisiselBlobOku(sha) ?: github.blobOku(o.kisisel!!.token, o.kisisel.kisiselRepo, sha).also { yerel.kisiselBlobYaz(sha, it) }

    private suspend fun metalar(o: Oturum): List<HesapMeta> {
        val k = FmKripto.b64Coz(o.k)
        return hesaplar.oku(o.kisisel!!.hesapRepo, o.kisisel.token).hesaplar.mapNotNull { HesapKripto.metaCoz(it, k) }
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
            val metalar = metalar(o)
            if (metalar.isEmpty()) return 0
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
            val agac = github.agacListele(e.token, e.kisiselRepo, ref).associate { it.yol to it.sha }
            val yollar = metalar.flatMap { m ->
                listOf(KisiselKurallari.profilYolu(m.pid)) + yillar.map { KisiselKurallari.yilYolu(m.pid, it) }
            }.filter { it in agac }
            val mevcut = paralel(yollar) { it to blob(o, agac.getValue(it)) }.toMap()
            yerel.kisiselBlobTemizle(agac.values.toSet())
            val simdi = FmKurallari.simdi()
            val farklar = withContext(Dispatchers.Default) {
                metalar.flatMap { m ->
                    KisiselKurallari.farklar(
                        FmKripto.b64Coz(m.kp),
                        KisiselKurallari.profil(m, girebilenler, personel, k, simdi),
                        m.pid,
                        yillar.map { KisiselKurallari.yilDosyasi(m.kullanici, it, tum, simdi) },
                    ) { mevcut[it] }.entries
                }.associate { it.key to it.value }
            }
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

    /** Silinen hesabın kişisel dosyaları ve talepleri. */
    suspend fun dosyalariSil(pid: String) {
        val o = oturum() ?: return
        val e = o.kisisel!!
        var deneme = 0
        while (true) {
            val ref = github.anaDalSha(e.token, e.kisiselRepo)
            val yollar = github.agacListele(e.token, e.kisiselRepo, ref).map { it.yol }
                .filter { it.startsWith(KisiselKurallari.klasor(pid)) || it.startsWith(KisiselKurallari.talepKlasoru(pid)) }
            if (yollar.isEmpty()) return
            try {
                github.topluYaz(e.token, e.kisiselRepo, ref, yollar.associateWith { null }, "temizle")
                return
            } catch (ex: CakismaHatasi) {
                if (++deneme > 3) throw ex
            }
        }
    }

    /** Son üç ayın bu kullanıcıya ait talepleri: açıklar üstte, sonra yeniden eskiye. */
    suspend fun talepler(): List<GelenTalep> {
        val o = oturum() ?: return emptyList()
        val e = o.kisisel!!
        val k = FmKripto.b64Coz(o.k)
        val kisiler = metalar(o).associateBy { it.pid }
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

    private fun kabulleriYaz(l: List<BekleyenKabul>) = yerel.onbellekYaz(KABUL_DOSYASI, fmJson.encodeToString(kabulTuru, l))

    suspend fun kabulBeklet(g: GelenTalep, kayit: Kayit) = kabulKilidi.withLock {
        val yeni = BekleyenKabul(g.yol, g.meta.pid, g.talep.olusturma, kayit.id, FmKurallari.ay(kayit.tarih), kayit.guncellemeZamani)
        kabulleriYaz(bekleyenKabuller().filterNot { it.yol == yeni.yol && it.olusturma == yeni.olusturma } + yeni)
        _acikTalep.value = (_acikTalep.value - 1).coerceAtLeast(0)
    }

    /**
     * Kaydı depoya ulaşmış talepleri kabul eder. Kayıt depoda beklenen hâliyle yoksa talep açık kalır.
     * Kullanıcıya gösterilecek uyarıları döner.
     */
    suspend fun kabulleriIsle(): List<String> = kabulKilidi.withLock {
        val o = oturum() ?: return emptyList()
        val uyarilar = mutableListOf<String>()
        for (b in bekleyenKabuller()) {
            if (kayitlar.kuyruk.value.any { it.kayit.id == b.kayitId }) continue
            try {
                val kayit = kayitlar.ayKayitlariTaze(b.ay).let { KisiselKurallari.tekille(it) }.firstOrNull { it.id == b.kayitId }
                val m = metalar(o).firstOrNull { it.pid == b.pid }
                if (kayit == null || kayit.silindi || kayit.guncellemeZamani != b.guncellemeZamani) {
                    uyarilar += "Kayıt başka bir cihazda değişmiş; talep açık bırakıldı."
                } else if (m != null) {
                    kapat(o, b.yol, FmKripto.b64Coz(m.kp), b.olusturma, TalepKurallari.KABUL, null)
                }
            } catch (e: IOException) {
                break
            } catch (e: HttpHatasi) {
                break
            } catch (e: IslemHatasi) {
                uyarilar += "Kayıt kaydedildi, ancak talep: ${e.message}"
            }
            kabulleriYaz(bekleyenKabuller() - b)
        }
        uyarilar
    }

    private companion object {
        const val KABUL_DOSYASI = "talep-kabul.json"
    }
}

/** Ağ ve GitHub hatalarını kullanıcı iletisine çevirir. */
internal suspend fun <T> agIletisiyle(blok: suspend () -> T): T = try {
    blok()
} catch (e: IOException) {
    throw IslemHatasi("İnternet bağlantısı yok. İşlem yapılmadı, tekrar deneyin.")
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
        val yeni = degistir(d?.let { KisiselKurallari.talepOku(kp, yol, it.icerik) })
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
            val zarf = github.dosyaOku(e.token, e.repo, yol)?.icerik ?: return Veri(null)
            val deger = ac(e.kp, yol, zarf) ?: return Veri(null, hata = "Veriniz okunamadı. Bir sonraki eşitlemede düzelir.")
            yerel.onbellekYaz(ad, zarf)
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
        val kayit = if (t.duzeltme) {
            val yol = KisiselKurallari.yilYolu(e.pid, t.tarih.take(4).toInt())
            github.dosyaOku(e.token, e.repo, yol)?.let { KisiselKurallari.yilOku(e.kp, yol, it.icerik) }?.kayitlar?.firstOrNull { it.id == t.kayitId }
        } else {
            null
        }
        val sorumlular = if (t.duzeltme) emptyList() else profil().deger?.sorumlular.orEmpty()
        TalepKurallari.gonderimHatasi(t, kayit, ayTalepleri(e, FmKurallari.ay(t.tarih)), sorumlular, bugun())?.let { throw IslemHatasi(it) }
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
