package tr.fmmesai.app.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tr.fmmesai.app.BuildConfig
import tr.fmmesai.app.FmApp
import tr.fmmesai.app.veri.BaslangicSonucu
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.GirisHatasi
import tr.fmmesai.app.veri.KaydetDurumu
import tr.fmmesai.app.veri.KaydetSonucu
import tr.fmmesai.app.veri.Kayit
import tr.fmmesai.app.veri.KuyrukOgesi
import tr.fmmesai.app.veri.Oturum
import tr.fmmesai.app.veri.Personel
import tr.fmmesai.app.veri.SurumBilgisi
import tr.fmmesai.app.veri.TelafiTurleri
import tr.fmmesai.app.veri.TelafiVarsayilan
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

sealed interface UygulamaDurumu {
    data object Yukleniyor : UygulamaDurumu
    data class Giris(val mesaj: String?) : UygulamaDurumu
    data class Hazir(val oturum: Oturum) : UygulamaDurumu
}

data class Yukleme<T>(
    val veri: T,
    val yukleniyor: Boolean = false,
    val hata: String? = null,
    val cevrimdisi: Boolean = false,
)

/** FM giriş formunun bağlamı: yeni kayıtta personel, düzenlemede mevcut kayıt. */
data class FmFormu(val personel: Personel, val duzenlenen: Kayit?)

sealed interface KayitIslemi {
    data object Bos : KayitIslemi
    data object Isleniyor : KayitIslemi
    data class CakismaUyarisi(val kayit: Kayit, val islem: String, val cakisanlar: List<Kayit>) : KayitIslemi
    data class Bitti(val sonuc: KaydetSonucu, val islem: String, val kayit: Kayit) : KayitIslemi
    data class Hata(val mesaj: String) : KayitIslemi
}

class AnaViewModel(app: Application) : AndroidViewModel(app) {

    private val kap = (app as FmApp).kap
    private val oy = kap.oturum
    private val depo = kap.kayitDeposu
    private val yerel = kap.yerel

    private val _durum = MutableStateFlow<UygulamaDurumu>(UygulamaDurumu.Yukleniyor)
    val durum: StateFlow<UygulamaDurumu> = _durum.asStateFlow()

    private val _girisIsleniyor = MutableStateFlow(false)
    val girisIsleniyor: StateFlow<Boolean> = _girisIsleniyor.asStateFlow()

    val kuyruk: StateFlow<List<KuyrukOgesi>> = depo.kuyruk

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

    val oturum: Oturum? get() = (durum.value as? UygulamaDurumu.Hazir)?.oturum

    val surumAdi: String = BuildConfig.VERSION_NAME
    val surumKodu: Int = BuildConfig.VERSION_CODE
    val depoSahibi: String = BuildConfig.GH_SAHIP
    val indirmeLinki: String = "https://github.com/${BuildConfig.GH_SAHIP}/fm-uygulama/releases/latest/download/fm-mesai.apk"

    init {
        baslat()
        agiDinle()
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
                    if (s.cevrimdisi) mesaj("İnternet yok – çevrimdışı çalışılıyor")
                }
                is BaslangicSonucu.GirisGerekli -> _durum.value = UygulamaDurumu.Giris(s.mesaj)
            }
        }
    }

    private fun hazirla(o: Oturum) {
        _durum.value = UygulamaDurumu.Hazir(o)
        _personel.value = Yukleme(depo.onbellektenPersonelListesi())
        _telafi.value = depo.onbellektenTelafi()
        _yerleske.value = yerel.sonYerleske
        personelYenile()
        telafiYenile()
        kuyruguGonder(sessiz = true)
        guncellemeDenetle(sessiz = true)
    }

    fun giris(kullaniciAdi: String, sifre: String) {
        if (_girisIsleniyor.value) return
        viewModelScope.launch {
            _girisIsleniyor.value = true
            try {
                val o = oy.giris(kullaniciAdi, sifre)
                depo.yenidenYukle()
                hazirla(o)
            } catch (e: GirisHatasi) {
                _durum.value = UygulamaDurumu.Giris(e.message)
            } catch (e: Exception) {
                _durum.value = UygulamaDurumu.Giris("Beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _girisIsleniyor.value = false
            }
        }
    }

    fun cikis() {
        oy.tamCikis()
        depo.yenidenYukle()
        _personel.value = Yukleme(emptyList())
        _kayitlarim.value = Yukleme(emptyList())
        _rapor.value = Yukleme(emptyList())
        _form.value = null
        _sonuc.value = null
        _kayitIslemi.value = KayitIslemi.Bos
        _durum.value = UygulamaDurumu.Giris(null)
    }

    fun uygulamaOnde() {
        if (oturum != null && kuyruk.value.isNotEmpty()) kuyruguGonder(sessiz = true)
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
        if (oturum == null) return
        viewModelScope.launch {
            _personel.value = _personel.value.copy(yukleniyor = true, hata = null)
            val v = depo.personelGetir()
            _personel.value = Yukleme(v.deger, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
        }
    }

    private fun telafiYenile() {
        if (oturum == null) return
        viewModelScope.launch { _telafi.value = depo.telafiTurleriGetir() }
    }

    fun kuyruguGonder(sessiz: Boolean = false) {
        if (oturum == null || _gonderiliyor.value) return
        viewModelScope.launch {
            _gonderiliyor.value = true
            try {
                val r = depo.kuyruguGonder()
                when {
                    r.gonderilen > 0 && r.kalan == 0 -> mesaj("Bekleyen ${r.gonderilen} kayıt gönderildi")
                    r.gonderilen > 0 -> mesaj("${r.gonderilen} kayıt gönderildi, ${r.kalan} kayıt bekliyor")
                    r.kalan > 0 && !sessiz -> mesaj("Gönderilemedi: ${r.hata ?: "bilinmeyen hata"}")
                    r.kalan == 0 && !sessiz -> mesaj("Bekleyen kayıt yok")
                }
            } catch (e: Exception) {
                if (!sessiz) mesaj("Gönderilemedi: ${e.message}")
            } finally {
                _gonderiliyor.value = false
            }
        }
    }

    fun guncellemeDenetle(sessiz: Boolean) {
        viewModelScope.launch {
            try {
                val s = kap.github.sonSurum(oy.sahip)
                if (s != null && s.numara > surumKodu) {
                    _guncelleme.value = s
                    if (!sessiz) mesaj("Yeni sürüm var: ${s.etiket}")
                } else {
                    _guncelleme.value = null
                    if (!sessiz) mesaj("Uygulama güncel (sürüm $surumAdi)")
                }
            } catch (e: Exception) {
                if (!sessiz) mesaj("Güncelleme denetlenemedi: ${if (e is java.io.IOException) "internet yok" else e.message}")
            }
        }
    }

    fun yerleskeSec(y: String) {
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
                depo.cakismaKontrolu(kayit)
            } catch (e: Exception) {
                emptyList()
            }
            if (cakisanlar.isNotEmpty()) {
                _kayitIslemi.value = KayitIslemi.CakismaUyarisi(kayit, islem, cakisanlar)
            } else {
                yaz(kayit, islem)
            }
        }
    }

    fun cakismayaRagmenKaydet() {
        val c = _kayitIslemi.value as? KayitIslemi.CakismaUyarisi ?: return
        viewModelScope.launch { yaz(c.kayit, c.islem) }
    }

    fun islemSifirla() {
        _kayitIslemi.value = KayitIslemi.Bos
    }

    private suspend fun yaz(kayit: Kayit, islem: String) {
        _kayitIslemi.value = KayitIslemi.Isleniyor
        try {
            val s = depo.kaydet(kayit, islem)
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
        viewModelScope.launch {
            _kayitlarim.value = _kayitlarim.value.copy(yukleniyor = true, hata = null)
            val v = depo.kullaniciAyKayitlari(ay.toString(), o.kullanici)
            if (_kayitlarimAy.value != ay) return@launch
            val liste = v.deger.filter { !it.silindi }
                .sortedWith(compareByDescending<Kayit> { it.tarih }.thenByDescending { it.baslangic })
            _kayitlarim.value = Yukleme(liste, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
        }
    }

    fun raporYukle(ay: YearMonth = _raporAy.value) {
        val o = oturum ?: return
        if (!o.yonetici) return
        _raporAy.value = ay
        viewModelScope.launch {
            _rapor.value = _rapor.value.copy(yukleniyor = true, hata = null)
            val v = depo.ayTumKayitlari(ay.toString())
            if (_raporAy.value != ay) return@launch
            _rapor.value = Yukleme(v.deger, yukleniyor = false, hata = v.hata, cevrimdisi = v.cevrimdisi)
        }
    }

    /** CSV (TASARIM §6): dosya adı ve içerik. */
    fun csvHazirla(kayitlar: List<Kayit>): Pair<String, String> {
        val ad = FmKurallari.csvDosyaAdi(_raporAy.value.toString(), LocalDate.now())
        return ad to FmKurallari.csvOlustur(kayitlar)
    }

    fun mesajGoster(m: String) = mesaj(m)
}
