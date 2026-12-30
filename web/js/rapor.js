// FM Mesai web: rapor hesabı ve CSV (YillikRaporHesabi.kt + FmKurallari.csvOlustur'un karşılığı; TASARIM §6, §9.3). DOM'a bağımlı değil.
import { sicilNormal, yerleskeNormal, tarihTr } from "./kurallar.js";

export const ORTALAMADA_ESIK_DK = 30;
const trSiralama = new Intl.Collator("tr", { sensitivity: "accent" });

// ---------------------------------------------------------------- aylık özet (personel bazında)
/** silinmemiş kayıtlar → sicile göre özet; ada göre Türkçe sıralı. */
export function personelOzetleri(kayitlar) {
  const gruplar = new Map();
  for (const k of kayitlar.filter((x) => !x.silindi)) {
    const s = sicilNormal(k.sicil);
    if (!gruplar.has(s)) gruplar.set(s, []);
    gruplar.get(s).push(k);
  }
  const ozetler = [...gruplar].map(([sicil, liste]) => {
    const sirali = [...liste].sort((a, b) => a.tarih.localeCompare(b.tarih) || a.baslangic.localeCompare(b.baslangic));
    const son = sirali[sirali.length - 1];
    return { sicil, ad: son.ad, yerleske: son.yerleske, toplamDk: liste.reduce((t, k) => t + k.sure_dk, 0), adet: liste.length, kayitlar: sirali };
  });
  return ozetler.sort((a, b) => trSiralama.compare(a.ad, b.ad) || a.sicil.localeCompare(b.sicil));
}

// ---------------------------------------------------------------- yıllık hesap (TASARIM §9.3)
const yilOf = (t) => (/^\d{4}-\d{2}-\d{2}/.test(t) ? Number(t.slice(0, 4)) : null);
const ayOf = (t) => (/^\d{4}-\d{2}-\d{2}/.test(t) ? Number(t.slice(5, 7)) : null);

/**
 * Yönetici yıllık raporu (TASARIM §9.3 + §11.5). silindi=true hariç; süre sure_dk; yıl = tarih yılı; aynı id bir kez.
 * Kapsam: seçili yerleşkenin aktif personeli (kişinin yıldaki TÜM kayıtları, 0 FM dahil) + o yıl seçili yerleşkede FM kaydı olan
 * diğer siciller ("listede yok"). yerleske null = Tümü.
 * Ortalama (§11.5): yalnız DÜZENLİ kişilerin toplam süre ortalaması; düzenli = aktif listedeki ve adet >= 2N ve aktifAy >= N/2.
 * "Listede yok" kişi satır olarak görünür ama ortalamaya girmez. Düzenli yoksa ortalamaDk null. Düzenli olmayanda fark null.
 * bugun: "YYYY-MM-DD" (N için). siralama: "SAAT" | "ADET"; artan true = küçükten büyüğe; eşitlikte ad (Türkçe), sonra sicil.
 */
export function yillikHesapla(kayitlar, personel, yil, yerleske, siralama = "SAAT", artan = true, bugun = yerelBugun()) {
  const y = yerleskeNormal(yerleske);
  const n = donemAySayisi(yil, bugun);
  const aktifler = new Map();
  for (const p of personel) {
    if (p.aktif !== false && (y === null || yerleskeNormal(p.yerleske) === y)) aktifler.set(sicilNormal(p.sicil), p);
  }
  const tekil = new Map();
  for (const k of kayitlar) {
    if (k.silindi || yilOf(k.tarih) !== yil) continue;
    const sc = sicilNormal(k.sicil);
    // Listedeki kişinin tüm kayıtları sayılır (amir raporuyla aynı sonuç); listede olmayanın yalnız seçili yerleşkedeki kayıtları.
    if (aktifler.has(sc) || y === null || yerleskeNormal(k.yerleske) === y) tekil.set(k.id, k);
  }
  const gruplar = new Map();
  for (const k of tekil.values()) {
    const s = sicilNormal(k.sicil);
    if (!gruplar.has(s)) gruplar.set(s, []);
    gruplar.get(s).push(k);
  }
  const siciller = [...new Set([...aktifler.keys(), ...gruplar.keys()])].filter((s) => s !== "");
  const ham = siciller.map((sicil) => {
    const liste = gruplar.get(sicil) || [];
    const p = aktifler.get(sicil);
    const son = liste.reduce((m, k) => (!m || k.tarih + k.baslangic > m.tarih + m.baslangic ? k : m), null);
    const aylik = new Array(12).fill(0), aylikAdet = new Array(12).fill(0);
    for (const k of liste) { const a = ayOf(k.tarih); if (a) { aylik[a - 1] += k.sure_dk; aylikAdet[a - 1]++; } }
    const aktifAy = aylikAdet.filter((x) => x > 0).length;
    return {
      sicil, ad: p?.ad ?? son?.ad ?? sicil, yerleske: yerleskeNormal(p?.yerleske) ?? yerleskeNormal(son?.yerleske) ?? "",
      listedeVar: !!p, toplamDk: liste.reduce((t, k) => t + k.sure_dk, 0), adet: liste.length, sonFm: son?.tarih ?? null, aylikDk: aylik, aylikAdet, aktifAy,
      duzenli: !!p && duzenliMi(liste.length, aktifAy, n), ortalamayaFarkDk: null,
    };
  });
  const duzenliler = ham.filter((s) => s.duzenli);
  const ortalamaDk = duzenliler.length ? duzenliler.reduce((t, s) => t + s.toplamDk, 0) / duzenliler.length : null;
  const satirlar = ham.map((s) => ({ ...s, ortalamayaFarkDk: s.duzenli ? Math.round(s.toplamDk - ortalamaDk) : null }));
  amirSirala(satirlar, siralama, artan);
  return {
    yil, yerleske: y, donemAySayisi: n, personelSayisi: satirlar.length, fmAdedi: satirlar.reduce((t, s) => t + s.adet, 0),
    toplamDk: satirlar.reduce((t, s) => t + s.toplamDk, 0), duzenliSayisi: duzenliler.length, ortalamaDk, satirlar,
  };
}

/** Yerel takvim günü "YYYY-MM-DD". */
function yerelBugun() {
  const d = new Date(), p = (x) => String(x).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

export function farkTuru(s) {
  if (Math.abs(s.ortalamayaFarkDk) <= ORTALAMADA_ESIK_DK) return "ORTALAMADA";
  return s.ortalamayaFarkDk < 0 ? "ALTINDA" : "USTUNDE";
}

/** Saat, 1 ondalık, virgüllü: 750 dk → "12,5". */
export function saatKisa(dk) {
  const onda = Math.round(dk / 6);
  return `${Math.trunc(onda / 10)},${Math.abs(onda % 10)}`;
}

/** Tam saate yuvarlanmış (aylık grafik etiketi). */
export const saatTam = (dk) => String(Math.round(dk / 60));

export function farkMetni(s) {
  const t = farkTuru(s);
  if (t === "ORTALAMADA") return "ortalamada";
  return t === "ALTINDA" ? `ortalamanın ${saatKisa(-s.ortalamayaFarkDk)} sa altında` : `ortalamanın ${saatKisa(s.ortalamayaFarkDk)} sa üstünde`;
}

/** 1'i, 2'si, 3'ü, 6'sı, 9'u, 10'u, 12'si ... ("12 ayın 5'i"). */
export function sayiEki(n) {
  const son = n % 10;
  let ek;
  if (n === 0) ek = "ı";
  else if (son === 0) ek = { 1: "u", 3: "u", 2: "si", 5: "si", 7: "i", 8: "i", 4: "ı", 6: "ı", 9: "ı" }[Math.floor(n / 10) % 10] ?? "ü";
  else if (son === 1 || son === 5 || son === 8) ek = "i";
  else if (son === 2 || son === 7) ek = "si";
  else if (son === 3 || son === 4) ek = "ü";
  else if (son === 6) ek = "sı";
  else ek = "u";
  return `${n}'${ek}`;
}

// ---------------------------------------------------------------- vardiya amiri raporu (TASARIM §11) — salt okunur, yalnız kendi hattı
// Eşikler adlandırılmış sabittir (§11.3).
export const DUZENLI_AYLIK_ADET = 2;
export const DUZENLI_AY_ORANI = 0.5;

/**
 * §11.3 N: dönemdeki ay sayısı. Geçmiş yıl 12; içinde bulunulan yıl = tamamlanmış ay sayısı (Ocak → 0 → en az 1, Aralık → 11);
 * gelecek yıl en az 1. bugun: "YYYY-MM-DD".
 */
export function donemAySayisi(yil, bugun) {
  const by = Number(bugun.slice(0, 4)), bm = Number(bugun.slice(5, 7));
  if (yil < by) return 12;
  if (yil > by) return 1;
  return Math.max(1, bm - 1);
}

/** §11.3: adet >= 2·N ve aktifAy·2 >= N. */
export const duzenliMi = (adet, aktifAy, n) => adet >= DUZENLI_AYLIK_ADET * n && aktifAy >= n * DUZENLI_AY_ORANI;

/** Yerinde sıralar: Saat/Adet, artan = küçükten büyüğe; eşitlikte ad (Türkçe), sonra sicil. */
export function amirSirala(satirlar, siralama = "SAAT", artan = true) {
  const anahtar = siralama === "SAAT" ? (x) => x.toplamDk : (x) => x.adet;
  return satirlar.sort((a, b) => (artan ? anahtar(a) - anahtar(b) : anahtar(b) - anahtar(a)) || trSiralama.compare(a.ad, b.ad) || a.sicil.localeCompare(b.sicil));
}

/**
 * Amir raporu hesabı. hat ZORUNLU (oturumdan gelir; boşsa hata): kapsam o hattın aktif personelidir, başka hat hiç görünmez.
 * Kişinin silinmemiş kayıtları sayılır (aynı id bir kez). ay verilirse (YYYY-MM) aylık (N=1), yoksa yıllık.
 * Ortalama = yalnız düzenli kişilerin toplam süre ortalaması (dk); düzenli yoksa null. Düzenli olmayanda fark yoktur (null).
 * Dönüş satırlarında kayıt dökümü YOKTUR; yalnız toplamlar ve ay dağılımı.
 */
export function amirHesapla({ kayitlar, personel, hat, yil, ay = null, bugun, siralama = "SAAT", artan = true }) {
  const h = yerleskeNormal(hat);
  if (!h) throw new Error("Amir raporu için hat zorunludur.");
  const n = ay ? 1 : donemAySayisi(yil, bugun);
  const kisiler = new Map();
  for (const p of personel) if (p.aktif !== false && yerleskeNormal(p.yerleske) === h) kisiler.set(sicilNormal(p.sicil), p);
  const tekil = new Map();
  for (const k of kayitlar) {
    if (k.silindi) continue;
    const donemde = ay ? String(k.tarih).slice(0, 7) === ay : yilOf(k.tarih) === yil;
    if (donemde && kisiler.has(sicilNormal(k.sicil))) tekil.set(k.id, k);
  }
  const gruplar = new Map();
  for (const k of tekil.values()) {
    const sc = sicilNormal(k.sicil);
    if (!gruplar.has(sc)) gruplar.set(sc, []);
    gruplar.get(sc).push(k);
  }
  const ham = [...kisiler].filter(([sc]) => sc !== "").map(([sicil, p]) => {
    const liste = gruplar.get(sicil) || [];
    const son = liste.reduce((m, k) => (!m || k.tarih + k.baslangic > m.tarih + m.baslangic ? k : m), null);
    const aylikDk = new Array(12).fill(0), aylikAdet = new Array(12).fill(0);
    for (const k of liste) { const a = ayOf(k.tarih); if (a) { aylikDk[a - 1] += k.sure_dk; aylikAdet[a - 1]++; } }
    const aktifAy = aylikAdet.filter((x) => x > 0).length;
    return {
      sicil, ad: p.ad, yerleske: h, adet: liste.length, toplamDk: liste.reduce((t, k) => t + k.sure_dk, 0), sonFm: son?.tarih ?? null,
      aylikDk, aylikAdet, aktifAy, duzenli: duzenliMi(liste.length, aktifAy, n), ortalamayaFarkDk: null,
    };
  });
  const duzenliler = ham.filter((x) => x.duzenli);
  const ortalamaDk = duzenliler.length ? duzenliler.reduce((t, x) => t + x.toplamDk, 0) / duzenliler.length : null;
  const satirlar = ham.map((x) => ({ ...x, ortalamayaFarkDk: x.duzenli ? Math.round(x.toplamDk - ortalamaDk) : null }));
  amirSirala(satirlar, siralama, artan);
  return {
    yil, ay, yerleske: h, donemAySayisi: n, personelSayisi: satirlar.length, fmAdedi: satirlar.reduce((t, x) => t + x.adet, 0),
    toplamDk: satirlar.reduce((t, x) => t + x.toplamDk, 0), duzenliSayisi: duzenliler.length, ortalamaDk, satirlar,
  };
}

/** Düzenli satırda "ortalamanın X sa altında/üstünde" ya da "ortalamada"; düzenli değilse null (fark yazılmaz). */
export function amirFarkMetni(s) {
  return s.duzenli ? farkMetni({ ortalamayaFarkDk: s.ortalamayaFarkDk }) : null;
}
export const amirFarkTuru = (s) => (s.duzenli ? farkTuru({ ortalamayaFarkDk: s.ortalamayaFarkDk }) : null);
export const DUZENLI_DEGIL_ETIKETI = "Düzenli gelmiyor, ortalamaya dahil değil";

// ---------------------------------------------------------------- CSV (UTF-8 BOM, ';', \r\n, Türkçe Excel)
const csvAlan = (s) => (/[;"\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s);
const ondalik = (dk) => (dk / 60).toFixed(2).replace(".", ",");
const tekSatir = (s) => String(s).split(/\s+/).filter(Boolean).join(" ");
const BOM = "﻿";

export const AYLIK_CSV_BASLIKLAR = ["Kayit_ID", "Yerleske", "Sicil_No", "Ad_Soyad", "Tarih", "FM_Baslangic", "FM_Bitis", "Ertesi_Gun", "Sure_Saat", "FM_Telafi_Turu", "Aciklama", "Giren_Kullanici", "Giren_Ad", "Giris_Zamani", "Durum"];
export const YILLIK_CSV_BASLIKLAR = ["Sicil", "Ad_Soyad", "Yerleske", "FM_Adedi", "Toplam_Saat", "Son_FM", "Ortalamaya_Fark_Saat"];

export const aylikCsvAdi = (ay, bugun) => `FM-APP_${ay}_${bugun}.csv`;
export const yillikCsvAdi = (yil, yerleske, bugun) => `FM-APP-YILLIK_${yil}_${yerleske ?? "TUMU"}_${bugun}.csv`;

/** "2026-12-11T20:15:03+03:00" → "11.12.2026 20:15" (kaydedilen ofsetin yerel saati). */
function csvZamani(z) {
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(z || "");
  return m ? `${m[3]}.${m[2]}.${m[1]} ${m[4]}:${m[5]}` : z || "";
}

/** §6 biçimi. Silinmişler varsayılan dışarıda. Sıralama: Tarih, Sicil_No (sayısal), FM_Baslangic. */
export function aylikCsv(kayitlar, silinenlerDahil = false) {
  const sayi = (k) => { const n = Number(sicilNormal(k.sicil)); return Number.isFinite(n) && /^\d+$/.test(sicilNormal(k.sicil)) ? n : Number.MAX_SAFE_INTEGER; };
  const secili = kayitlar.filter((k) => silinenlerDahil || !k.silindi)
    .sort((a, b) => a.tarih.localeCompare(b.tarih) || sayi(a) - sayi(b) || sicilNormal(a.sicil).localeCompare(sicilNormal(b.sicil)) || a.baslangic.localeCompare(b.baslangic));
  const satirlar = secili.map((k) => [
    k.id, k.yerleske, sicilNormal(k.sicil), k.ad, tarihTr(k.tarih), k.baslangic, k.bitis, k.ertesi_gun ? "E" : "H", ondalik(k.sure_dk),
    k.telafi_turu, tekSatir(k.aciklama), k.giren, k.giren_ad, csvZamani(k.giris_zamani), k.silindi ? "SILINDI" : "AKTIF",
  ].map((x) => csvAlan(String(x))).join(";"));
  return BOM + [AYLIK_CSV_BASLIKLAR.join(";"), ...satirlar].join("\r\n") + "\r\n";
}

/** Satırlar ekrandaki sırayla. Düzenli olmayanda Ortalamaya_Fark_Saat boş (§11.5). */
export function yillikCsv(ozet) {
  const satirlar = ozet.satirlar.map((s) => [
    s.sicil, s.ad, s.yerleske, String(s.adet), ondalik(s.toplamDk), s.sonFm ? tarihTr(s.sonFm) : "", s.ortalamayaFarkDk === null ? "" : ondalik(s.ortalamayaFarkDk),
  ].map(csvAlan).join(";"));
  return BOM + [YILLIK_CSV_BASLIKLAR.join(";"), ...satirlar].join("\r\n") + "\r\n";
}
