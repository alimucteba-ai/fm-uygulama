// FM Mesai web: kripto (TASARIM §3.1-3.2). Android (FmKripto.kt) ve Python (fm_ortak.py) ile bit bit aynı:
//  - kalıcı anahtar: PBKDF2-HMAC-SHA256(şifre UTF-8, salt, iter, 32 bayt)
//  - geçici anahtar: aynı PBKDF2, parola = "fm-gecici:" + BIBER + ":" + şifre.trim()
//  - AES-256-GCM, 12 bayt IV, 128 bit etiket, AAD yok; ct = şifreli metin ‖ etiket
//  - Base64: standart, dolgulu, satır sonu yok
//  - kullanıcı karması: hex(sha256("fm:" + ad.trim().toLowerCase()))
// Yalnızca WebCrypto kullanır; DOM'a bağımlı değildir (tarayıcıda ve test sayfasında çalışır).

export const ITERASYON = 210000;
export const GECICI_GUN = 7;

const TE = new TextEncoder();
const TD = new TextDecoder("utf-8", { fatal: true });

export class KriptoHatasi extends Error {
  constructor(mesaj, tur = "HATALI_SIFRE") {
    super(mesaj);
    this.tur = tur; // HATALI_SIFRE | SURESI_DOLDU | BIBER_YOK | ERISIM | LISTE | ANAHTAR
  }
}

// ---------------------------------------------------------------- Base64 / hex
export function b64(bayt) {
  let s = "";
  for (let i = 0; i < bayt.length; i += 0x8000) s += String.fromCharCode(...bayt.subarray(i, i + 0x8000));
  return btoa(s);
}

export function b64Coz(metin) {
  const s = atob(String(metin).replace(/\s+/g, ""));
  const bayt = new Uint8Array(s.length);
  for (let i = 0; i < s.length; i++) bayt[i] = s.charCodeAt(i);
  return bayt;
}

export function hex(bayt) {
  return Array.from(bayt, (b) => b.toString(16).padStart(2, "0")).join("");
}

export function hexBayt(h) {
  const o = new Uint8Array(h.length / 2);
  for (let i = 0; i < o.length; i++) o[i] = parseInt(h.substr(i * 2, 2), 16);
  return o;
}

export function rastgeleBayt(n) {
  return crypto.getRandomValues(new Uint8Array(n));
}

export async function sha256(bayt) {
  return new Uint8Array(await crypto.subtle.digest("SHA-256", bayt));
}

// ---------------------------------------------------------------- kullanıcı adı
export function kullaniciAdiNormal(ad) {
  return String(ad ?? "").trim().toLowerCase();
}

export function kullaniciAdiGecerli(ad) {
  const n = kullaniciAdiNormal(ad);
  return n.length > 0 && /^[a-z0-9._]+$/.test(n);
}

export async function kullaniciHash(ad) {
  return hex(await sha256(TE.encode("fm:" + kullaniciAdiNormal(ad))));
}

// ---------------------------------------------------------------- anahtar türetme
export async function pbkdf2Sha256(sifreBayt, salt, iterasyon) {
  if (!(iterasyon > 0)) throw new Error("iterasyon > 0 olmalı");
  if (!sifreBayt.length) throw new Error("Şifre boş olamaz");
  const anahtar = await crypto.subtle.importKey("raw", sifreBayt, "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: iterasyon }, anahtar, 256);
  return new Uint8Array(bits);
}

export function sifredenAnahtar(sifre, salt, iterasyon) {
  return pbkdf2Sha256(TE.encode(sifre), salt, iterasyon);
}

export function geciciAnahtar(biber, geciciSifre, salt, iterasyon) {
  if (!biber || !String(biber).trim()) {
    throw new KriptoHatasi("Uygulama geçici şifre için yapılandırılmamış.", "BIBER_YOK");
  }
  const sifre = String(geciciSifre).trim();
  if (!sifre) throw new KriptoHatasi("Kullanıcı adı veya şifre hatalı");
  return pbkdf2Sha256(TE.encode("fm-gecici:" + biber + ":" + sifre), salt, iterasyon);
}

// ---------------------------------------------------------------- AES-GCM
async function aesAnahtari(anahtar, kullanim) {
  return crypto.subtle.importKey("raw", anahtar, "AES-GCM", false, [kullanim]);
}

export async function aesGcmCoz(anahtar, iv, ct) {
  const k = await aesAnahtari(anahtar, "decrypt");
  return new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv, tagLength: 128 }, k, ct));
}

export async function aesGcmSifrele(anahtar, iv, duz) {
  const k = await aesAnahtari(anahtar, "encrypt");
  return new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv, tagLength: 128 }, k, duz));
}

/** Rastgele IV ile şifreler; {iv, ct} Base64. */
export async function sifrele(anahtar, duzMetin) {
  const iv = rastgeleBayt(12);
  return { iv: b64(iv), ct: b64(await aesGcmSifrele(anahtar, iv, TE.encode(duzMetin))) };
}

async function jsonCoz(anahtar, ivB64, ctB64) {
  const duz = await aesGcmCoz(anahtar, b64Coz(ivB64), b64Coz(ctB64));
  return JSON.parse(TD.decode(duz));
}

// ---------------------------------------------------------------- zaman
export function zamanMetni(d = new Date()) {
  const p = (n) => String(n).padStart(2, "0");
  const ofs = -d.getTimezoneOffset();
  const isaret = ofs >= 0 ? "+" : "-";
  const a = Math.abs(ofs);
  return (
    `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}` +
    `${isaret}${p(Math.floor(a / 60))}:${p(a % 60)}`
  );
}

// ---------------------------------------------------------------- kayıt bulma / süre
export function kaydiBul(dosya, hash) {
  return (dosya.kullanicilar || []).find((k) => String(k.h).toLowerCase() === hash.toLowerCase()) || null;
}

export function suresiDoldu(kayit, simdi) {
  if (!kayit.gecici) return false;
  const son = kayit.son_gecerlilik;
  if (!son) return false;
  const t = Date.parse(son);
  if (Number.isNaN(t)) return true;
  return simdi.getTime() > t;
}

/**
 * Kullanıcı kaydını şifreyle çözer. Geçici kayıtta anahtar şifre + biberden türetilir; kayıt çözülebiliyorsa şifre doğrudur.
 * Hata: KriptoHatasi (HATALI_SIFRE / SURESI_DOLDU / BIBER_YOK). Dönüş: {kullanici, K (b64), ad?, rol?}
 */
export async function kullaniciCoz(kayit, sifre, biber, simdi) {
  let anahtar;
  try {
    const salt = b64Coz(kayit.salt);
    const iter = kayit.iter || ITERASYON;
    anahtar = kayit.gecici ? await geciciAnahtar(biber, sifre, salt, iter) : await sifredenAnahtar(sifre, salt, iter);
  } catch (e) {
    if (e instanceof KriptoHatasi) throw e;
    throw new KriptoHatasi("Kullanıcı adı veya şifre hatalı");
  }
  let bilgi;
  try {
    bilgi = await jsonCoz(anahtar, kayit.iv, kayit.ct);
    if (typeof bilgi.K !== "string") throw new Error("K yok");
  } catch (e) {
    throw new KriptoHatasi("Kullanıcı adı veya şifre hatalı");
  }
  if (suresiDoldu(kayit, simdi)) {
    throw new KriptoHatasi("Geçici şifrenin süresi doldu, yöneticinize şifre sıfırlatın.", "SURESI_DOLDU");
  }
  return bilgi;
}

/** meta'yı K ile çözer; meta yoksa null; K uyuşmazsa KriptoHatasi(ANAHTAR). */
export async function metaCoz(kayit, k) {
  if (!kayit.meta_iv || !kayit.meta) return null;
  try {
    return await jsonCoz(k, kayit.meta_iv, kayit.meta);
  } catch (e) {
    throw new KriptoHatasi("Kullanıcı bilgisi çözülemedi (anahtar değişmiş)", "ANAHTAR");
  }
}

/** erisim.enc içeriğini K ile çözer. */
export async function erisimCoz(dosya, k) {
  try {
    const e = await jsonCoz(k, dosya.iv, dosya.ct);
    if (!e.token || !e.veri_repo) throw new Error("eksik");
    return e;
  } catch (e) {
    throw new KriptoHatasi("Erişim dosyası çözülemedi", "ERISIM");
  }
}

function ctIcerigi(kullanici, k) {
  return JSON.stringify({ kullanici: kullaniciAdiNormal(kullanici), K: b64(k) });
}

/** Kalıcı şifreli kayıt (yeni şifre belirleme / şifre değiştirme). meta korunur. */
export async function kaliciKayit(eski, kullanici, k, yeniSifre, simdi = new Date(), iterasyon = ITERASYON) {
  const salt = rastgeleBayt(16);
  const anahtar = await sifredenAnahtar(yeniSifre, salt, iterasyon);
  const { iv, ct } = await sifrele(anahtar, ctIcerigi(kullanici, k));
  return {
    ...eski,
    h: await kullaniciHash(kullanici),
    salt: b64(salt),
    iter: iterasyon,
    iv,
    ct,
    gecici: false,
    son_gecerlilik: null,
    guncelleme: zamanMetni(simdi),
  };
}

/**
 * Giriş akışı (TASARIM §3.3 adım 2-4); ağdan bağımsız. Hata: KriptoHatasi.
 * Dönüş: {kayit, kullanici, ad, rol, anahtar(Uint8Array), erisim, gecici, yerleske}
 */
export async function girisCoz(kullanicilarJson, erisimJson, kullaniciAdi, sifre, biber, simdi = new Date()) {
  let dosya;
  try {
    dosya = JSON.parse(kullanicilarJson);
    if (!dosya || !Array.isArray(dosya.kullanicilar)) throw new Error("biçim");
  } catch (e) {
    throw new KriptoHatasi("Kullanıcı listesi okunamadı", "LISTE");
  }
  const kayit = kaydiBul(dosya, await kullaniciHash(kullaniciAdi));
  if (!kayit) throw new KriptoHatasi("Kullanıcı adı veya şifre hatalı");
  const bilgi = await kullaniciCoz(kayit, sifre, biber, simdi);
  let k;
  try {
    k = b64Coz(bilgi.K);
  } catch (e) {
    throw new KriptoHatasi("Kullanıcı anahtarı bozuk", "ANAHTAR");
  }
  const meta = await metaCoz(kayit, k);
  let erisimDosyasi;
  try {
    erisimDosyasi = JSON.parse(erisimJson);
  } catch (e) {
    throw new KriptoHatasi("Erişim dosyası okunamadı", "ERISIM");
  }
  const erisim = await erisimCoz(erisimDosyasi, k);
  const kullanici = kullaniciAdiNormal(bilgi.kullanici || kullaniciAdi);
  const yerleske = meta && meta.yerleske && String(meta.yerleske).trim() ? meta.yerleske : null;
  return {
    kayit,
    kullanici,
    ad: (meta && meta.ad) || bilgi.ad || kullanici,
    rol: (meta && meta.rol) || bilgi.rol || "personel",
    anahtar: k,
    erisim,
    gecici: !!kayit.gecici,
    yerleske,
  };
}
