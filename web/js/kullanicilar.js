// FM Mesai web: yönetici "Kullanıcılar" işlemleri (KullaniciYonetimi.kt + AyarKurallari.kt'nin karşılığı), TASARIM §3.4, §9.2.
// Web sürümünde BIBER gömülü olmadığı için (kullanıcı kararı 2026-12-11) kullanıcı EKLEME ve ŞİFRE SIFIRLAMA yoktur:
// geçici şifreli kayıt biber olmadan oluşturulamaz, bu iki işlem telefondaki uygulamadan yapılır.
// Rol, yerleşke ve silme işlemleri biber gerektirmez; tek commit'lik geçmişle fm-ayar'a yazılır (§3.5).
import * as K from "./kripto.js";
import * as G from "./github.js";
import { IslemHatasi, hataMetni, kullaniciGuncelle } from "./oturum.js";
import { YERLESKELER, aramaNormal, kullaniciYerleskesi, yerleskeNormal, trSirala } from "./kurallar.js";

export const DURUM = { AKTIF: "AKTIF", ILK_GIRIS: "ILK_GIRIS_BEKLENIYOR", SURESI_DOLDU: "SURESI_DOLDU" };

export function kullaniciDurumu(kayit, simdi) {
  if (!kayit.gecici) return DURUM.AKTIF;
  return K.suresiDoldu(kayit, simdi) ? DURUM.SURESI_DOLDU : DURUM.ILK_GIRIS;
}

/** kullanicilar.json kayıtlarından satır listesi: {kayit, meta|null, durum, yonetici}. Meta'sızlar sona, kalanlar ada göre. */
export async function satirlariKur(kayitlar, k, simdi = new Date()) {
  const satirlar = await Promise.all(kayitlar.map(async (kayit) => {
    let meta = null;
    try {
      meta = await K.metaCoz(kayit, k);
    } catch (e) {
      meta = null;
    }
    return { kayit, meta, durum: kullaniciDurumu(kayit, simdi), yonetici: meta?.rol === "yonetici" };
  }));
  return satirlar.sort((a, b) => (a.meta == null) - (b.meta == null) || trSirala(aramaNormal(a.meta?.ad ?? ""), aramaNormal(b.meta?.ad ?? "")));
}

/** Silme / rol düşürme korumaları (§3.4). Hata metni ya da null. yeniRol = null → silme. */
export function yetkiKorumasi(satirlar, hedefHash, benimHash, yeniRol) {
  const kucuk = (x) => String(x).toLowerCase();
  const hedef = satirlar.find((s) => kucuk(s.kayit.h) === kucuk(hedefHash));
  if (!hedef) return "Kullanıcı bulunamadı.";
  const kendisi = kucuk(hedefHash) === kucuk(benimHash);
  if (yeniRol === null && kendisi) return "Kendinizi silemezsiniz.";
  if (yeniRol !== null && yeniRol !== "yonetici" && kendisi) return "Kendi rolünüzü düşüremezsiniz.";
  const dusuyor = hedef.yonetici && (yeniRol === null || yeniRol !== "yonetici");
  if (dusuyor && satirlar.filter((s) => s.yonetici).length <= 1) return "Son yönetici silinemez veya rolü düşürülemez.";
  return null;
}

/** Satırın yerleşkesi ve kaynağı: {yerleske, kaynak: "ATANMIS"|"LISTEDEN"|"TANIMSIZ"}. */
export function satirYerleskesi(satir, personel) {
  return kullaniciYerleskesi(satir.meta?.yerleske, satir.meta?.kullanici ?? "", personel);
}

function yonetici(o) {
  if (!o) throw new IslemHatasi("Oturum açık değil.");
  if (o.rol !== "yonetici") throw new IslemHatasi("Bu işlem yalnızca yöneticiler içindir.");
}

async function agla(islem, blok) {
  try {
    return await blok();
  } catch (e) {
    throw e instanceof IslemHatasi ? e : new IslemHatasi(hataMetni(e, islem));
  }
}

/** Taze kullanıcı listesi (token ile, önbelleksiz). */
export function listele(o) {
  return agla("Kullanıcı listesi", async () => {
    yonetici(o);
    const metin = await G.apiHamDosya(o.ayarRepo, "kullanicilar.json", o.token);
    if (metin === null) throw new IslemHatasi("Kullanıcı listesi bulunamadı.");
    let dosya;
    try {
      dosya = JSON.parse(metin);
      if (!Array.isArray(dosya.kullanicilar)) throw new Error("biçim");
    } catch (e) {
      throw new IslemHatasi("Kullanıcı listesi okunamadı.");
    }
    return satirlariKur(dosya.kullanicilar, K.b64Coz(o.k));
  });
}

async function metaYaz(k, meta) {
  // Alan sırası Android ile aynı: kullanici, ad, rol, [yerleske].
  const duz = { kullanici: meta.kullanici, ad: meta.ad, rol: meta.rol };
  const y = yerleskeNormal(meta.yerleske);
  if (y) duz.yerleske = y;
  const { iv, ct } = await K.sifrele(k, JSON.stringify(duz));
  return { meta_iv: iv, meta: ct, guncelleme: K.zamanMetni(new Date()) };
}

function metaSatiri(satir, dosyaKayitlari, k, hedefHash) {
  return satirlariKur(dosyaKayitlari, k).then((l) => l.find((s) => String(s.kayit.h).toLowerCase() === String(hedefHash).toLowerCase()));
}

/** Rol değiştirme: yalnızca meta yeniden yazılır. */
export function rolDegistir(o, satir, yeniRol) {
  return agla("Rol değiştirme", async () => {
    yonetici(o);
    if (yeniRol !== "yonetici" && yeniRol !== "personel") throw new IslemHatasi("Geçersiz rol.");
    const k = K.b64Coz(o.k);
    const meta0 = satir.meta;
    if (!meta0) throw new IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); telefondan veya PC'den değiştirin.");
    await kullaniciGuncelle(o.token, o.ayarRepo, `ayar: rol ${meta0.kullanici}`, satir.kayit.h, async (dosya) => {
      const satirlar = await satirlariKur(dosya.kullanicilar, k);
      const hata = yetkiKorumasi(satirlar, satir.kayit.h, o.h, yeniRol);
      if (hata) throw new IslemHatasi(hata);
      const guncel = (await metaSatiri(satir, dosya.kullanicilar, k, satir.kayit.h))?.meta ?? meta0;
      return metaYaz(k, { ...guncel, rol: yeniRol });
    });
  });
}

/** Yerleşke ata (§9.2): yalnız meta yeniden yazılır. yerleske = null → otomatik (personel listesinden). */
export function yerleskeAta(o, satir, yerleske) {
  return agla("Yerleşke atama", async () => {
    yonetici(o);
    const k = K.b64Coz(o.k);
    const meta0 = satir.meta;
    if (!meta0) throw new IslemHatasi("Bu kaydın kullanıcı bilgisi yok (eski kayıt); telefondan veya PC'den değiştirin.");
    const yeni = yerleskeNormal(yerleske);
    if (yeni && !YERLESKELER.includes(yeni)) throw new IslemHatasi(`Geçersiz yerleşke: ${yeni}`);
    await kullaniciGuncelle(o.token, o.ayarRepo, `ayar: yerleske ${meta0.kullanici}`, satir.kayit.h, async (dosya) => {
      const mevcut = dosya.kullanicilar.find((x) => String(x.h).toLowerCase() === String(satir.kayit.h).toLowerCase());
      if (!mevcut) throw new IslemHatasi("Kullanıcı bulunamadı (başka biri silmiş olabilir).");
      let guncel = null;
      try {
        guncel = await K.metaCoz(mevcut, k);
      } catch (e) {
        guncel = null;
      }
      return metaYaz(k, { ...(guncel ?? meta0), yerleske: yeni });
    });
  });
}

/** Silme: kayıt listeden çıkarılır. */
export function sil(o, satir) {
  return agla("Kullanıcı silme", async () => {
    yonetici(o);
    const k = K.b64Coz(o.k);
    const etiket = satir.meta?.kullanici ?? "h:" + String(satir.kayit.h).slice(0, 8);
    await kullaniciGuncelle(o.token, o.ayarRepo, `ayar: sil ${etiket}`, satir.kayit.h, async (dosya) => {
      const satirlar = await satirlariKur(dosya.kullanicilar, k);
      const hata = yetkiKorumasi(satirlar, satir.kayit.h, o.h, null);
      if (hata) throw new IslemHatasi(hata);
      return null;
    });
  });
}
