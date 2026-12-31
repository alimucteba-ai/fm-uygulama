// FM Mesai web: oturum, giriş ve şifre akışları (OturumYoneticisi.kt + AyarDeposu.kt'nin karşılığı), TASARIM §3.3, §3.5.
// Token ve anahtar (K) YALNIZCA sessionStorage'dadır: sekme/tarayıcı kapanınca oturum kapanır. localStorage kullanılmaz.
import { SAHIP, BIBER } from "../config.js";
import * as K from "./kripto.js";
import * as G from "./github.js";
import { kullaniciDegistir, sifreKuraliHatasi, yerleskeNormal } from "./kurallar.js";

export class IslemHatasi extends Error {}

const ANAHTAR = "fm.oturum";

export const yapilandirildi = () => !!SAHIP && SAHIP !== "BELIRSIZ";
export const biberVar = () => !!BIBER && !!BIBER.trim();
export const varsayilanAyarRepo = () => `${SAHIP}/fm-ayar`;

// ---------------------------------------------------------------- sessionStorage
export function oturumOku() {
  try {
    const m = sessionStorage.getItem(ANAHTAR);
    return m ? JSON.parse(m) : null;
  } catch (e) {
    return null;
  }
}
export function oturumYaz(o) {
  sessionStorage.setItem(ANAHTAR, JSON.stringify(o));
}
/** Oturumu kapatır ve tarayıcıdaki her şeyi temizler. */
export function tamCikis() {
  try {
    sessionStorage.clear();
    localStorage.clear();
  } catch (e) {
    /* depolama kapalı olabilir */
  }
}

// ---------------------------------------------------------------- yardımcılar
async function acikOku(repo, yol) {
  try {
    const m = await G.acikDosya(repo, yol);
    if (m !== null) return m;
  } catch (e) {
    if (e instanceof G.AgHatasi) throw e;
    // API ile dene
  }
  return G.apiHamDosya(repo, yol, null);
}

async function tazeOku(repo, yol, token) {
  if (token) {
    try {
      return await G.apiHamDosya(repo, yol, token);
    } catch (e) {
      if (e instanceof G.AgHatasi) throw e;
      // token geçersiz olabilir (yenilenmiş); açık okumaya düş
    }
  }
  return acikOku(repo, yol);
}

function girisMesaji(e) {
  switch (e.tur) {
    case "SURESI_DOLDU": return "Geçici şifrenin süresi doldu, yöneticinize şifre sıfırlatın.";
    case "BIBER_YOK": return "Geçici şifreyle ilk giriş web sürümünde kapalı. İlk girişinizi ve yeni şifre belirlemeyi telefondaki FM Mesai uygulamasından yapın, sonra buradan girin.";
    case "ERISIM": return "Erişim dosyası çözülemedi. Yöneticinize başvurun.";
    case "LISTE": return "Kullanıcı listesi okunamadı. Yöneticinize başvurun.";
    case "ANAHTAR": return "Kullanıcı bilgisi çözülemedi. Yöneticinize başvurun.";
    default: return "Kullanıcı adı veya şifre hatalı";
  }
}

function oturumOlustur(c) {
  return {
    kullanici: c.kullanici,
    ad: c.ad,
    rol: c.rol,
    k: K.b64(c.anahtar),
    token: c.erisim.token,
    veriRepo: c.erisim.veri_repo,
    h: c.kayit.h,
    ayarRepo: (c.erisim.ayar_repo && c.erisim.ayar_repo.trim()) || varsayilanAyarRepo(),
    metaYerleske: yerleskeNormal(c.yerleske),
  };
}

/** Ağ ve GitHub hatalarını kullanıcı mesajına çevirir. */
export function hataMetni(e, islem = "İşlem") {
  if (e instanceof IslemHatasi) return e.message;
  if (e instanceof G.AgHatasi) return `İnternet bağlantısı yok. ${islem} için internet gerekli.`;
  if (e instanceof G.HttpHatasi) return e.message;
  if (e instanceof K.KriptoHatasi) return e.message;
  return e?.message || String(e);
}

// ---------------------------------------------------------------- giriş
/**
 * Kullanıcı adı + şifre ile giriş. Dönüş: {tur:"tamam", oturum} | {tur:"sifre_belirle", cozum}. Hata: IslemHatasi (Türkçe).
 * Geçici şifre, ancak sayfa derlemesinde BIBER gömülmüşse çalışır (config.js).
 */
export async function giris(kullaniciAdi, sifre) {
  if (!yapilandirildi()) throw new IslemHatasi("Uygulama yapılandırılmamış (depo sahibi belirsiz). Yöneticinize başvurun.");
  const ad = K.kullaniciAdiNormal(kullaniciAdi);
  if (!ad || !sifre) throw new IslemHatasi("Kullanıcı adı ve şifre gerekli.");
  const repo = varsayilanAyarRepo();
  let kj, ej;
  try {
    kj = await acikOku(repo, "kullanicilar.json");
    if (kj === null) throw new IslemHatasi("Kullanıcı listesi bulunamadı. Yöneticinize başvurun.");
    ej = await acikOku(repo, "erisim.enc");
    if (ej === null) throw new IslemHatasi("Erişim dosyası bulunamadı. Yöneticinize başvurun.");
  } catch (e) {
    if (e instanceof G.AgHatasi) throw new IslemHatasi("İnternet bağlantısı yok. Giriş için internet gerekli.");
    if (e instanceof G.HttpHatasi) throw new IslemHatasi(`Kullanıcı listesi indirilemedi (${e.kod}).`);
    throw e;
  }
  let cozum;
  try {
    cozum = await K.girisCoz(kj, ej, ad, sifre, BIBER, new Date());
  } catch (e) {
    if (!(e instanceof K.KriptoHatasi)) throw e;
    // Raw önbelleği gecikmiş olabilir (yeni eklenen / sıfırlanan kullanıcı): API'den taze veriyle bir kez daha dene.
    let taze = null;
    if (e.tur === "HATALI_SIFRE" || e.tur === "ERISIM") {
      try {
        const kj2 = await G.apiHamDosya(repo, "kullanicilar.json", null);
        const ej2 = await G.apiHamDosya(repo, "erisim.enc", null);
        if (kj2 !== null && ej2 !== null && (kj2 !== kj || ej2 !== ej)) taze = [kj2, ej2];
      } catch (ex) {
        taze = null;
      }
    }
    if (!taze) throw new IslemHatasi(girisMesaji(e));
    try {
      cozum = await K.girisCoz(taze[0], taze[1], ad, sifre, BIBER, new Date());
    } catch (e2) {
      if (e2 instanceof K.KriptoHatasi) throw new IslemHatasi(girisMesaji(e2));
      throw e2;
    }
  }
  if (cozum.gecici) return { tur: "sifre_belirle", cozum };
  const o = oturumOlustur(cozum);
  oturumYaz(o);
  return { tur: "tamam", oturum: o };
}

// ---------------------------------------------------------------- fm-ayar'a kullanıcı kaydı yazma (§3.5)
/**
 * fm-ayar herkese açıktır: commit mesajı SABİTTİR; sicil, ad veya türetilmiş değer (hash öneki dahil) içermez.
 * Hangi işlemin yapıldığı da yazılmaz (kimin, ne yaptığı bilgisi açık depoya sızmasın).
 */
export const AYAR_MESAJI = "ayar: guncelle";

export async function kullaniciGuncelle(token, repo, hash, hesapla) {
  for (let deneme = 0; ; deneme++) {
    const sha = await G.anaDalSha(token, repo);
    const agac = await G.commitAgaci(token, repo, sha);
    const metin = await G.apiHamDosya(repo, "kullanicilar.json", token, sha);
    let dosya = { surum: 2, kullanicilar: [] };
    if (metin !== null) {
      try {
        dosya = JSON.parse(metin);
        if (!Array.isArray(dosya.kullanicilar)) throw new Error("biçim");
      } catch (e) {
        throw new IslemHatasi("Ayar deposundaki kullanıcı listesi okunamadı.");
      }
    }
    const yeni = await hesapla(dosya);
    const json = kullaniciDegistir(metin, hash, yeni);
    try {
      await G.tekCommitYaz(token, repo, sha, agac, { "kullanicilar.json": json }, AYAR_MESAJI);
      return;
    } catch (e) {
      if (!(e instanceof G.CakismaHatasi)) throw e;
      if (deneme >= 3) throw new IslemHatasi("Ayar deposu aynı anda başka bir işlemle değişti. Lütfen tekrar deneyin.");
    }
  }
}

/** İlk giriş / sıfırlama sonrası zorunlu yeni şifre (§3.3 adım 2). */
export async function yeniSifreBelirle(cozum, yeniSifre) {
  const kural = sifreKuraliHatasi(yeniSifre, cozum.kullanici);
  if (kural) throw new IslemHatasi(kural);
  const repo = (cozum.erisim.ayar_repo && cozum.erisim.ayar_repo.trim()) || varsayilanAyarRepo();
  try {
    await kullaniciGuncelle(cozum.erisim.token, repo, cozum.kayit.h, async (dosya) => {
      const mevcut = dosya.kullanicilar.find((x) => String(x.h).toLowerCase() === cozum.kayit.h.toLowerCase());
      if (!mevcut) throw new IslemHatasi("Kullanıcı kaydınız bulunamadı. Yöneticinize başvurun.");
      if (!mevcut.gecici || mevcut.ct !== cozum.kayit.ct) throw new IslemHatasi("Kaydınız bu sırada değişti. Lütfen yeniden giriş yapın.");
      return K.kaliciKayit(mevcut, cozum.kullanici, cozum.anahtar, yeniSifre, new Date());
    });
  } catch (e) {
    throw new IslemHatasi(hataMetni(e, "Şifre işlemi"));
  }
  const o = oturumOlustur(cozum);
  oturumYaz(o);
  return o;
}

/** Ayarlar → Şifre değiştir (§3.3 adım 6). */
export async function sifreDegistir(o, eskiSifre, yeniSifre) {
  const kural = sifreKuraliHatasi(yeniSifre, o.kullanici);
  if (kural) throw new IslemHatasi(kural);
  if (eskiSifre === yeniSifre) throw new IslemHatasi("Yeni şifre eskisiyle aynı olamaz.");
  const k = K.b64Coz(o.k);
  try {
    await kullaniciGuncelle(o.token, o.ayarRepo, o.h, async (dosya) => {
      const mevcut = dosya.kullanicilar.find((x) => String(x.h).toLowerCase() === o.h.toLowerCase());
      if (!mevcut) throw new IslemHatasi("Kullanıcı kaydınız bulunamadı.");
      if (mevcut.gecici) throw new IslemHatasi("Şifreniz sıfırlanmış. Oturumu kapatıp geçici şifreyle giriş yapın.");
      let bilgi;
      try {
        bilgi = await K.kullaniciCoz(mevcut, eskiSifre, BIBER, new Date());
      } catch (e) {
        throw new IslemHatasi("Mevcut şifre hatalı.");
      }
      if (bilgi.K !== o.k) throw new IslemHatasi("Erişim anahtarları yenilenmiş. Oturumu kapatıp yeniden giriş yapın.");
      return K.kaliciKayit(mevcut, o.kullanici, k, yeniSifre, new Date());
    });
  } catch (e) {
    throw new IslemHatasi(hataMetni(e, "Şifre işlemi"));
  }
}

// ---------------------------------------------------------------- açılış kontrolü (§3.3 adım 5)
/**
 * Saklı oturum varsa: kayıt silinmişse / geçiciye dönmüşse / anahtar yenilenmişse oturum kapatılır;
 * rol, ad, yerleşke meta'dan, token erisim.enc'ten güncellenir. İnternet yoksa saklı oturumla devam edilir.
 * Dönüş: {tur:"hazir", oturum, cevrimdisi} | {tur:"giris", mesaj}
 */
export async function baslangicKontrolu() {
  let o = oturumOku();
  if (!o || !yapilandirildi()) return { tur: "giris", mesaj: null };
  let k;
  try {
    k = K.b64Coz(o.k);
  } catch (e) {
    tamCikis();
    return { tur: "giris", mesaj: null };
  }
  try {
    const repo = o.ayarRepo || varsayilanAyarRepo();
    const kj = await tazeOku(repo, "kullanicilar.json", o.token);
    let dosya = null;
    try {
      dosya = kj ? JSON.parse(kj) : null;
      if (dosya && !Array.isArray(dosya.kullanicilar)) dosya = null;
    } catch (e) {
      dosya = null;
    }
    if (dosya) {
      const kayit = K.kaydiBul(dosya, o.h);
      if (!kayit) {
        tamCikis();
        return { tur: "giris", mesaj: "Kullanıcı kaydınız kaldırıldı; oturum kapatıldı." };
      }
      if (kayit.gecici) {
        tamCikis();
        return { tur: "giris", mesaj: "Şifreniz sıfırlandı. Kullanıcı adınız ve yöneticinizin verdiği geçici şifreyle giriş yapıp yeni şifre belirleyin." };
      }
      let meta;
      try {
        meta = await K.metaCoz(kayit, k);
      } catch (e) {
        tamCikis();
        return { tur: "giris", mesaj: "Erişim anahtarları yenilendi. Lütfen yeniden giriş yapın." };
      }
      if (meta) {
        const my = yerleskeNormal(meta.yerleske);
        if (meta.rol !== o.rol || meta.ad !== o.ad || my !== o.metaYerleske) {
          o = { ...o, rol: meta.rol, ad: meta.ad, metaYerleske: my };
          oturumYaz(o);
        }
      }
    }
    const ej = await tazeOku(repo, "erisim.enc", o.token);
    if (ej) {
      let erisim;
      try {
        erisim = await K.erisimCoz(JSON.parse(ej), k);
      } catch (e) {
        tamCikis();
        return { tur: "giris", mesaj: "Erişim anahtarları yenilendi. Lütfen yeniden giriş yapın." };
      }
      const yeniAyar = (erisim.ayar_repo && erisim.ayar_repo.trim()) || repo;
      if (erisim.token !== o.token || erisim.veri_repo !== o.veriRepo || yeniAyar !== o.ayarRepo) {
        o = { ...o, token: erisim.token, veriRepo: erisim.veri_repo, ayarRepo: yeniAyar };
        oturumYaz(o);
      }
    }
    return { tur: "hazir", oturum: o, cevrimdisi: false };
  } catch (e) {
    if (e instanceof G.AgHatasi || e instanceof G.HttpHatasi) return { tur: "hazir", oturum: o, cevrimdisi: true };
    throw e;
  }
}
