// FM Mesai web: veri deposu (fm-veri) işlemleri (KayitDeposu.kt'nin karşılığı). TASARIM §4.
// Çevrimdışı kuyruk YOKTUR (web'de kişisel veri tarayıcıda kalıcı tutulmaz): gönderilemeyen kayıt hata olarak bildirilir.
import * as G from "./github.js";
import { TELAFI_SIK, TELAFI_TUM, YETKI_YOK, ay, birlestir, cakisanlar, kayitYolu, kayitlariOku, kullaniciYerleskesi, yerleskeYetkiliMi } from "./kurallar.js";
import { IslemHatasi, hataMetni } from "./oturum.js";

const KAYIT_YOLU_DESEN = /^kayitlar\/\d{4}-\d{2}\/[^/]+\.json$/;

/** Bellekteki (yalnız bu sayfa ömrü) personel listesi. */
let personelOnbellek = [];
export const personelListesi = () => personelOnbellek;

export async function personelGetir(o) {
  const d = await G.dosyaOku(o.token, o.veriRepo, "personel.json");
  if (!d) throw new IslemHatasi("Personel listesi (personel.json) veri deposunda yok.");
  const kok = JSON.parse(d.icerik);
  personelOnbellek = Array.isArray(kok.personel) ? kok.personel : [];
  return personelOnbellek;
}

export async function telafiTurleriGetir(o) {
  try {
    const d = await G.dosyaOku(o.token, o.veriRepo, "ayarlar/telafi-turleri.json");
    if (d) {
      const t = JSON.parse(d.icerik);
      if ((t.tum && t.tum.length) || (t.sik && t.sik.length)) return t;
    }
  } catch (e) {
    /* gömülü varsayılana düş */
  }
  return { sik: TELAFI_SIK, tum: TELAFI_TUM };
}

export const yerleskeBilgisi = (o) => kullaniciYerleskesi(o.metaYerleske, o.kullanici, personelOnbellek);

/** Bir kullanıcının o aya ait kayıt dosyası. */
export async function kullaniciAyKayitlari(o, ayKodu, kullanici) {
  const d = await G.dosyaOku(o.token, o.veriRepo, kayitYolu(ayKodu, kullanici));
  return kayitlariOku(d?.icerik);
}

/** Ay klasöründeki tüm kullanıcı dosyaları (yönetici: çakışma kontrolü, rapor). */
export async function ayTumKayitlari(o, ayKodu) {
  const yollar = await G.klasorListele(o.token, o.veriRepo, `kayitlar/${ayKodu}`);
  const dosyalar = await Promise.all(yollar.map((y) => G.dosyaOku(o.token, o.veriRepo, y)));
  return dosyalar.flatMap((d) => kayitlariOku(d?.icerik));
}

/** Çakışma kontrolü: yönetici tüm dosyalar, personel kendi dosyası. */
export async function cakismaKontrolu(o, yeni) {
  const a = ay(yeni.tarih);
  const mevcut = o.rol === "yonetici" ? await ayTumKayitlari(o, a) : await kullaniciAyKayitlari(o, a, o.kullanici);
  return cakisanlar(yeni, mevcut);
}

/**
 * Kaydı yazar (islem: ekle | guncelle | sil). Yerleşke yetkisi kayıt anında denetlenir.
 * Dosya sahibi = kaydı GİREN kullanıcı (yönetici başkasının kaydını düzenlerse sahibinin dosyasında güncellenir).
 * sha ile PUT; 409/422 çakışmada yeniden oku-birleştir, en çok 3 tekrar.
 */
export async function kaydet(o, kayit, islem) {
  if (!yerleskeYetkiliMi(o.rol, yerleskeBilgisi(o).yerleske, kayit.yerleske)) throw new IslemHatasi(YETKI_YOK);
  const yol = kayitYolu(ay(kayit.tarih), kayit.giren);
  const mesaj = `FM: ${o.kullanici} ${kayit.tarih} ${kayit.sicil} ${islem}`;
  try {
    for (let tekrar = 0; ; tekrar++) {
      const mevcut = await G.dosyaOku(o.token, o.veriRepo, yol);
      const b = birlestir(mevcut?.icerik, kayit.giren, kayit);
      if (!b.degisti) return;
      try {
        await G.dosyaYaz(o.token, o.veriRepo, yol, b.json, mevcut?.sha ?? null, mesaj);
        return;
      } catch (e) {
        if (!(e instanceof G.CakismaHatasi)) throw e;
        if (tekrar >= 3) throw new IslemHatasi("Kayıt dosyası 3 denemede güncellenemedi (çakışma). Biraz sonra tekrar deneyin.");
      }
    }
  } catch (e) {
    throw new IslemHatasi(e instanceof G.AgHatasi ? "İnternet bağlantısı yok. Kayıt gönderilemedi; bağlantı gelince yeniden deneyin." : hataMetni(e));
  }
}

export { KAYIT_YOLU_DESEN };
