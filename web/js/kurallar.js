// FM Mesai web: iş kuralları (FmKurallari.kt, YerleskeKurallari.kt, AyarKurallari.kt'nin karşılığı). DOM'a bağımlı değil.
import { kullaniciAdiNormal } from "./kripto.js";

export const AZAMI_DK = 16 * 60;

// ---------------------------------------------------------------- saat ve süre
const p2 = (n) => String(n).padStart(2, "0");

export function saat(dk) {
  return `${p2(Math.floor(dk / 60))}:${p2(dk % 60)}`;
}

/** "HH:mm" → gün içi dakika. Geçersizse hata fırlatır. */
export function saatDk(s) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(String(s).trim());
  if (!m) throw new Error("Saat biçimi SS:DD olmalı: " + s);
  const h = +m[1], mi = +m[2];
  if (h > 23 || mi > 59) throw new Error("Geçersiz saat: " + s);
  return h * 60 + mi;
}

export const ertesiGun = (b, e) => saatDk(e) <= saatDk(b);

export function sureDk(b, e) {
  const x = saatDk(b), y = saatDk(e);
  return y <= x ? y + 1440 - x : y - x;
}

export function sureMetni(dk) {
  return dk % 60 === 0 ? `${dk / 60} sa` : `${Math.floor(dk / 60)} sa ${dk % 60} dk`;
}

/** Süre kuralı ihlali varsa Türkçe hata metni, yoksa null. */
export function sureHatasi(b, e) {
  if (saatDk(b) === saatDk(e)) return "Başlangıç ve bitiş saati aynı olamaz (süre 0 dk).";
  const s = sureDk(b, e);
  if (s <= 0) return "FM süresi 0 dakika olamaz.";
  if (s > AZAMI_DK) return `FM süresi 16 saati geçemez (girilen: ${sureMetni(s)}).`;
  return null;
}

/** Saat cinsinden, 2 ondalık, virgüllü. */
export const saatOndalik = (dk) => (dk / 60).toFixed(2).replace(".", ",");

// ---------------------------------------------------------------- tarih
export const ay = (tarih) => String(tarih).substring(0, 7);

export function bugun() {
  const d = new Date();
  return `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
}

/** "2026-12-11" → "11.12.2026" */
export function tarihTr(t) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(t));
  return m ? `${m[3]}.${m[2]}.${m[1]}` : String(t);
}

const AYLAR = ["Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"];
export function ayAdi(yyyyAy) {
  const [y, m] = yyyyAy.split("-").map(Number);
  return `${AYLAR[m - 1]} ${y}`;
}
export function ayKaydir(yyyyAy, n) {
  const [y, m] = yyyyAy.split("-").map(Number);
  const t = y * 12 + (m - 1) + n;
  return `${Math.floor(t / 12)}-${p2((t % 12) + 1)}`;
}

const gunSayisi = (t) => {
  const [y, m, d] = t.split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / 86400000);
};

export const kayitYolu = (ayKodu, kullanici) => `kayitlar/${ayKodu}/${kullanici}.json`;

// ---------------------------------------------------------------- sicil, arama
/** SAP PERNR ile aynı: baştaki sıfırlar atılır. */
export function sicilNormal(s) {
  const t = String(s ?? "").trim();
  if (!t || !/^\d+$/.test(t)) return t;
  return t.replace(/^0+/, "") || "0";
}

const ARAMA = { İ: "i", I: "i", ı: "i", i: "i", Ş: "s", ş: "s", Ğ: "g", ğ: "g", Ü: "u", ü: "u", Ö: "o", ö: "o", Ç: "c", ç: "c", Â: "a", â: "a", Î: "i", î: "i", Û: "u", û: "u" };
/** Türkçe karakterlere duyarsız arama için normalleştirme. */
export function aramaNormal(s) {
  let o = "";
  for (const c of String(s ?? "")) {
    if (c === "̇") continue;
    o += ARAMA[c] ?? c.toLowerCase();
  }
  return o.trim();
}

export function personelEslesir(p, sorgu) {
  const q = aramaNormal(sorgu);
  if (!q) return true;
  const ad = aramaNormal(p.ad);
  return q.split(/\s+/).filter(Boolean).every((x) => ad.includes(x) || String(p.sicil).includes(x) || sicilNormal(p.sicil).includes(x));
}

export const trSirala = (a, b) => String(a).localeCompare(String(b), "tr");

// ---------------------------------------------------------------- çakışma
function aralik(k) {
  try {
    const bas = gunSayisi(k.tarih) * 1440 + saatDk(k.baslangic);
    const sure = k.sure_dk > 0 ? k.sure_dk : sureDk(k.baslangic, k.bitis);
    return [bas, bas + sure]; // [bas, son)
  } catch (e) {
    return null;
  }
}

/** Aynı sicil için zaman aralığı kesişen (silinmemiş, farklı id'li) kayıtlar. */
export function cakisanlar(yeni, mevcut) {
  const a = aralik(yeni);
  if (!a) return [];
  const sicil = sicilNormal(yeni.sicil);
  return mevcut.filter((k) => {
    if (k.silindi || k.id === yeni.id || sicilNormal(k.sicil) !== sicil) return false;
    const b = aralik(k);
    return b && a[0] < b[1] && b[0] < a[1];
  });
}

// ---------------------------------------------------------------- kayıt dosyası
const KAYIT_ALANLARI = ["id", "yerleske", "sicil", "ad", "tarih", "baslangic", "bitis", "ertesi_gun", "sure_dk", "telafi_turu", "aciklama", "giren", "giren_ad", "giris_zamani", "guncelleme_zamani", "guncelleyen", "silindi"];

/** Alan sırası Android (Kayit.kt) ile aynı olacak biçimde kayıt nesnesi. */
export function kayitNesnesi(k) {
  const o = {};
  for (const a of KAYIT_ALANLARI) o[a] = k[a] ?? (a === "silindi" ? false : a === "ertesi_gun" ? false : a === "sure_dk" ? 0 : "");
  return o;
}

/** Kayıt dosyasındaki kayıtları okur; bozuk tek kayıtlar atlanır; aynı id'de sonuncusu geçerli. */
export function kayitlariOku(metin) {
  if (!metin || !String(metin).trim()) return [];
  let kok;
  try {
    kok = JSON.parse(metin);
  } catch (e) {
    return [];
  }
  if (!kok || !Array.isArray(kok.kayitlar)) return [];
  const harita = new Map();
  for (const k of kok.kayitlar) {
    if (k && typeof k.id === "string" && typeof k.tarih === "string" && typeof k.sicil !== "undefined") harita.set(k.id, kayitNesnesi(k));
  }
  return [...harita.values()];
}

/**
 * Kaydı dosya içeriğiyle `id` üzerinden birleştirir (409/422 sonrası yeniden oku-birleştir).
 * Uzak kopya daha yeni güncellenmişse uzak korunur (degisti=false). Bilinmeyen alanlar korunur.
 */
export function birlestir(mevcutJson, dosyaSahibi, kayit) {
  let kok = {};
  if (mevcutJson && mevcutJson.trim()) {
    try {
      const k = JSON.parse(mevcutJson);
      if (k && typeof k === "object" && !Array.isArray(k)) kok = k;
    } catch (e) {
      kok = {};
    }
  }
  const dizi = Array.isArray(kok.kayitlar) ? [...kok.kayitlar] : [];
  const yeni = kayitNesnesi(kayit);
  const sira = dizi.findIndex((x) => x && x.id === kayit.id);
  if (sira >= 0) {
    const eski = dizi[sira];
    const te = Date.parse(eski.guncelleme_zamani), ty = Date.parse(kayit.guncelleme_zamani);
    if (!Number.isNaN(te) && !Number.isNaN(ty) && te > ty) return { json: mevcutJson ?? "", degisti: false };
    const birlesik = { ...eski, ...yeni };
    if (JSON.stringify(birlesik) === JSON.stringify(eski)) return { json: mevcutJson ?? "", degisti: false };
    dizi[sira] = birlesik;
  } else {
    dizi.push(yeni);
  }
  const { surum, kullanici, kayitlar, ...digerleri } = kok;
  const yeniKok = { surum: typeof surum === "number" ? surum : 1, kullanici: dosyaSahibi, ...digerleri, kayitlar: dizi };
  return { json: JSON.stringify(yeniKok, null, 2) + "\n", degisti: true };
}

// ---------------------------------------------------------------- yerleşke yetkisi (TASARIM §9.2)
export const YERLESKELER = ["M2", "M7"];
export const YETKI_YOK = "Bu yerleşkeye FM girme yetkiniz yok";
export const TANIMSIZ_MESAJ = "Yerleşkeniz tanımlı değil. FM girmek için yöneticinize başvurun.";

export const yerleskeNormal = (y) => {
  const t = String(y ?? "").trim().toUpperCase();
  return t || null;
};

/** {yerleske, kaynak: "ATANMIS"|"LISTEDEN"|"TANIMSIZ"} */
export function kullaniciYerleskesi(metaYerleske, kullanici, personel) {
  const m = yerleskeNormal(metaYerleske);
  if (m) return { yerleske: m, kaynak: "ATANMIS" };
  const sicil = sicilNormal(kullanici);
  const adaylar = personel.filter((p) => sicilNormal(p.sicil) === sicil && yerleskeNormal(p.yerleske));
  const k = adaylar.find((p) => p.aktif !== false) || adaylar[0];
  return k ? { yerleske: yerleskeNormal(k.yerleske), kaynak: "LISTEDEN" } : { yerleske: null, kaynak: "TANIMSIZ" };
}

export function izinliYerleskeler(rol, kullaniciYerleskesi_) {
  if (rol === "yonetici") return [...YERLESKELER];
  const y = yerleskeNormal(kullaniciYerleskesi_);
  return y ? [y] : [];
}

export function yerleskeYetkiliMi(rol, kullaniciYerleskesi_, kayitYerleskesi) {
  if (rol === "yonetici") return true;
  const k = yerleskeNormal(kullaniciYerleskesi_);
  return !!k && k === yerleskeNormal(kayitYerleskesi);
}

// ---------------------------------------------------------------- şifre kuralı (§3.2)
/** En az 8 karakter, en az bir harf ve bir rakam, sicil (kullanıcı adı) içeremez. Hata metni ya da null. */
export function sifreKuraliHatasi(sifre, kullanici) {
  if ([...sifre].length < 8) return "Şifre en az 8 karakter olmalı.";
  if (!/\p{L}/u.test(sifre)) return "Şifrede en az bir harf olmalı.";
  if (!/\p{Nd}/u.test(sifre)) return "Şifrede en az bir rakam olmalı.";
  const ad = kullaniciAdiNormal(kullanici);
  if (ad && sifre.toLowerCase().includes(ad)) return "Şifre sicil numaranızı (kullanıcı adınızı) içeremez.";
  const sicil = sicilNormal(ad);
  if (sicil.length >= 3 && sifre.includes(sicil)) return "Şifre sicil numaranızı içeremez.";
  return null;
}

// ---------------------------------------------------------------- kullanicilar.json birleştirme (§3.5)
/**
 * Yalnızca `hash` kaydını değiştirir; diğer kayıtlar ve bilinmeyen alanlar korunur. yeni=null → silinir.
 * Dizi h'ye göre sıralanır, surum = 2.
 */
export function kullaniciDegistir(mevcutJson, hash, yeni) {
  let kok = {};
  if (mevcutJson && mevcutJson.trim()) {
    try {
      const k = JSON.parse(mevcutJson);
      if (k && typeof k === "object" && !Array.isArray(k)) kok = k;
    } catch (e) {
      kok = {};
    }
  }
  const dizi = Array.isArray(kok.kullanicilar) ? [...kok.kullanicilar] : [];
  const sira = dizi.findIndex((x) => String(x?.h).toLowerCase() === hash.toLowerCase());
  if (yeni === null) {
    if (sira >= 0) dizi.splice(sira, 1);
  } else if (sira >= 0) {
    dizi[sira] = { ...dizi[sira], ...yeni };
  } else {
    dizi.push(yeni);
  }
  dizi.sort((a, b) => String(a.h ?? "").localeCompare(String(b.h ?? "")));
  const { surum, kullanicilar, ...digerleri } = kok;
  return JSON.stringify({ surum: 2, ...digerleri, kullanicilar: dizi }, null, 2) + "\n";
}

// ---------------------------------------------------------------- telafi türleri (TelafiVarsayilan.kt)
export const TELAFI_SIK = ["ACİL DURUM NÖBETİ", "HAFTASONU BAKIM NÖBETİ", "ACİL TEKNİK BAKIM VE ONARIM", "GEÇİCİ/KESİN KABUL İŞLERİ", "PERSONEL EKSİKLİĞİ"];
export const TELAFI_TUM = [
  "8 MART DÜNYA KADINLAR GÜNÜ", "ACİL DURUM NÖBETİ", "ACİL TEKNİK BAKIM VE ONARIM", "ANAVERİ VE RAPORLAMA", "ANKARAY PROJESİ SİMULASYON",
  "AY SONU BORDRO VE PUANTAJ ÇAL.", "BİLGİ İŞL. GÜNCELLEME ÇALIŞ.", "BİLGİ SİS. BAK.KUR.VERS. GÜNC.", "BÜTÇE ÇALIŞMASI", "EĞİTİM VERİLMESİ",
  "GEÇİCİ/KESİN KABUL İŞLERİ", "HAFTASONU BAKIM NÖBETİ", "İKLİM KOŞULLU - KAR ÇALIŞMASI", "İŞE GİRİŞ VE ÇIKIŞ İŞLEMLERİ", "LOJİSTİK VE TAŞIMA İŞLERİ",
  "MALZEME NAKLİ", "MARKA VE MÜŞTERİ ETKİNLİK", "METRO SİMULASYON ÇALIŞMASI", "MÜLAKAT ORGANİZASYON", "PERSONEL EKSİKLİĞİ", "PROJE REVİZYON İŞLERİ",
  "PROJE TASARIM ÇALIŞMASI", "RAPOR KULLANDIRMA", "RAY TEMİZLİK BAKIM-ONARIM ÇAL.", "REFAKAT", "RESMİ TATİLDE ÇALIŞMASI", "SEFER UZAMASI - DİĞER NEDENLİ",
  "SEFER UZAMASI - İKLİM KOŞULLU", "SEFER UZAMASI - MAÇ NEDENİYLE", "SET PROJESİ ÇALIŞMASI", "STOK SAYIM ÇALIŞMALARI", "TEKNİK ÇİZİM", "TOPLANTI",
  "YAZILIM GELİŞTİRME ÇALIŞMALARI", "YEMEK ÜRETİM HİZMETİ", "YENİ EKİPMAN MONTAJI VE TESTİ", "YENİ HATLARA TEKNİK DESTEK", "YILLIK İZİN KULLANDIRMA", "YK İMZA ÇALIŞMASI",
];

/** Sık kullanılanlar üstte, kalanlar listedeki sırayla. */
export function telafiSiraliListe(t) {
  const sik = t.sik || [];
  return [...new Set([...sik, ...(t.tum || []).filter((x) => !sik.includes(x))])];
}
