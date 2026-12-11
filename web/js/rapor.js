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
 * silindi=true hariç; süre sure_dk; kaydın yerleşkesi kayit.yerleske; yıl = tarih yılı.
 * Kapsam: seçili yerleşkenin aktif personeli + o yıl FM kaydı olan diğer siciller ("listede yok").
 * Ortalama = listedeki kişilerin (0'lar dahil) toplam süre ortalaması. yerleske null = Tümü.
 * siralama: "SAAT" | "ADET"; artan true = küçükten büyüğe; eşitlikte ad (Türkçe), sonra sicil.
 */
export function yillikHesapla(kayitlar, personel, yil, yerleske, siralama = "SAAT", artan = true) {
  const y = yerleskeNormal(yerleske);
  const tekil = new Map();
  for (const k of kayitlar) {
    if (!k.silindi && yilOf(k.tarih) === yil && (y === null || yerleskeNormal(k.yerleske) === y)) tekil.set(k.id, k);
  }
  const aktifler = new Map();
  for (const p of personel) {
    if (p.aktif !== false && (y === null || yerleskeNormal(p.yerleske) === y)) aktifler.set(sicilNormal(p.sicil), p);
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
    const aylik = new Array(12).fill(0);
    for (const k of liste) { const a = ayOf(k.tarih); if (a) aylik[a - 1] += k.sure_dk; }
    return {
      sicil, ad: p?.ad ?? son?.ad ?? sicil, yerleske: yerleskeNormal(p?.yerleske) ?? yerleskeNormal(son?.yerleske) ?? "",
      listedeVar: !!p, toplamDk: liste.reduce((t, k) => t + k.sure_dk, 0), adet: liste.length, sonFm: son?.tarih ?? null, aylikDk: aylik, ortalamayaFarkDk: 0,
    };
  });
  const toplam = ham.reduce((t, s) => t + s.toplamDk, 0);
  const ortalama = ham.length ? toplam / ham.length : 0;
  const satirlar = ham.map((s) => ({ ...s, ortalamayaFarkDk: Math.round(s.toplamDk - ortalama) }));
  const anahtar = siralama === "SAAT" ? (s) => s.toplamDk : (s) => s.adet;
  satirlar.sort((a, b) => (artan ? anahtar(a) - anahtar(b) : anahtar(b) - anahtar(a)) || trSiralama.compare(a.ad, b.ad) || a.sicil.localeCompare(b.sicil));
  return { yil, yerleske: y, personelSayisi: satirlar.length, fmAdedi: satirlar.reduce((t, s) => t + s.adet, 0), toplamDk: toplam, ortalamaDk: ortalama, satirlar };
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

/** Satırlar ekrandaki sırayla. */
export function yillikCsv(ozet) {
  const satirlar = ozet.satirlar.map((s) => [
    s.sicil, s.ad, s.yerleske, String(s.adet), ondalik(s.toplamDk), s.sonFm ? tarihTr(s.sonFm) : "", ondalik(s.ortalamayaFarkDk),
  ].map(csvAlan).join(";"));
  return BOM + [YILLIK_CSV_BASLIKLAR.join(";"), ...satirlar].join("\r\n") + "\r\n";
}
