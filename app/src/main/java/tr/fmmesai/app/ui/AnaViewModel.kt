package tr.fmmesai.app.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.fmmesai.app.BuildConfig
import tr.fmmesai.app.FmApp
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.kripto.IlkGiris
import tr.fmmesai.app.veri.AmirRaporHesabi
import tr.fmmesai.app.veri.AyarKurallari
import tr.fmmesai.app.veri.BaslangicSonucu
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.GeciciGiris
import tr.fmmesai.app.veri.GelenTalep
import tr.fmmesai.app.veri.GirisHatasi
import tr.fmmesai.app.veri.GirisSonucu
import tr.fmmesai.app.veri.IslemHatasi
import tr.fmmesai.app.veri.KaydetDurumu
import tr.fmmesai.app.veri.KaydetSonucu
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.KuyrukOgesi
import tr.fmmesai.app.veri.Oturum
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.ProfilDosyasi
import tr.fmmesai.app.veri.SurumBilgisi
import tr.fmmesai.app.veri.Talep
import tr.fmmesai.app.veri.TalepKurallari
import tr.fmmesai.app.veri.TelafiTurleri
import tr.fmmesai.app.veri.TelafiVarsayilan
import tr.fmmesai.app.veri.YerleskeKurallari
import tr.fmmesai.app.veri.YilDosyasi
import tr.fmmesai.app.veri.YillikRaporHesabi

sealed interface UygulamaDurumu {
    data object Yukleniyor : UygulamaDurumu
    data class Giris(val mesaj: String?) : UygulamaDurumu
    data class Hazir(val oturum: Oturum) : UygulamaDurumu

    /** Geçici şifreyle girildi; yeni şifre belirlenmeden devam edilemez. */
    data class SifreBelirle(val kullanici: String, val ad: String, val davetle: Boolean = false) : UygulamaDurumu

    /** "Davetim var" (TASARIM §12.3). */
    data class DavetAc(val mesaj: String?) : UygulamaDurumu
}

/** Yöneticinin bir kez gösterebildiği davet; yalnız bellekte durur. */
class DavetGosterimi(val kullanici: String, val ilkSifre: String, val davet: String)

/** Güncelleme penceresi (TASARIM §5). zorunlu: kapatılamaz, FM girişi engelli. */
data class GuncellemeUyarisi(val zorunlu: Boolean, val yeniSurum: Int?, val not: String?)

data class Yukleme<T>(
    val veri: T,
    val yukleniyor: Boolean = false,
    val hata: String? = null,
    val cevrimdisi: Boolean = false,
)

/** FM giriş formunun bağlamı: yeni kayıtta personel, düzenlemede mevcut kayıt. */
data class FmFormu(
    val personel: Personel,
    val duzenlenen: Kayit?,
    /** Doluysa form personelin talebinden açılmıştır; kayıt depoya ulaşınca talep kabul edilir (TASARIM §12.6). */
    val talep: GelenTalep? = null,
)

sealed interface KayitIslemi {
    data object Bos : KayitIslemi
    data object Isleniyor : KayitIslemi
    data class CakismaUyarisi(val kayit: Kayit, val islem: String, val cakisanlar: List<Kayit>, val talep: GelenTalep? = null) : KayitIslemi
    data class Bitti(val sonuc: KaydetSonucu, val islem: String, val kayit: Kayit) : KayitIslemi
    data class Hata(val mesaj: String) : KayitIslemi
}

class AnaViewModel(app: Application) : AndroidViewModel(app) {

    private val kap = (app as FmApp).kap
    private val oy = kap.oturum
    private val yonetim = kap.kullaniciYonetimi
    private val depo = kap.kayitDeposu
    private val yerel = kap.yerel

    private val _durum = MutableStateFlow<UygulamaDurumu>(UygulamaDurumu.Yukleniyor)
    val durum: StateFlow<UygulamaDurumu> = _durum.asStateFlow()

    private val _girisIsleniyor = MutableStateFlow(false)
    val girisIsleniyor: StateFlow<Boolean> = _girisIsleniyor.asStateFlow()

    val kuyruk: StateFlow<List<KuyrukOgesi>> = depo.kuyruk

    /** Kuyrukta yerleşke yetkisi olmadığı için bekleyen kayıtlar (TASARIM §9.2). */
    val yetkisizKayitlar: StateFlow<Set<String>> = depo.yetkisiz

    private val _yerleskeBilgisi = MutableStateFlow(YerleskeKurallari.Bilgi(null, YerleskeKurallari.Kaynak.TANIMSIZ))
    /** Oturum açık kullanıcının yerleşkesi (meta + personel.json; her açılışta ve liste yenilenince hesaplanır). */
    val yerleskeBilgisi: StateFlow<YerleskeKurallari.Bilgi> = _yerleskeBilgisi.asStateFlow()

    private val _gonderiliyor = MutableStateFlow(false)
    val gonderiliyor: StateFlow<Boolean> = _gonderiliyor.asStateFlow()

    private val _mesajlar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val mesajlar: SharedFlow<String> = _mesajlar.asSharedFlow()

    private val _personel = MutableStateFlow(Yukleme<List<Personel>>(emptyList()))
    val personel: StateFlow<Yukleme<List<Personel>>> = _personel.asStateFlow()

    private val _telafi = MutableStateFlow(TelafiVarsayilan.VARSAYILAN)
    val telafi: StateFlow<TelafiTurleri> = _telafi.asStateFlow()

    private val _guncelleme = MutableStateFlow<SurumBilgisi?>(null)
    val guncelleme: StateFlow<SurumBilgisi?> = _guncelleme.asStateFlow()

    private val _yerleske = MutableStateFlow(yerel.sonYerleske)
    val yerleske: StateFlow<String> = _yerleske.asStateFlow()

    private val _form = MutableStateFlow<FmFormu?>(null)
    val form: StateFlow<FmFormu?> = _form.asStateFlow()

    private val _kayitIslemi = MutableStateFlow<KayitIslemi>(KayitIslemi.Bos)
    val kayitIslemi: StateFlow<KayitIslemi> = _kayitIslemi.asStateFlow()

    private val _sonuc = MutableStateFlow<KayitIslemi.Bitti?>(null)
    val sonuc: StateFlow<KayitIslemi.Bitti?> = _sonuc.asStateFlow()

    private val _kayitlarimAy = MutableStateFlow(YearMonth.now())
    val kayitlarimAy: StateFlow<YearMonth> = _kayitlarimAy.asStateFlow()
    private val _kayitlarim = MutableStateFlow(Yukleme<List<Kayit>>(emptyList()))
    val kayitlarim: StateFlow<Yukleme<List<Kayit>>> = _kayitlarim.asStateFlow()

    private val _raporAy = MutableStateFlow(YearMonth.now())
    val raporAy: StateFlow<YearMonth> = _raporAy.asStateFlow()
    private val _rapor = MutableStateFlow(Yukleme<List<Kayit>>(emptyList()))
    val rapor: StateFlow<Yukleme<List<Kayit>>> = _rapor.asStateFlow()

    private var agDinleyici: ConnectivityManager.NetworkCallback? = null

    // ---- Yıllık rapor (TASARIM §9.3)
    private val _yillikYil = MutableStateFlow(java.time.Year.now().value)
    val yillikYil: StateFlow<Int> = _yillikYil.asStateFlow()
    private val _yillik = MutableStateFlow(Yukleme<List<Kayit>>(emptyList()))
    val yillik: StateFlow<Yukleme<List<Kayit>>> = _yillik.asStateFlow()
    /** (işlenen ay, 12) — yükleme sürerken; bitince null. */
    private val _yillikIlerleme = MutableStateFlow<Pair<Int, Int>?>(null)
    val yillikIlerleme: StateFlow<Pair<Int, Int>?> = _yillikIlerleme.asStateFlow()
    private var yillikIs: Job? = null

    // ---- Vardiya amiri raporu (TASARIM §11): yalnız özet tutulur, ham kayıt tutulmaz. veri = null: yükleniyor / hat tanımsız.
    private val _amirAylik = MutableStateFlow(Yukleme<AmirRaporHesabi.Ozet?>(null, yukleniyor = true))
    val amirAylik: StateFlow<Yukleme<AmirRaporHesabi.Ozet?>> = _amirAylik.asStateFlow()
    private val _amirYillik = MutableStateFlow(Yukleme<AmirRaporHesabi.Ozet?>(null, yukleniyor = true))
    val amirYillik: StateFlow<Yukleme<AmirRaporHesabi.Ozet?>> = _amirYillik.asStateFlow()
    private var amirIs: Job? = null

    /** Geçici girişte çözülen kayıt (yalnız bellekte; yeni şifre belirlenince oturum saklanır). */
    private var geciciCozum: IlkGiris? = null

    /** Okutulan / yapıştırılan davet: yalnız bellekte (günlüğe, önbelleğe, ekran durumuna yazılmaz). */
    private val _gelenDavet = MutableStateFlow<String?>(null)
    val gelenDavet: StateFlow<String?> = _gelenDavet.asStateFlow()

    private val _verilenDavet = MutableStateFlow<DavetGosterimi?>(null)
    val verilenDavet: StateFlow<DavetGosterimi?> = _verilenDavet.asStateFlow()

    // ---- Yalnız kendini gören personel ve talepler (TASARIM §12)
    private val _benimProfil = MutableStateFlow(Yukleme<ProfilDosyasi?>(null))
    val benimProfil: StateFlow<Yukleme<ProfilDosyasi?>> = _benimProfil.asStateFlow()
    private val _benimYillar = MutableStateFlow(Yukleme<Map<Int, YilDosyasi>>(emptyMap()))
    val benimYillar: StateFlow<Yukleme<Map<Int, YilDosyasi>>> = _benimYillar.asStateFlow()
    private val _taleplerim = MutableStateFlow(Yukleme<List<Talep>>(emptyList()))
    val taleplerim: StateFlow<Yukleme<List<Talep>>> = _taleplerim.asStateFlow()
    private val _talepler = MutableStateFlow(Yukleme<List<GelenTalep>>(emptyList()))
    val talepler: StateFlow<Yukleme<List<GelenTalep>>> = _talepler.asStateFlow()
    /** Bu kullanıcıyı bekleyen açık talep sayısı (ana menü). */
    val acikTalep: StateFlow<Int> = kap.kisisel.acikTalep
    private val _talepIsleniyor = MutableStateFlow(false)
    val talepIsleniyor: StateFlow<Boolean> = _talepIsleniyor.asStateFlow()
    private val _talepHatasi = MutableStateFlow<String?>(null)
    val talepHatasi: StateFlow<String?> = _talepHatasi.asStateFlow()
    private val _esitlemeHatasi = MutableStateFlow<String?>(null)
    val esitlemeHatasi: StateFlow<String?> = _esitlemeHatasi.asStateFlow()
    private var calisanIs: Job? = null
    private var talepIs: Job? = null
    private var esitlemeIs: Job? = null

    /** Oturuma bağlı okuma ve gönderme işleri; çıkışta hepsi durdurulur ki yanıtları sonraki kullanıcıya kalmasın. */
    private val oturumIsleri = mutableSetOf<Job>()

    private fun oturumIsi(blok: suspend CoroutineScope.() -> Unit): Job {
        val isi = viewModelScope.launch(start = CoroutineStart.LAZY, block = blok)
        oturumIsleri += isi
        isi.invokeOnCompletion { oturumIsleri -= isi }
        isi.start()
        return isi
    }
    private var esitlemeTekrar = false
    private var sonTazeleme = 0L

    private val _sifreIsleniyor = MutableStateFlow(false)
    val sifreIsleniyor: StateFlow<Boolean> = _sifreIsleniyor.asStateFlow()

    private val _sifreHatasi = MutableStateFlow<String?>(null)
    val sifreHatasi: StateFlow<String?> = _sifreHatasi.asStateFlow()

    private val _guncellemeUyarisi = MutableStateFlow<GuncellemeUyarisi?>(null)
    val guncellemeUyarisi: StateFlow<GuncellemeUyarisi?> = _guncellemeUyarisi.asStateFlow()

    private val _kullanicilar = MutableStateFlow(Yukleme<List<AyarKurallari.KullaniciSatiri>>(emptyList()))
    val kullanicilar: StateFlow<Yukleme<List<AyarKurallari.KullaniciSatiri>>> = _kullanicilar.asStateFlow()

    private val _kullaniciIsleniyor = MutableStateFlow(false)
    val kullaniciIsleniyor: StateFlow<Boolean> = _kullaniciIsleniyor.asStateFlow()

    /** Kullanıcı işlemi sonrası gösterilecek bilgi penceresi metni. */
    private val _kullaniciBilgi = MutableStateFlow<String?>(null)
    val kullaniciBilgi: StateFlow<String?> = _kullaniciBilgi.asStateFlow()

    val oturum: Oturum? get() = (durum.value as? UygulamaDurumu.Hazir)?.oturum

    val surumAdi: String = BuildConfig.VERSION_NAME
    val surumKodu: Int = BuildConfig.VERSION_CODE
    val depoSahibi: String = BuildConfig.GH_SAHIP
    val indirmeLinki: String = "https://github.com/${BuildConfig.GH_SAHIP}/fm-uygulama/releases/latest/download/fm-mesai.apk"

    init {
        baslat()
        agiDinle()
        guncellemeDenetle(sessiz = true)
    }

    private fun mesaj(m: String) {
        _mesajlar.tryEmit(m)
    }

    // ------------------------------------------------------------------ oturum

    private fun baslat() {
        viewModelScope.launch {
            _durum.value = UygulamaDurumu.Yukleniyor
            val s = try {
                oy.baslangicKontrolu()
            } catch (e: Exception) {
                BaslangicSonucu.GirisGerekli("Oturum açılamadı: ${e.message}")
            }
            depo.yenidenYukle()
            when (s) {
                is BaslangicSonucu.Hazir -> {
                    hazirla(s.oturum)
                    if (s.cevrimdisi) mesaj(s.uyari ?: "İnternet yok – çevrimdışı çalışılıyor")
                }
                is BaslangicSonucu.GirisGerekli -> _durum.value = UygulamaDurumu.Giris(s.mesaj)
            }
        }
    }

    private fun yerleskeHesapla() {
        val o = oturum ?: return
        _yerleskeBilgisi.value = depo.yerleskeBilgisi(o)
        // Personel rolünde seçili yerleşke her zaman kendi yerleşkesidir.
        val izinli = izinliYerleskeler()
        if (izinli.isNotEmpty() && _yerleske.value !in izinli) _yerleske.value = izinli.first()
    }

    /** FM girilebilecek yerleşkeler: yönetici M2+M7, personel kendi yerleşkesi, tanımsızsa boş. */
    fun izinliYerleskeler(): List<String> {
        val o = oturum ?: return emptyList()
        return YerleskeKurallari.izinliYerleskeler(o.rol, _yerleskeBilgisi.value.yerleske)
    }

    private fun hazirla(o: Oturum) {
        _durum.value = UygulamaDurumu.Hazir(o)
        sonTazeleme = System.currentTimeMillis()
        if (o.calisan) {
            calisanYenile(denetle = false)
            return
        }
        _personel.value = Yukleme(depo.onbellektenPersonelListesi())
        yerleskeHesapla()
        _telafi.value = depo.onbellektenTelafi()
        _yerleske.value = yerel.sonYerleske
        personelYenile()
        telafiYenile()
        kuyruguGonder(sessiz = true)
        kisiselEsitle()
    }

    fun giris(kullaniciAdi: String, sifre: String) {
        if (_girisIsleniyor.value) return
        viewModelScope.launch {
            _girisIsleniyor.value = true
            try {
                when (val s = oy.giris(kullaniciAdi, sifre)) {
                    is GirisSonucu.Tamam -> {
                        depo.yenidenYukle()
                        hazirla(s.oturum)
                    }
                    is GirisSonucu.SifreBelirle -> {
                        geciciCozum = s.cozum
                        _sifreHatasi.value = null
                        _durum.value = UygulamaDurumu.SifreBelirle(s.cozum.kullanici, s.cozum.ad)
                    }
                }
            } catch (e: GirisHatasi) {
                _durum.value = UygulamaDurumu.Giris(e.message)
            } catch (e: Exception) {
                _durum.value = UygulamaDurumu.Giris("Beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _girisIsleniyor.value = false
            }
        }
    }

    // ---- Davetle ilk giriş (TASARIM §12.3)

    fun davetBasla() {
        _gelenDavet.value = null
        _durum.value = UygulamaDurumu.DavetAc(null)
    }

    /** Kare koddan veya panodan gelen metin. Davet bulunduysa true. */
    fun davetAlindi(metin: String?, bulunamadi: String): Boolean {
        val d = metin?.let { HesapKripto.davetBul(it) }
        if (d != null) _gelenDavet.value = d
        _durum.value = UygulamaDurumu.DavetAc(if (d == null) bulunamadi else null)
        return d != null
    }

    fun davetAc(sicil: String, ilkSifre: String) {
        val davet = _gelenDavet.value ?: return
        if (_girisIsleniyor.value) return
        viewModelScope.launch {
            _girisIsleniyor.value = true
            try {
                val c = oy.davetAc(davet, sicil, ilkSifre)
                if (_durum.value !is UygulamaDurumu.DavetAc) return@launch // bu sırada vazgeçildi
                geciciCozum = c
                _sifreHatasi.value = null
                _durum.value = UygulamaDurumu.SifreBelirle(c.kullanici, c.ad, davetle = true)
            } catch (e: GirisHatasi) {
                if (_durum.value is UygulamaDurumu.DavetAc) _durum.value = UygulamaDurumu.DavetAc(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _durum.value = UygulamaDurumu.DavetAc("Beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _girisIsleniyor.value = false
            }
        }
    }

    /** İlk giriş: zorunlu yeni şifre (TASARIM §3.3 adım 2). */
    fun yeniSifreBelirle(yeni: String, tekrar: String) {
        val c = geciciCozum ?: run {
            _durum.value = UygulamaDurumu.Giris(null)
            return
        }
        if (_sifreIsleniyor.value) return
        if (yeni != tekrar) {
            _sifreHatasi.value = "Yeni şifreler aynı değil."
            return
        }
        AyarKurallari.sifreKuraliHatasi(yeni, c.kullanici)?.let {
            _sifreHatasi.value = it
            return
        }
        viewModelScope.launch {
            _sifreIsleniyor.value = true
            _sifreHatasi.value = null
            try {
                val o = oy.yeniSifreBelirle(c, yeni)
                geciciCozum = null
                _gelenDavet.value = null
                depo.yenidenYukle()
                hazirla(o)
                mesaj("Yeni şifreniz kaydedildi")
            } catch (e: IslemHatasi) {
                _sifreHatasi.value = e.message
            } catch (e: Exception) {
                _sifreHatasi.value = "Beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _sifreIsleniyor.value = false
            }
        }
    }

    /** Şifre belirlemeden vazgeçme. Davetle gelindiyse davet ekranına dönülür (yeniden okutmak gerekmesin). */
    fun geciciGirisIptal() {
        geciciCozum = null
        if ((_durum.value as? UygulamaDurumu.SifreBelirle)?.davetle == true) {
            _sifreHatasi.value = null
            _durum.value = UygulamaDurumu.DavetAc(null)
            return
        }
        _gelenDavet.value = null
        _sifreHatasi.value = null
        _durum.value = UygulamaDurumu.Giris(null)
    }

    /** Ayarlar → Şifre değiştir. Başarılıysa tamam() çağrılır. */
    fun sifreDegistir(eski: String, yeni: String, tekrar: String, tamam: () -> Unit) {
        if (_sifreIsleniyor.value) return
        if (yeni != tekrar) {
            _sifreHatasi.value = "Yeni şifreler aynı değil."
            return
        }
        val o = oturum ?: return
        AyarKurallari.sifreKuraliHatasi(yeni, o.kullanici)?.let {
            _sifreHatasi.value = it
            return
        }
        viewModelScope.launch {
            _sifreIsleniyor.value = true
            _sifreHatasi.value = null
            try {
                oy.sifreDegistir(eski, yeni)
                mesaj("Şifreniz değiştirildi")
                tamam()
            } catch (e: IslemHatasi) {
                _sifreHatasi.value = e.message
            } catch (e: Exception) {
                _sifreHatasi.value = "Beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _sifreIsleniyor.value = false
            }
        }
    }

    fun sifreHatasiTemizle() {
        _sifreHatasi.value = null
    }

    fun cikis() {
        oturumIsleri.toList().forEach { it.cancel() }
        oy.tamCikis()
        depo.yenidenYukle()
        _personel.value = Yukleme(emptyList())
        _kayitlarim.value = Yukleme(emptyList())
        _rapor.value = Yukleme(emptyList())
        _yillik.value = Yukleme(emptyList())
        kap.kisisel.sifirla()
        _verilenDavet.value = null
        _gelenDavet.value = null
        _kullanicilar.value = Yukleme(emptyList())
        _kullaniciBilgi.value = null
        _benimProfil.value = Yukleme(null)
        _benimYillar.value = Yukleme(emptyMap())
        _taleplerim.value = Yukleme(emptyList())
        _talepler.value = Yukleme(emptyList())
        _talepHatasi.value = null
        _esitlemeHatasi.value = null
        _amirAylik.value = Yukleme(null, yukleniyor = true)
        _amirYillik.value = Yukleme(null, yukleniyor = true)
        _form.value = null
        _sonuc.value = null
        _kayitIslemi.value = KayitIslemi.Bos
        _durum.value = UygulamaDurumu.Giris(null)
    }

    fun uygulamaOnde() {
        if (oturum != null && kuyruk.value.isNotEmpty()) kuyruguGonder(sessiz = true)
        val o = oturum
        if (o != null && System.currentTimeMillis() - sonTazeleme > TAZELEME_MS) {
            sonTazeleme = System.currentTimeMillis()
            if (o.calisan) calisanYenile() else kisiselEsitle()
        }
        // Arka plandan gelince güncelleme denetimi günde en çok bir kez.
        if (System.currentTimeMillis() - yerel.sonGuncellemeKontrolu > GUN_MS) guncellemeDenetle(sessiz = true)
    }

    private fun agiDinle() {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return
        val dinleyici = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (oturum != null && kuyruk.value.isNotEmpty()) kuyruguGonder(sessiz = false)
            }
        }
        try {
            cm.registerDefaultNetworkCallback(dinleyici)
            agDinleyici = dinleyici
        } catch (e: Exception) {
            agDinleyici = null
        }
    }

    override fun onCleared() {
        super.onCleared()
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        agDinleyici?.let {
            try {
                cm?.unregisterNetworkCallback(it)
            } catch (e: Exception) {
                // yok say
            }
        }
    }

    // ------------------------------------------------------------------ veri yenileme

    fun personelYenile() {
        if (oturum?.calisan != false) return
        oturumIsi {
            _personel.value = _personel.value.copy(yukleniyor = true, hata = null)
            val v = depo.personelGetir()
            ensureActive()
            _personel.value = Yukleme(v.deger, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
            yerleskeHesapla()
        }
    }

    private fun telafiYenile() {
        if (oturum == null) return
        oturumIsi { _telafi.value = depo.telafiTurleriGetir() }
    }

    fun kuyruguGonder(sessiz: Boolean = false) {
        if (oturum?.calisan != false || _gonderiliyor.value) return
        oturumIsi {
            _gonderiliyor.value = true
            try {
                val r = depo.kuyruguGonder()
                if (r.gonderilen > 0) kisiselEsitle()
                when {
                    r.gonderilen > 0 && r.kalan == 0 -> mesaj("Bekleyen ${r.gonderilen} kayıt gönderildi")
                    r.gonderilen > 0 -> mesaj("${r.gonderilen} kayıt gönderildi, ${r.kalan} kayıt bekliyor")
                    r.kalan > 0 && !sessiz -> mesaj("Gönderilemedi: ${r.hata ?: "bilinmeyen hata"}")
                    r.kalan == 0 && !sessiz -> mesaj("Bekleyen kayıt yok")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!sessiz) mesaj("Gönderilemedi: ${e.message}")
            } finally {
                _gonderiliyor.value = false
            }
        }
    }

    /**
     * Güncelleme denetimi (TASARIM §5): releases/latest + fm-ayar/surum.json (token'sız).
     * sessiz = true: internet yok / hata ise hiçbir şey gösterilmez; "Sonra" ertelemesi geçerlidir.
     */
    fun guncellemeDenetle(sessiz: Boolean) {
        if (!oy.yapilandirildi) return
        viewModelScope.launch {
            val enSon = try {
                kap.github.sonSurum(oy.sahip)
            } catch (e: Exception) {
                null
            }
            val sinir = try {
                kap.ayar.surumSiniri(oy.sahip)
            } catch (e: Exception) {
                null
            }
            if (enSon == null && sinir == null) {
                if (!sessiz) mesaj("Güncelleme denetlenemedi (internet yok veya erişilemedi)")
                return@launch
            }
            yerel.sonGuncellemeKontrolu = System.currentTimeMillis()
            val karar = AyarKurallari.guncellemeKarari(surumKodu, enSon?.numara, sinir?.enAz ?: 0)
            _guncelleme.value = if (karar.yeniSurum != null) enSon else null
            when {
                karar.zorunlu -> {
                    _guncellemeUyarisi.value = GuncellemeUyarisi(true, karar.yeniSurum, sinir?.not)
                }
                karar.yeniSurum != null -> {
                    val ertelendi = AyarKurallari.ertelemeGecerli(
                        yerel.ertelenenSurum, yerel.ertelemeZamani, karar.yeniSurum, System.currentTimeMillis(),
                    )
                    if (!sessiz || !ertelendi) _guncellemeUyarisi.value = GuncellemeUyarisi(false, karar.yeniSurum, null)
                }
                else -> {
                    _guncellemeUyarisi.value = null
                    if (!sessiz) mesaj("Uygulama güncel (sürüm $surumAdi)")
                }
            }
        }
    }

    val zorunluGuncelleme: Boolean get() = _guncellemeUyarisi.value?.zorunlu == true

    /** "Sonra": bu sürüm 24 saat tekrar sorulmaz. Zorunlu pencere kapatılamaz. */
    fun guncellemeSonra() {
        val u = _guncellemeUyarisi.value ?: return
        if (u.zorunlu) return
        u.yeniSurum?.let {
            yerel.ertelenenSurum = it
            yerel.ertelemeZamani = System.currentTimeMillis()
        }
        _guncellemeUyarisi.value = null
    }

    /** "İndir" sonrası (zorunlu değilse) pencere kapanır. */
    fun guncellemeIndirildi() {
        if (_guncellemeUyarisi.value?.zorunlu != true) _guncellemeUyarisi.value = null
    }

    fun yerleskeSec(y: String) {
        if (oturum != null && y !in izinliYerleskeler()) return
        _yerleske.value = y
        yerel.sonYerleske = y
    }

    // ------------------------------------------------------------------ FM girişi

    fun yeniKayitBaslat(p: Personel) {
        _form.value = FmFormu(p, null)
        _kayitIslemi.value = KayitIslemi.Bos
    }

    fun duzenlemeBaslat(k: Kayit) {
        _form.value = FmFormu(Personel(sicil = k.sicil, ad = k.ad, yerleske = k.yerleske), k)
        _kayitIslemi.value = KayitIslemi.Bos
    }

    /** Doğrulanmış form verisinden kayıt oluşturur, çakışmayı denetler ve kaydeder. */
    fun kaydet(tarih: LocalDate, baslangic: String, bitis: String, telafiTuru: String, aciklama: String) {
        val o = oturum ?: return
        val f = _form.value ?: return
        if (_kayitIslemi.value == KayitIslemi.Isleniyor) return
        if (zorunluGuncelleme) {
            _kayitIslemi.value = KayitIslemi.Hata("Bu sürüm artık kullanılamıyor. Güncel uygulamayı indirin.")
            return
        }
        val kayitYerleskesi = f.duzenlenen?.yerleske ?: f.personel.yerleske
        if (!YerleskeKurallari.yerleskeYetkiliMi(o.rol, _yerleskeBilgisi.value.yerleske, kayitYerleskesi)) {
            _kayitIslemi.value = KayitIslemi.Hata(
                if (_yerleskeBilgisi.value.yerleske == null && !o.yonetici) YerleskeKurallari.TANIMSIZ_MESAJ
                else YerleskeKurallari.YETKI_YOK
            )
            return
        }
        f.duzenlenen?.let { k ->
            YerleskeKurallari.kayitYetkiHatasi(o.rol, _yerleskeBilgisi.value.yerleske, o.kullanici, k)?.let {
                _kayitIslemi.value = KayitIslemi.Hata(it)
                return
            }
        }
        val simdi = FmKurallari.simdi()
        val ertesi = FmKurallari.ertesiGun(baslangic, bitis)
        val sure = FmKurallari.sureDk(baslangic, bitis)
        val eski = f.duzenlenen
        val kayit = eski?.copy(
            tarih = tarih.toString(),
            baslangic = baslangic,
            bitis = bitis,
            ertesiGun = ertesi,
            sureDk = sure,
            telafiTuru = telafiTuru,
            aciklama = aciklama.trim(),
            guncellemeZamani = simdi,
            guncelleyen = o.kullanici,
        ) ?: Kayit(
            id = UUID.randomUUID().toString(),
            yerleske = f.personel.yerleske,
            sicil = f.personel.sicil,
            ad = f.personel.ad,
            tarih = tarih.toString(),
            baslangic = baslangic,
            bitis = bitis,
            ertesiGun = ertesi,
            sureDk = sure,
            telafiTuru = telafiTuru,
            aciklama = aciklama.trim(),
            giren = o.kullanici,
            girenAd = o.ad,
            girisZamani = simdi,
            guncellemeZamani = simdi,
            guncelleyen = o.kullanici,
            silindi = false,
        )
        val islem = if (eski == null) "ekle" else "guncelle"
        viewModelScope.launch {
            _kayitIslemi.value = KayitIslemi.Isleniyor
            val cakisanlar = try {
                depo.cakismaKontrolu(kayit, tumGirenler = f.talep != null)
            } catch (e: Exception) {
                emptyList()
            }
            if (cakisanlar.isNotEmpty()) {
                _kayitIslemi.value = KayitIslemi.CakismaUyarisi(kayit, islem, cakisanlar, f.talep)
            } else {
                yaz(kayit, islem, f.talep)
            }
        }
    }

    fun cakismayaRagmenKaydet() {
        val c = _kayitIslemi.value as? KayitIslemi.CakismaUyarisi ?: return
        viewModelScope.launch { yaz(c.kayit, c.islem, c.talep) }
    }

    fun islemSifirla() {
        _kayitIslemi.value = KayitIslemi.Bos
    }

    private suspend fun yaz(kayit: Kayit, islem: String, talep: GelenTalep?) {
        _kayitIslemi.value = KayitIslemi.Isleniyor
        try {
            // Kayıt depoya ulaşmadan talep kabul edilmez; karar kaydetmeden önce cihaza yazılır ve kayıt gidene kadar bekler.
            talep?.let { t ->
                withContext(Dispatchers.IO) {
                    if (kap.kisisel.acikMi(t) == false) {
                        throw IslemHatasi("Talep bu sırada geri çekilmiş veya sonuçlanmış. Kayıt değiştirilmedi; talepleri yenileyin.")
                    }
                    kap.kisisel.kabulBeklet(t, kayit)
                }
            }
            val s = try {
                depo.kaydet(kayit, islem)
            } catch (e: IslemHatasi) {
                talep?.let { kap.kisisel.kabulVazgec(it) } // yetki yok: kayıt sıraya da alınmadı
                throw e
            }
            talep?.let { t ->
                _talepler.value = _talepler.value.let { y ->
                    y.copy(veri = y.veri.map { if (it.yol == t.yol && it.talep == t.talep) it.copy(kabulBekliyor = true) else it })
                }
            }
            if (s.durum == KaydetDurumu.GONDERILDI) kisiselEsitle()
            val bitti = KayitIslemi.Bitti(s, islem, kayit)
            _sonuc.value = bitti
            _kayitIslemi.value = bitti
        } catch (e: Exception) {
            _kayitIslemi.value = KayitIslemi.Hata(e.message ?: "Kaydedilemedi")
        }
    }

    /** Yumuşak silme (silindi = true). */
    fun sil(k: Kayit) {
        val o = oturum ?: return
        viewModelScope.launch {
            try {
                val s = depo.kaydet(
                    k.copy(silindi = true, guncellemeZamani = FmKurallari.simdi(), guncelleyen = o.kullanici),
                    "sil",
                )
                if (s.durum == KaydetDurumu.GONDERILDI) kisiselEsitle()
                mesaj(if (s.durum == KaydetDurumu.GONDERILDI) "Kayıt silindi" else "İnternet yok – silme sıraya alındı")
            } catch (e: Exception) {
                mesaj("Silinemedi: ${e.message}")
            }
            kayitlarimYukle()
            if (o.yonetici && _rapor.value.veri.isNotEmpty()) raporYukle()
        }
    }

    // ------------------------------------------------------------------ listeler

    fun kayitlarimYukle(ay: YearMonth = _kayitlarimAy.value) {
        val o = oturum ?: return
        _kayitlarimAy.value = ay
        oturumIsi {
            _kayitlarim.value = _kayitlarim.value.copy(yukleniyor = true, hata = null)
            val v = depo.kullaniciAyKayitlari(ay.toString(), o.kullanici)
            ensureActive()
            if (_kayitlarimAy.value != ay) return@oturumIsi
            val liste = v.deger.filter { !it.silindi }
                .sortedWith(compareByDescending<Kayit> { it.tarih }.thenByDescending { it.baslangic })
            _kayitlarim.value = Yukleme(liste, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
        }
    }

    fun raporYukle(ay: YearMonth = _raporAy.value) {
        val o = oturum ?: return
        if (!o.yonetici) return
        _raporAy.value = ay
        oturumIsi {
            _rapor.value = _rapor.value.copy(yukleniyor = true, hata = null)
            val v = depo.ayTumKayitlari(ay.toString())
            ensureActive()
            if (_raporAy.value != ay) return@oturumIsi
            _rapor.value = Yukleme(v.deger, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
        }
    }

    /** Yıllık rapor verisini yükler (git/trees + blob önbelleği). */
    fun yillikYukle(yil: Int = _yillikYil.value) {
        val o = oturum ?: return
        if (!o.yonetici) return
        val yilDegisti = yil != _yillikYil.value
        _yillikYil.value = yil
        yillikIs?.cancel()
        yillikIs = oturumIsi {
            _yillik.value = if (yilDegisti) Yukleme(emptyList(), yukleniyor = true) else _yillik.value.copy(yukleniyor = true, hata = null)
            _yillikIlerleme.value = 0 to 12
            val v = depo.yilKayitlari(yil) { a, t -> _yillikIlerleme.value = a to t }
            ensureActive()
            if (_yillikYil.value != yil) return@oturumIsi
            _yillik.value = Yukleme(v.deger, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
            _yillikIlerleme.value = null
        }
    }

    /** Vardiya amirinin aylık raporu (salt okunur, kendi hattı). Yönetici kendi raporunu kullanır. */
    fun amirAylikYukle(ay: YearMonth = _raporAy.value) {
        if (oturum?.yonetici != false) return
        val degisti = ay != _raporAy.value
        _raporAy.value = ay
        amirYukle(_amirAylik, degisti, AmirRaporHesabi.Donem(ay.year, ay.monthValue))
    }

    /** Vardiya amirinin yıllık raporu (salt okunur, kendi hattı). */
    fun amirYillikYukle(yil: Int = _yillikYil.value) {
        if (oturum?.yonetici != false) return
        val degisti = yil != _yillikYil.value
        _yillikYil.value = yil
        amirYukle(_amirYillik, degisti, AmirRaporHesabi.Donem(yil))
    }

    private fun amirYukle(hedef: MutableStateFlow<Yukleme<AmirRaporHesabi.Ozet?>>, donemDegisti: Boolean, donem: AmirRaporHesabi.Donem) {
        amirIs?.cancel()
        amirIs = oturumIsi {
            hedef.value = if (donemDegisti) Yukleme(null, yukleniyor = true) else hedef.value.copy(yukleniyor = true, hata = null)
            _yillikIlerleme.value = if (donem.ay == null) 0 to 12 else null
            val v = depo.amirRaporu(donem) { a, t -> if (isActive) _yillikIlerleme.value = a to t }
            ensureActive()
            hedef.value = Yukleme(v.deger, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
            _yillikIlerleme.value = null
        }
    }

    /** Yıllık CSV: dosya adı ve içerik. */
    fun yillikCsvHazirla(ozet: YillikRaporHesabi.Ozet): Pair<String, String> =
        YillikRaporHesabi.csvDosyaAdi(ozet.yil, ozet.yerleske, LocalDate.now()) to YillikRaporHesabi.csvOlustur(ozet)

    /** CSV (TASARIM §6): dosya adı ve içerik. */
    fun csvHazirla(kayitlar: List<Kayit>): Pair<String, String> {
        val ad = FmKurallari.csvDosyaAdi(_raporAy.value.toString(), LocalDate.now())
        return ad to FmKurallari.csvOlustur(kayitlar)
    }

    fun mesajGoster(m: String) = mesaj(m)

    // ------------------------------------------------------------------ kullanıcılar (yönetici, §3.4)

    fun kullanicilarYukle() {
        if (oturum?.yonetici != true) return
        oturumIsi {
            _kullanicilar.value = _kullanicilar.value.copy(yukleniyor = true, hata = null)
            _kullanicilar.value = try {
                val liste = yonetim.listele()
                oturumuTazele()
                Yukleme(liste, hata = yonetim.personelUyarisi)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _kullanicilar.value.copy(yukleniyor = false, hata = e.message ?: "Liste alınamadı")
            }
        }
    }

    /** Kişisel depo erişimi arka planda tazelendiyse ekranlar da görsün (ör. PC'den yeni kuruldu). */
    private fun oturumuTazele() {
        val yeni = oy.oturum ?: return
        if (oturum != null && oturum != yeni) _durum.value = UygulamaDurumu.Hazir(yeni)
    }

    private fun kullaniciIslemi(blok: suspend () -> String?) {
        if (_kullaniciIsleniyor.value) return
        viewModelScope.launch {
            _kullaniciIsleniyor.value = true
            try {
                blok()?.let { _kullaniciBilgi.value = it }
            } catch (e: IslemHatasi) {
                _kullaniciBilgi.value = e.message
            } catch (e: Exception) {
                _kullaniciBilgi.value = "İşlem yapılamadı: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _kullaniciIsleniyor.value = false
            }
            kullanicilarYukle()
            // Hesap, hat veya yetki değişimi personelin profilini etkiler.
            kisiselEsitle()
        }
    }

    /** Geçici şifre sonucunun gösterildiği TEK metin (ekleme ve sıfırlama). Personelde metin yerine davet ekranı açılır (null). */
    private fun geciciSifreMetni(baslik: String, g: GeciciGiris): String? {
        g.davet?.let {
            _verilenDavet.value = DavetGosterimi(g.kullanici, g.geciciSifre, it)
            return null
        }
        return "$baslik\n\nKullanıcı adı: ${g.kullanici}, geçici şifre: ${g.geciciSifre}\n\n" +
            "7 gün içinde giriş yapıp yeni şifre belirlemeli."
    }

    fun davetKapat() {
        _verilenDavet.value = null
    }

    fun kullaniciEkle(sicil: String, ad: String, rol: String, yerleske: String? = null) = kullaniciIslemi {
        geciciSifreMetni("Kullanıcı eklendi.", yonetim.ekle(sicil, ad, rol, yerleske))
    }

    /** Yerleşke ata: null = otomatik (personel listesinden). */
    fun kullaniciYerleskeAta(satir: AyarKurallari.KullaniciSatiri, yerleske: String?) = kullaniciIslemi {
        yonetim.yerleskeAta(satir, yerleske)
        mesaj("Yerleşke güncellendi")
        null
    }

    fun kullaniciSifreSifirla(satir: AyarKurallari.KullaniciSatiri) = kullaniciIslemi {
        geciciSifreMetni("Şifre sıfırlandı.", yonetim.sifreSifirla(satir))
    }

    fun kullaniciRolDegistir(satir: AyarKurallari.KullaniciSatiri, rol: String) = kullaniciIslemi {
        val g = yonetim.rolDegistir(satir, rol)
        mesaj("Yetki değiştirildi")
        g?.let { geciciSifreMetni("Yetki değiştirildi. Kişi yeni yetkisiyle yeniden giriş yapmalı.", it) }
    }

    fun kullaniciSil(satir: AyarKurallari.KullaniciSatiri) = kullaniciIslemi {
        yonetim.sil(satir)
        mesaj("Kullanıcı silindi")
        null
    }

    fun kullaniciBilgiKapat() {
        _kullaniciBilgi.value = null
    }

    // ------------------------------------------------------------------ kişisel depo: amir/yönetici (TASARIM §12.5-12.6)

    /** Kaydı ulaşan talepleri kabul eder, personelin kişisel dosyalarını günceller, sonra talep listesini tazeler. */
    private fun kisiselEsitle() {
        val o = oturum ?: return
        if (o.calisan || o.kisisel == null) return
        if (esitlemeIs?.isActive == true) {
            esitlemeTekrar = true
            return
        }
        esitlemeIs = oturumIsi {
            do {
                esitlemeTekrar = false
                try {
                    withContext(Dispatchers.IO) {
                        kap.kisisel.kabulleriIsle().forEach { mesaj(it) }
                        kap.kisisel.yayimla()
                    }
                    _esitlemeHatasi.value = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: java.io.IOException) {
                    _esitlemeHatasi.value = "İnternet bağlantısı yok"
                } catch (e: Exception) {
                    _esitlemeHatasi.value = e.message ?: e.javaClass.simpleName
                }
            } while (esitlemeTekrar)
            taleplerYukle()
        }
    }

    fun taleplerYukle() {
        val o = oturum ?: return
        if (o.calisan || o.kisisel == null) return
        talepIs?.cancel()
        talepIs = oturumIsi {
            _talepler.value = _talepler.value.copy(yukleniyor = true, hata = null)
            _talepler.value = try {
                Yukleme(withContext(Dispatchers.IO) { kap.kisisel.talepler() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                _talepler.value.copy(yukleniyor = false, hata = "İnternet bağlantısı yok")
            } catch (e: Exception) {
                _talepler.value.copy(yukleniyor = false, hata = e.message ?: "Talepler alınamadı")
            }
        }
    }

    /** Talebi normal FM formunda açar (önerilen saatlerle). Açılamıyorsa ileti gösterir ve false döner. */
    fun talepKaydiBaslat(g: GelenTalep): Boolean {
        val t = g.talep
        val kisi = if (t.duzeltme) {
            val k = g.kayit ?: return false
            Personel(sicil = k.sicil, ad = k.ad, yerleske = k.yerleske)
        } else {
            val liste = _personel.value.veri
            val hat = YerleskeKurallari.kullaniciYerleskesi(g.meta.yerleske, g.meta.kullanici, liste).yerleske
            if (hat == null) {
                mesaj("${g.meta.ad} için yerleşke tanımlı değil; yönetici Kullanıcılar ekranından atamalı.")
                return false
            }
            liste.firstOrNull { FmKurallari.sicilNormal(it.sicil) == FmKurallari.sicilNormal(g.meta.kullanici) }
                ?: Personel(sicil = g.meta.kullanici, ad = g.meta.ad, yerleske = hat)
        }
        _form.value = FmFormu(kisi, g.kayit, g)
        _kayitIslemi.value = KayitIslemi.Bos
        return true
    }

    private fun talepIslemi(blok: suspend () -> Unit) {
        if (_talepIsleniyor.value) return
        viewModelScope.launch {
            _talepIsleniyor.value = true
            _talepHatasi.value = null
            try {
                blok()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _talepHatasi.value = e.message ?: "İşlem yapılamadı"
                mesaj(e.message ?: "İşlem yapılamadı")
            } finally {
                _talepIsleniyor.value = false
            }
            if (oturum?.calisan == true) calisanYenile() else taleplerYukle()
        }
    }

    fun talepReddet(g: GelenTalep, gerekce: String) = talepIslemi {
        kap.kisisel.reddet(g, gerekce)
        mesaj("Talep reddedildi")
    }

    fun talepHatasiTemizle() {
        _talepHatasi.value = null
    }

    // ------------------------------------------------------------------ yalnız kendini gören personel (TASARIM §12.7)

    /** denetle: hesap bu arada kapatıldıysa (yeni davet, silme) oturum kapanır; açılışta zaten denetlenmiştir. */
    fun calisanYenile(denetle: Boolean = true) {
        if (oturum?.calisan != true) return
        calisanIs?.cancel()
        calisanIs = oturumIsi {
            if (denetle) {
                oy.calisanDenetle()?.let {
                    cikis()
                    _durum.value = UygulamaDurumu.Giris(it)
                    return@oturumIsi
                }
                oturumuTazele()
            }
            _benimYillar.value = _benimYillar.value.copy(yukleniyor = true, hata = null)
            _taleplerim.value = _taleplerim.value.copy(yukleniyor = true, hata = null)
            try {
                val yil = TalepKurallari.bugun().year
                val sonuc = withContext(Dispatchers.IO) { listOf(yil, yil - 1).map { it to kap.calisan.yil(it) } }
                _benimYillar.value = Yukleme(
                    sonuc.mapNotNull { (y, v) -> v.deger?.let { y to it } }.toMap(),
                    hata = sonuc.firstNotNullOfOrNull { it.second.hata },
                    cevrimdisi = sonuc.any { it.second.cevrimdisi },
                )
                val p = withContext(Dispatchers.IO) { kap.calisan.profil() }
                _benimProfil.value = Yukleme(p.deger, hata = p.hata, cevrimdisi = p.cevrimdisi)
                val t = withContext(Dispatchers.IO) { kap.calisan.talepler() }
                // Ağ yokken son görülen talepler ekranda kalır.
                _taleplerim.value = Yukleme(if (t.hata == null) t.deger else _taleplerim.value.veri, hata = t.hata, cevrimdisi = t.cevrimdisi)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message ?: "Veriler alınamadı"
                _benimYillar.value = _benimYillar.value.copy(yukleniyor = false, hata = m)
                _taleplerim.value = _taleplerim.value.copy(yukleniyor = false, hata = m)
            }
        }
    }

    fun talepGonder(t: Talep, tamam: () -> Unit) = talepIslemi {
        if (zorunluGuncelleme) throw IslemHatasi("Bu sürüm artık kullanılamıyor. Güncel uygulamayı indirin.")
        withContext(Dispatchers.IO) { kap.calisan.gonder(t) }
        mesaj("Talebiniz gönderildi")
        tamam()
    }

    fun talepGeriCek(t: Talep) = talepIslemi {
        withContext(Dispatchers.IO) { kap.calisan.geriCek(t) }
        mesaj("Talep geri çekildi")
    }

    private companion object {
        const val GUN_MS = 24L * 60 * 60 * 1000
        const val TAZELEME_MS = 5L * 60 * 1000
    }
}
