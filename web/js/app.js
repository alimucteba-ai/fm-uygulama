// FM Mesai web — arayüz: giriş, yeni şifre, ana ekran, yerleşke yetkisi, FM girişi, Kayıtlarım, Raporlar, Kullanıcılar, Ayarlar.
// Görünüm: Yön B (fm-tasarim-v3). Tüm kullanıcı verisi textContent ile yazılır (innerHTML yalnız statik ikonlar için).
import { SURUM } from "../config.js";
import { IKONLAR, HAT_ROZETLERI } from "./ikonlar.js";
import * as O from "./oturum.js";
import * as D from "./depo.js";
import * as R from "./kurallar.js";
import * as RP from "./rapor.js";
import * as KU from "./kullanicilar.js";

const kok = document.getElementById("uygulama");
const durum = { oturum: null, cevrimdisi: false, telafi: null };

// ---------------------------------------------------------------- DOM yardımcıları
function h(etiket, oz, ...cocuklar) {
  const e = document.createElement(etiket);
  let deger;
  for (const [k, v] of Object.entries(oz || {})) {
    if (v == null || v === false) continue;
    if (k === "class") e.className = v;
    else if (k === "value") deger = v;
    else if (k.startsWith("on")) e.addEventListener(k.slice(2).toLowerCase(), v);
    else e.setAttribute(k, v === true ? "" : v);
  }
  for (const c of cocuklar.flat(Infinity)) {
    if (c == null || c === false) continue;
    e.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  if (deger !== undefined) e.value = deger;
  return e;
}

function ikon(ad, sinif = "") {
  const s = h("span", { class: "ik " + sinif, "aria-hidden": "true" });
  s.innerHTML = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${IKONLAR[ad] || ""}</svg>`;
  return s;
}

function hat(y, boyut = 36) {
  const svg = HAT_ROZETLERI[y];
  if (!svg) return h("span", { class: "cip" }, y);
  const s = h("span", { class: "hat", role: "img", "aria-label": y });
  s.style.width = s.style.height = boyut + "px";
  s.innerHTML = svg;
  return s;
}

const basHarf = (ad) => h("span", { class: "bas-harf", "aria-hidden": "true" }, [...String(ad).trim()][0] || "?");

function bant(tur, metin, ikonAd) {
  const ik = ikonAd || (tur === "hata" ? "hata" : tur === "uyari" ? "uyari" : tur === "basari" ? "onay" : "bilgi");
  return h("div", { class: "bant " + tur, role: tur === "hata" ? "alert" : null }, ikon(ik), h("div", null, metin));
}

function buton(metin, tur, onclick, ikonAd) {
  const b = h("button", { type: "button", class: "btn btn-" + tur, onclick }, ikonAd ? ikon(ikonAd, "ik-26") : null, metin);
  b.mesgul = (acik, yazi) => {
    b.disabled = acik;
    b.replaceChildren(...(acik ? [h("span", { class: "donen" }), yazi || "Bekleyin…"] : [ikonAd ? ikon(ikonAd, "ik-26") : null, metin].filter(Boolean)));
  };
  return b;
}

function alan(etiket, kontrol, ikonAd, id) {
  return h("div", { class: "alan" }, h("label", { for: id }, etiket), h("div", { class: "alan-kutu" }, ikonAd ? ikon(ikonAd) : null, kontrol));
}

function sifreAlani(etiket, id, otomatik) {
  const g = h("input", { id, type: "password", autocomplete: otomatik, autocapitalize: "off", autocorrect: "off", spellcheck: "false" });
  const goz = h("button", { type: "button", class: "goz", "aria-label": "Şifreyi göster" }, ikon("goz"));
  goz.addEventListener("click", () => {
    const gizli = g.type === "password";
    g.type = gizli ? "text" : "password";
    goz.replaceChildren(ikon(gizli ? "goz-kapali" : "goz"));
    goz.setAttribute("aria-label", gizli ? "Şifreyi gizle" : "Şifreyi göster");
  });
  const kutu = h("div", { class: "alan" }, h("label", { for: id }, etiket), h("div", { class: "alan-kutu" }, ikon("kilit"), g, goz));
  return { kutu, girdi: g };
}

function yukleniyor(metin = "Yükleniyor…") {
  return h("div", { class: "yukleniyor", role: "status" }, ikon("pantograf", "ik-48"), h("span", { class: "donen" }), metin);
}

function ustCubuk(baslik, geriGit, ...sag) {
  return h("header", { class: "ust" }, h("div", { class: "ust-ic" },
    geriGit ? h("button", { type: "button", class: "ust-btn", "aria-label": "Geri", onclick: geriGit }, ikon("geri")) : null,
    h("h1", null, baslik), ...sag));
}

function diyalog({ baslik, ikonAd = "uyari", metin, eylemler }) {
  const perde = h("div", { class: "perde", role: "dialog", "aria-modal": "true" });
  const kapat = () => perde.remove();
  const ic = h("div", { class: "dlg-ic" }, ...[].concat(metin).map((m) => (m instanceof Node ? m : h("p", null, m))));
  for (const e of eylemler) ic.append(buton(e.metin, e.tur, async () => { kapat(); await e.islem?.(); }, e.ikon));
  perde.append(h("div", { class: "dlg" }, h("div", { class: "dlg-ust" }, ikon(ikonAd, "ik-28"), h("h2", null, baslik)), ic));
  document.body.append(perde);
  perde.querySelector("button")?.focus();
}

// ---------------------------------------------------------------- gezinme
const yigin = [];
function ciz() {
  kok.replaceChildren(yigin[yigin.length - 1]());
  window.scrollTo(0, 0);
}
function git(render) { yigin.push(render); history.pushState({ n: yigin.length }, ""); ciz(); }
function degistir(render) { yigin[yigin.length - 1] = render; ciz(); }
function sifirla(render) { yigin.length = 0; yigin.push(render); history.replaceState({ n: 1 }, ""); ciz(); }
function geri() { if (yigin.length > 1) history.back(); else sifirla(ekranAna); }
window.addEventListener("popstate", () => { if (yigin.length > 1) { yigin.pop(); ciz(); } });

// ---------------------------------------------------------------- giriş
function ekranGiris(mesaj) {
  const ad = h("input", { id: "kadi", type: "text", inputmode: "text", autocomplete: "username", autocapitalize: "off", autocorrect: "off", spellcheck: "false" });
  const { kutu: sifreKutu, girdi: sifre } = sifreAlani("Şifre", "sifre", "current-password");
  const hataKutu = h("div");
  const btn = buton("Giriş yap", "ana", null, "ileri");
  const gonder = async () => {
    hataKutu.replaceChildren();
    btn.mesgul(true, "Doğrulanıyor…");
    try {
      const s = await O.giris(ad.value, sifre.value);
      sifre.value = "";
      if (s.tur === "sifre_belirle") sifirla(() => ekranYeniSifre(s.cozum));
      else { durum.oturum = s.oturum; durum.cevrimdisi = false; sifirla(ekranAna); }
    } catch (e) {
      hataKutu.replaceChildren(bant("hata", O.hataMetni(e, "Giriş")));
      btn.mesgul(false);
    }
  };
  const form = h("form", { class: "sayfa", novalidate: true, onsubmit: (e) => { e.preventDefault(); gonder(); } },
    mesaj ? bant("uyari", mesaj) : null,
    h("p", { class: "not" }, "Kullanıcı adınız sicil numaranızdır."),
    alan("Kullanıcı adı (sicil no)", ad, "kullanici", "kadi"),
    sifreKutu, hataKutu, btn,
    // Herkese aynı sabit not: kullanıcı adına bakılmaz, hesabın var olup olmadığı belli edilmez.
    bant("bilgi", "Personel girişi telefondaki uygulamadan, davetle yapılır."),
    h("p", { class: "not" }, "Bu cihazda şifre veya kişisel veri saklanmaz; sekmeyi kapatınca oturum kapanır."),
    h("p", { class: "not rakam" }, "Web sürümü ", SURUM));
  btn.type = "submit";
  return h("div", null,
    h("div", { class: "marka" },
      h("div", { class: "desen" }, ikon("katener")),
      h("div", { class: "marka-ic" }, h("img", { class: "marka-ikon", src: "ikon/ikon-192.png", alt: "" }), h("h1", null, "FM Mesai"), h("p", null, "Fazla mesai girişi"))),
    form);
}

// ---------------------------------------------------------------- yeni şifre (zorunlu)
function sifreKontrolListesi(girdi, kullanici) {
  const maddeler = [
    ["En az 8 karakter", (s) => [...s].length >= 8],
    ["En az bir harf ve bir rakam", (s) => /\p{L}/u.test(s) && /\p{Nd}/u.test(s)],
    ["Sicil numaranızı içermemeli", (s) => s.length > 0 && !s.toLowerCase().includes(kullanici) && !(R.sicilNormal(kullanici).length >= 3 && s.includes(R.sicilNormal(kullanici)))],
  ];
  const li = maddeler.map(([m]) => h("li", null, ikon("kapat"), m));
  const guncelle = () => maddeler.forEach(([, f], i) => {
    const t = f(girdi.value);
    li[i].className = t ? "tamam" : "";
    li[i].replaceChildren(ikon(t ? "onay" : "kapat"), maddeler[i][0]);
  });
  girdi.addEventListener("input", guncelle);
  return h("ul", { class: "kural-liste" }, li);
}

function sifreFormu({ eski, baslik, aciklama, kullanici, kaydet, vazgec }) {
  const e = eski ? sifreAlani("Mevcut şifre", "eski", "current-password") : null;
  const y1 = sifreAlani("Yeni şifre", "yeni1", "new-password");
  const y2 = sifreAlani("Yeni şifre (tekrar)", "yeni2", "new-password");
  const hataKutu = h("div");
  const btn = buton("Kaydet", "ana", null, "onay");
  btn.type = "submit";
  const gonder = async () => {
    hataKutu.replaceChildren();
    if (y1.girdi.value !== y2.girdi.value) return hataKutu.replaceChildren(bant("hata", "Yeni şifreler aynı değil."));
    btn.mesgul(true, "Kaydediliyor…");
    try {
      await kaydet(e?.girdi.value, y1.girdi.value);
    } catch (x) {
      hataKutu.replaceChildren(bant("hata", O.hataMetni(x, "Şifre işlemi")));
      btn.mesgul(false);
    }
  };
  return h("form", { class: "sayfa", novalidate: true, onsubmit: (ev) => { ev.preventDefault(); gonder(); } },
    h("p", null, aciklama), e?.kutu, y1.kutu, sifreKontrolListesi(y1.girdi, kullanici), y2.kutu, hataKutu, btn, vazgec);
}

function ekranYeniSifre(cozum) {
  const vazgec = buton("Vazgeç ve giriş ekranına dön", "metin", () => { O.tamCikis(); sifirla(() => ekranGiris()); });
  return h("div", null, ustCubuk("Yeni şifre belirle"),
    sifreFormu({
      kullanici: cozum.kullanici, vazgec,
      aciklama: "İlk girişiniz (veya şifreniz sıfırlandı). Devam etmek için kendi şifrenizi belirleyin. Bu adım geri dönülemez.",
      kaydet: async (_, yeni) => { durum.oturum = await O.yeniSifreBelirle(cozum, yeni); sifirla(ekranAna); },
    }));
}

function ekranSifreDegistir() {
  const o = durum.oturum;
  return h("div", null, ustCubuk("Şifre değiştir", geri),
    sifreFormu({
      eski: true, kullanici: o.kullanici,
      aciklama: "Mevcut şifrenizi ve yeni şifrenizi girin.",
      kaydet: async (eski, yeni) => {
        await O.sifreDegistir(o, eski, yeni);
        degistir(() => h("div", null, ustCubuk("Şifre değiştir", () => sifirla(ekranAna)), h("div", { class: "sayfa" }, bant("basari", "Şifreniz değiştirildi."), buton("Ana sayfa", "ikincil", () => sifirla(ekranAna)))));
      },
    }));
}

// ---------------------------------------------------------------- ana ekran
function ekranAna() {
  const o = durum.oturum;
  const alanYerleske = h("div", { class: "kolon" }, yukleniyor("Personel listesi yükleniyor…"));
  const yonetici = o.rol === "yonetici";
  const karolar = [
    { ad: "Kayıtlarım", ikon: "liste", git: () => git(ekranKayitlarim) },
    { ad: "Raporlar", ikon: "rapor", git: () => git(yonetici ? ekranRaporlar : ekranAmirRaporu) },
    ...(yonetici ? [{ ad: "Kullanıcılar", ikon: "kullanicilar", git: () => git(ekranKullanicilar) }] : []),
    { ad: "Ayarlar", ikon: "ayarlar", git: () => git(ekranAyarlar) },
  ];

  const yerleskeleriCiz = () => {
    const bilgi = D.yerleskeBilgisi(o);
    const izinli = R.izinliYerleskeler(o.rol, bilgi.yerleske);
    const ogeler = [];
    if (!izinli.length) ogeler.push(bant("uyari", R.TANIMSIZ_MESAJ));
    else {
      ogeler.push(h("div", { class: "bolum-baslik" }, yonetici ? "FM girişi için yerleşke seçin" : "FM girişi · yerleşkeniz"));
      for (const y of izinli) {
        ogeler.push(h("button", { type: "button", class: "kart yerleske-kart " + y.toLowerCase(), onclick: () => git(() => ekranPersonel(y)) },
          hat(y, 76), h("div", null, h("div", { class: "y-ad" }, y + " hattı"), h("div", { class: "ikincil" }, "Personel seç, FM gir")), h("span", { class: "bosluk" }), ikon("ileri", "ik-28")));
      }
    }
    alanYerleske.replaceChildren(...ogeler);
  };
  D.personelGetir(o).then(yerleskeleriCiz).catch((e) => {
    alanYerleske.replaceChildren(bant("hata", O.hataMetni(e, "Personel listesi")),
      buton("Yeniden dene", "ikincil", () => { alanYerleske.replaceChildren(yukleniyor()); D.personelGetir(o).then(yerleskeleriCiz).catch(() => alanYerleske.replaceChildren(bant("hata", "Yüklenemedi."))); }, "yenile"));
  });
  D.telafiTurleriGetir(o).then((t) => { durum.telafi = t; }).catch(() => {});

  return h("div", null, ustCubuk("FM Mesai"),
    h("div", { class: "sayfa" },
      h("div", { class: "selam" }, h("h2", null, "Merhaba, ", o.ad),
        h("span", { class: "cip " + (yonetici ? "ana" : "") }, ikon(yonetici ? "yonetici" : "personel-kask"), yonetici ? "Yönetici" : "Personel")),
      durum.cevrimdisi ? bant("uyari", "İnternet bağlantısı doğrulanamadı; kayıt işlemleri bağlantı gelince çalışır.", "cevrimdisi") : null,
      alanYerleske,
      h("div", { class: "bolum-baslik" }, "Menü"),
      h("div", { class: "karolar" }, karolar.map((k) => h("button", { type: "button", class: "karo", onclick: k.git }, ikon(k.ikon), k.ad)))));
}

// ---------------------------------------------------------------- personel listesi
function ekranPersonel(yerleske) {
  const o = durum.oturum;
  const arama = h("input", { id: "ara", type: "search", placeholder: "Ad veya sicil ara", autocomplete: "off", autocapitalize: "off", spellcheck: "false" });
  const liste = h("div");
  const sayac = h("p", { class: "not" });
  const hepsi = () => D.personelListesi().filter((p) => R.yerleskeNormal(p.yerleske) === yerleske && p.aktif !== false).sort((a, b) => R.trSirala(a.ad, b.ad));
  const ciz2 = () => {
    const l = hepsi().filter((p) => R.personelEslesir(p, arama.value));
    sayac.textContent = `${l.length} kişi · FM girmek için kişiye dokunun`;
    liste.replaceChildren(l.length
      ? h("div", { class: "liste" }, l.map((p) => h("button", { type: "button", class: "liste-satir", onclick: () => git(() => ekranFm(p)) },
        basHarf(p.ad), h("div", null, h("div", { class: "ad" }, p.ad), h("div", { class: "ikincil rakam" }, "Sicil ", p.sicil)), h("span", { class: "bosluk" }), ikon("ileri"))))
      : h("p", { class: "not" }, "Eşleşen personel yok."));
  };
  arama.addEventListener("input", ciz2);
  ciz2();
  return h("div", null, ustCubuk(yerleske + " personeli", geri, hat(yerleske, 36)),
    h("div", { class: "sayfa" }, alan("Ara", arama, "ara", "ara"), sayac, liste));
}

// ---------------------------------------------------------------- FM giriş / düzenleme
function ekranFm(personel, eski = null) {
  const o = durum.oturum;
  const tarih = h("input", { id: "tarih", type: "date", value: eski?.tarih || R.bugun() });
  const bas = h("input", { id: "bas", type: "time", step: "60", value: eski?.baslangic || "" });
  const bit = h("input", { id: "bit", type: "time", step: "60", value: eski?.bitis || "" });
  const tur = h("select", { id: "tur" }, h("option", { value: "" }, "Seçin…"));
  const acik = h("textarea", { id: "acik", rows: "4", maxlength: "500", value: eski?.aciklama || "" });
  const hataKutu = h("div");
  const sure = h("div", { class: "ara" });
  const sefer = h("div", { class: "sefer", "aria-live": "polite" });

  const turleriDoldur = (t) => {
    const liste = R.telafiSiraliListe(t);
    const sik = new Set(t.sik || []);
    tur.replaceChildren(h("option", { value: "" }, "Seçin…"),
      h("optgroup", { label: "Sık kullanılanlar" }, liste.filter((x) => sik.has(x)).map((x) => h("option", { value: x }, x))),
      h("optgroup", { label: "Tümü" }, liste.filter((x) => !sik.has(x)).map((x) => h("option", { value: x }, x))));
    if (eski?.telafi_turu) { if (!liste.includes(eski.telafi_turu)) tur.append(h("option", { value: eski.telafi_turu }, eski.telafi_turu)); tur.value = eski.telafi_turu; }
  };
  if (durum.telafi) turleriDoldur(durum.telafi);
  else { turleriDoldur({ sik: R.TELAFI_SIK, tum: R.TELAFI_TUM }); D.telafiTurleriGetir(o).then((t) => { durum.telafi = t; const s = tur.value; turleriDoldur(t); tur.value = s; }).catch(() => {}); }

  const seferGuncelle = () => {
    let m = "Saatleri seçin";
    if (bas.value && bit.value) {
      try { const e = R.sureHatasi(bas.value, bit.value); m = e ? e : R.sureMetni(R.sureDk(bas.value, bit.value)) + (R.ertesiGun(bas.value, bit.value) ? " (+1 gün)" : ""); } catch (x) { m = "Geçersiz saat"; }
    }
    sure.replaceChildren(h("div", null, m), h("div", { class: "cizgi" }));
    sefer.replaceChildren(h("div", { class: "durak" }, h("small", null, "Başlangıç"), h("b", { class: "rakam" }, bas.value || "--:--")), sure,
      h("div", { class: "durak" }, h("small", null, "Bitiş"), h("b", { class: "rakam" }, bit.value || "--:--")));
  };
  bas.addEventListener("input", seferGuncelle); bit.addEventListener("input", seferGuncelle); seferGuncelle();

  const btn = buton("Kaydet", "ana", null, "onay");
  const dogrula = () => {
    if (!tarih.value) return "Tarihi seçin.";
    if (!bas.value) return "Başlangıç saatini seçin.";
    if (!bit.value) return "Bitiş saatini seçin.";
    const s = R.sureHatasi(bas.value, bit.value); if (s) return s;
    if (!tur.value) return "FM telafi türünü seçin.";
    if (!acik.value.trim()) return "FM nedeni / açıklama zorunludur.";
    if (eski && R.ay(eski.tarih) !== R.ay(tarih.value)) return "Kayıt başka bir aya taşınamaz. Kaydı silip yeni ayda yeniden girin.";
    return null;
  };
  const kayitOlustur = () => {
    const simdi = new Date(); const zaman = zamanMetni(simdi);
    const ortak = { tarih: tarih.value, baslangic: bas.value, bitis: bit.value, ertesi_gun: R.ertesiGun(bas.value, bit.value), sure_dk: R.sureDk(bas.value, bit.value), telafi_turu: tur.value, aciklama: acik.value.trim() };
    if (eski) return { ...eski, ...ortak, guncelleme_zamani: zaman, guncelleyen: o.kullanici };
    return {
      id: crypto.randomUUID(), yerleske: personel.yerleske, sicil: personel.sicil, ad: personel.ad, ...ortak,
      giren: o.kullanici, giren_ad: o.ad, giris_zamani: zaman, guncelleme_zamani: zaman, guncelleyen: o.kullanici, silindi: false,
    };
  };
  const yaz = async (kayit) => {
    btn.mesgul(true, "Kaydediliyor…");
    try {
      await D.kaydet(o, kayit, eski ? "guncelle" : "ekle");
      degistir(() => ekranSonuc(kayit, !!eski));
    } catch (e) {
      hataKutu.replaceChildren(bant("hata", O.hataMetni(e)));
      btn.mesgul(false);
    }
  };
  btn.onclick = async () => {
    hataKutu.replaceChildren();
    const hata = dogrula();
    if (hata) return hataKutu.replaceChildren(bant("hata", hata));
    const kayit = kayitOlustur();
    btn.mesgul(true, "Kontrol ediliyor…");
    let cakisma = [];
    try { cakisma = await D.cakismaKontrolu(o, kayit); } catch (e) { cakisma = []; }
    btn.mesgul(false);
    if (!cakisma.length) return yaz(kayit);
    diyalog({
      baslik: "Çakışan kayıt var", metin: ["Bu kişi için aynı saatlerle kesişen kayıt var:", ...cakisma.map((c) => `${R.tarihTr(c.tarih)} ${c.baslangic}–${c.bitis} · ${c.telafi_turu} (${c.giren_ad})`), "Yine de kaydetmek istiyor musunuz?"],
      eylemler: [{ metin: "Yine de kaydet", tur: "ana", islem: () => yaz(kayit) }, { metin: "Vazgeç", tur: "ikincil" }],
    });
  };

  return h("div", null, ustCubuk(eski ? "FM kaydını düzenle" : "FM girişi", geri),
    h("div", { class: "sayfa alt-bosluk" },
      h("div", { class: "kart " + personel.yerleske.toLowerCase() }, h("div", { class: "satir" }, basHarf(personel.ad),
        h("div", null, h("div", { class: "baslik-s" }, personel.ad), h("div", { class: "ikincil rakam" }, "Sicil ", personel.sicil)), h("span", { class: "bosluk" }), hat(personel.yerleske, 36))),
      alan("Tarih (FM'nin başladığı gün)", tarih, "takvim", "tarih"),
      h("div", { class: "iki-sutun" }, alan("Başlangıç", bas, "saat", "bas"), alan("Bitiş", bit, "saat", "bit")),
      sefer,
      h("div", { class: "alan" }, h("label", { for: "tur" }, "FM telafi türü"), h("div", { class: "alan-kutu" }, ikon("liste"), tur, ikon("asagi", "ok"))),
      alan("FM nedeni / açıklama", acik, null, "acik"),
      hataKutu),
    h("div", { class: "alt-cubuk" }, h("div", { class: "alt-cubuk-ic" }, btn)));
}

function ekranSonuc(k, duzenleme) {
  return h("div", null, ustCubuk("FM girişi", null),
    h("div", { class: "sayfa sonuc" },
      h("div", { class: "daire basari" }, ikon("onay")),
      h("h2", null, duzenleme ? "Güncellendi" : "Kaydedildi"),
      h("div", { class: "kart " + k.yerleske.toLowerCase(), role: "group" },
        h("div", { class: "baslik-s" }, k.ad, " (", k.sicil, ")"),
        h("div", { class: "ikincil rakam" }, R.tarihTr(k.tarih), " · ", k.baslangic, "–", k.bitis, " · ", R.sureMetni(k.sure_dk)),
        h("div", { class: "tur" }, k.telafi_turu)),
      buton("Geri dön", "ikincil", geri, "geri"),
      buton("Kayıtlarım", "ikincil", () => { sifirla(ekranAna); git(ekranKayitlarim); }, "liste"),
      buton("Ana sayfa", "ana", () => sifirla(ekranAna), "ileri")));
}

// ---------------------------------------------------------------- Kayıtlarım
function ekranKayitlarim() {
  const o = durum.oturum;
  const buAy = R.bugun().slice(0, 7);
  let ayKodu = buAy;
  const govde = h("div", { class: "sayfa" });
  const secici = h("div", { class: "ay-secici" });
  const liste = h("div", { class: "kolon" });

  const yukle = async () => {
    secici.replaceChildren(
      h("button", { type: "button", class: "btn btn-ikon btn-ikincil", "aria-label": "Önceki ay", onclick: () => { ayKodu = R.ayKaydir(ayKodu, -1); yukle(); } }, ikon("sol")),
      h("div", { class: "ay" }, ikon("takvim"), R.ayAdi(ayKodu)),
      h("button", { type: "button", class: "btn btn-ikon btn-ikincil", "aria-label": "Sonraki ay", disabled: ayKodu >= buAy, onclick: () => { ayKodu = R.ayKaydir(ayKodu, 1); yukle(); } }, ikon("ileri")));
    liste.replaceChildren(yukleniyor("Kayıtlar yükleniyor…"));
    const istenen = ayKodu;
    try {
      const hepsi = (await D.kullaniciAyKayitlari(o, ayKodu, o.kullanici)).filter((k) => !k.silindi)
        .sort((a, b) => b.tarih.localeCompare(a.tarih) || b.baslangic.localeCompare(a.baslangic));
      if (istenen !== ayKodu) return;
      const toplam = hepsi.reduce((t, k) => t + k.sure_dk, 0);
      liste.replaceChildren(
        h("div", { class: "toplam" }, h("div", null, h("div", { class: "d rakam" }, hepsi.length), h("div", { class: "e" }, "Kayıt")), h("div", null, h("div", { class: "d rakam" }, R.saatOndalik(toplam)), h("div", { class: "e" }, "Toplam saat"))),
        ...(hepsi.length ? hepsi.map(kayitKarti) : [h("p", { class: "not" }, "Bu ay girdiğiniz kayıt yok.")]));
    } catch (e) {
      liste.replaceChildren(bant("hata", O.hataMetni(e, "Kayıtlar")), buton("Yeniden dene", "ikincil", yukle, "yenile"));
    }
  };

  const kayitKarti = (k) => h("div", { class: "kart kayit " + k.yerleske.toLowerCase() },
    h("div", { class: "saat rakam" }, k.baslangic, ikon("asagi", "ik-26"), k.bitis, k.ertesi_gun ? h("small", null, "+1 gün") : null),
    h("div", { class: "gov" },
      h("div", { class: "satir" }, h("div", { class: "baslik-s" }, k.ad, " ", h("span", { class: "ikincil rakam" }, "(", k.sicil, ")")), h("span", { class: "bosluk" }), hat(k.yerleske, 28)),
      h("div", { class: "ikincil rakam" }, R.tarihTr(k.tarih), " · ", R.sureMetni(k.sure_dk)),
      h("div", { class: "tur" }, k.telafi_turu),
      h("div", { class: "acik" }, k.aciklama),
      h("div", { class: "satir" }, h("span", { class: "cip basari" }, ikon("onay"), "Gönderildi"), h("span", { class: "bosluk" }),
        h("button", { type: "button", class: "btn btn-ikincil btn-ikon", "aria-label": "Düzenle", onclick: () => git(() => ekranFm({ sicil: k.sicil, ad: k.ad, yerleske: k.yerleske }, k)) }, ikon("duzenle")),
        h("button", { type: "button", class: "btn btn-tehlike btn-ikon", "aria-label": "Sil", onclick: () => silOnay(k) }, ikon("sil")))));

  const silOnay = (k) => diyalog({
    baslik: "Kayıt silinsin mi?", ikonAd: "sil",
    metin: [`${k.ad} · ${R.tarihTr(k.tarih)} ${k.baslangic}–${k.bitis}`, "Silinen kayıt listelerden kalkar."],
    eylemler: [{ metin: "Sil", tur: "tehlike", ikon: "sil", islem: async () => {
      try { await D.kaydet(o, { ...k, silindi: true, guncelleme_zamani: zamanMetni(new Date()), guncelleyen: o.kullanici }, "sil"); }
      catch (e) { liste.prepend(bant("hata", O.hataMetni(e))); return; }
      yukle();
    } }, { metin: "Vazgeç", tur: "ikincil" }],
  });

  govde.append(secici, liste);
  yukle();
  return h("div", null, ustCubuk("Kayıtlarım", geri), govde);
}

/** §11.3 kuralını anlatan tek satır (amir raporu ve yönetici yıllık raporu). */
function duzenliKuralMetni(n, aylik) {
  return aylik
    ? "Düzenli: ayda en az 2 FM yapanlar. Ortalama yalnız düzenli kişilerin ortalamasıdır; diğerleri ortalamaya dahil değildir."
    : `Düzenli: dönemde (${n} ay) ayda ortalama en az 2 FM yapan ve ayların en az yarısında FM'si olanlar. Ortalama yalnız düzenli kişilerin ortalamasıdır; "listede yok" kişiler ve diğerleri ortalamaya dahil değildir.`;
}

// ---------------------------------------------------------------- Raporlar (yalnız yönetici): Aylık | Yıllık
const raporDurum = { tur: "aylik", ay: R.bugun().slice(0, 7), yil: Number(R.bugun().slice(0, 4)), yerleske: null, siralama: "SAAT", artan: true };
const AY_KISA = ["Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara"];
const AY_UZUN = ["Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"];

function bolumlu(secenekler, secili, sec) {
  return h("div", { class: "bolumlu", role: "group" }, secenekler.map((s) => h("button", {
    type: "button", class: "seg" + (s.id === secili ? " secili" : ""), "aria-pressed": s.id === secili ? "true" : "false", "aria-label": s.ad || null, onclick: () => sec(s.id),
  }, s.id === secili ? ikon("onay") : null, s.hat ? hat(s.hat, 28) : null, s.ikon ? ikon(s.ikon) : null, s.etiket)));
}

const yerleskeSecenekleri = [{ id: "M2", etiket: "M2", hat: "M2" }, { id: "M7", etiket: "M7", hat: "M7" }, { id: "TUMU", etiket: "Tümü" }];

function indir(ad, icerik) {
  const url = URL.createObjectURL(new Blob([icerik], { type: "text/csv;charset=utf-8" }));
  const a = h("a", { href: url, download: ad });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 15000);
}

function ozetKutulari(...kutular) {
  return h("div", { class: "toplam" }, kutular.map(([d, e, koyu]) => h("div", { class: koyu ? "koyu" : "" }, h("div", { class: "d rakam" }, d), h("div", { class: "e" }, e))));
}

function ekranRaporlar() {
  const o = durum.oturum;
  const st = raporDurum;
  const buAy = R.bugun().slice(0, 7), buYil = Number(R.bugun().slice(0, 4));
  const ustAlan = h("div", { class: "kolon" });
  const icerik = h("div", { class: "kolon" });
  let surum = 0; // eski yanıtların ekranı ezmesini önler

  const yenile = () => { D.onbellekTemizle(); cizRapor(); };
  const cizRapor = () => {
    ustAlan.replaceChildren(bolumlu([{ id: "aylik", etiket: "Aylık", ikon: "takvim" }, { id: "yillik", etiket: "Yıllık", ikon: "rapor" }], st.tur, (t) => { st.tur = t; cizRapor(); }));
    if (st.tur === "aylik") aylik(); else yillik();
  };
  const secici = (etiket, onceki, sonraki, sonrakiPasif) => h("div", { class: "ay-secici" },
    h("button", { type: "button", class: "btn btn-ikon btn-ikincil", "aria-label": "Önceki", onclick: onceki }, ikon("sol")),
    h("div", { class: "ay" }, ikon("takvim"), etiket),
    h("button", { type: "button", class: "btn btn-ikon btn-ikincil", "aria-label": "Sonraki", disabled: sonrakiPasif, onclick: sonraki }, ikon("ileri")));
  const yerleskeSecici = () => bolumlu(yerleskeSecenekleri, st.yerleske || "TUMU", (y) => { st.yerleske = y === "TUMU" ? null : y; cizRapor(); });

  // ---- aylık
  async function aylik() {
    const bu = ++surum;
    icerik.replaceChildren(secici(R.ayAdi(st.ay), () => { st.ay = R.ayKaydir(st.ay, -1); cizRapor(); }, () => { st.ay = R.ayKaydir(st.ay, 1); cizRapor(); }, st.ay >= buAy),
      yerleskeSecici(), yukleniyor("Aylık kayıtlar yükleniyor…"));
    let kayitlar;
    try { kayitlar = await D.ayTumKayitlari(o, st.ay); } catch (e) {
      if (bu !== surum) return;
      icerik.lastChild.replaceWith(bant("hata", O.hataMetni(e, "Rapor")));
      return;
    }
    if (bu !== surum) return;
    const gorunen = kayitlar.filter((k) => !st.yerleske || R.yerleskeNormal(k.yerleske) === st.yerleske);
    const ozetler = RP.personelOzetleri(gorunen);
    const toplamDk = ozetler.reduce((t, x) => t + x.toplamDk, 0);
    const adet = ozetler.reduce((t, x) => t + x.adet, 0);
    const csv = buton("CSV indir", "ikincil", () => indir(RP.aylikCsvAdi(st.ay, R.bugun()), RP.aylikCsv(gorunen)), "tablo-csv");
    csv.disabled = !adet;
    icerik.lastChild.replaceWith(h("div", { class: "kolon" },
      ozetKutulari([ozetler.length, "Personel"], [adet, "Kayıt"], [R.saatOndalik(toplamDk), "Toplam saat", true]),
      csv,
      ozetler.length ? ozetler.map((x) => aylikSatir(x)) : h("p", { class: "not" }, "Bu ay (seçili yerleşkede) FM kaydı yok.")));
  }

  function aylikSatir(x) {
    const detay = h("div", { class: "kolon" });
    detay.hidden = true;
    const ok = ikon("asagi");
    const baslik = h("button", { type: "button", class: "acilir", "aria-expanded": "false", onclick: () => {
      detay.hidden = !detay.hidden; baslik.setAttribute("aria-expanded", String(!detay.hidden)); ok.classList.toggle("ters", !detay.hidden);
    } }, basHarf(x.ad), h("div", null, h("div", { class: "baslik-s" }, x.ad), h("div", { class: "ikincil rakam" }, "Sicil ", x.sicil, " · ", x.adet, " kayıt")),
      h("span", { class: "bosluk" }), hat(x.yerleske, 28), h("div", { class: "buyuk-saat rakam" }, R.saatOndalik(x.toplamDk), h("small", null, " sa")), ok);
    for (const k of x.kayitlar) detay.append(raporKaydi(k));
    return h("div", { class: "kart " + x.yerleske.toLowerCase() }, baslik, detay);
  }

  function raporKaydi(k) {
    return h("div", { class: "kayit-alt" },
      h("div", { class: "rakam baslik-s" }, R.tarihTr(k.tarih), " · ", k.baslangic, "–", k.bitis, k.ertesi_gun ? " (+1 gün)" : "", " · ", R.sureMetni(k.sure_dk)),
      h("div", { class: "tur" }, k.telafi_turu), h("div", { class: "acik" }, k.aciklama),
      h("div", { class: "ikincil" }, "Giren: ", k.giren_ad),
      h("div", { class: "satir" }, h("span", { class: "bosluk" }),
        h("button", { type: "button", class: "btn btn-ikincil btn-ikon", "aria-label": "Düzenle", onclick: () => git(() => ekranFm({ sicil: k.sicil, ad: k.ad, yerleske: k.yerleske }, k)) }, ikon("duzenle")),
        h("button", { type: "button", class: "btn btn-tehlike btn-ikon", "aria-label": "Sil", onclick: () => diyalog({
          baslik: "Kayıt silinsin mi?", ikonAd: "sil", metin: [`${k.ad} · ${R.tarihTr(k.tarih)} ${k.baslangic}–${k.bitis}`, "Silinen kayıt listelerden kalkar."],
          eylemler: [{ metin: "Sil", tur: "tehlike", ikon: "sil", islem: async () => {
            try { await D.kaydet(o, { ...k, silindi: true, guncelleme_zamani: zamanMetni(new Date()), guncelleyen: o.kullanici }, "sil"); } catch (e) { icerik.prepend(bant("hata", O.hataMetni(e))); return; }
            cizRapor();
          } }, { metin: "Vazgeç", tur: "ikincil" }] }) }, ikon("sil"))));
  }

  // ---- yıllık
  async function yillik() {
    const bu = ++surum;
    const ilerleme = h("div", { class: "ilerleme-iz" }, h("div", { class: "ilerleme-dolgu" }));
    const bandMetni = h("span", null, "Kayıtlar yükleniyor");
    const yuk = h("div", { class: "kolon" }, h("div", { class: "bant" }, ikon("bilgi"), bandMetni), ilerleme);
    const ust = [secici(String(st.yil), () => { st.yil--; cizRapor(); }, () => { st.yil++; cizRapor(); }, st.yil >= buYil), yerleskeSecici()];
    icerik.replaceChildren(...ust, yuk);
    let kayitlar, personel;
    try {
      personel = D.personelListesi().length ? D.personelListesi() : await D.personelGetir(o);
      kayitlar = await D.yilKayitlari(o, st.yil, (ay, n) => {
        if (bu !== surum) return;
        bandMetni.textContent = `Kayıtlar yükleniyor: ${n} ayın ${RP.sayiEki(ay)}`;
        ilerleme.firstChild.style.width = Math.round((ay / n) * 100) + "%";
      });
    } catch (e) {
      if (bu !== surum) return;
      yuk.replaceWith(bant("hata", O.hataMetni(e, "Rapor")));
      return;
    }
    if (bu !== surum) return;
    const ozet = RP.yillikHesapla(kayitlar, personel, st.yil, st.yerleske, st.siralama, st.artan, R.bugun());
    const siraBtn = (id, etiket) => {
      const secili = st.siralama === id;
      const yon = secili ? (st.artan ? "artan" : "azalan") : "";
      return h("button", { type: "button", class: "seg" + (secili ? " secili" : ""), "aria-pressed": String(secili),
        "aria-label": `${id === "SAAT" ? "Saate" : "Adede"} göre${secili ? ", " + yon : ""}`,
        onclick: () => { if (secili) st.artan = !st.artan; else { st.siralama = id; st.artan = true; } cizRapor(); } },
        secili ? ikon("asagi", st.artan ? "ters" : "") : null, etiket);
    };
    const enYuksek = Math.max(1, ...ozet.satirlar.map((x) => x.toplamDk));
    yuk.replaceWith(h("div", { class: "kolon" },
      h("div", { class: "satir" }, h("div", { class: "bolumlu", role: "group" }, siraBtn("SAAT", "Saat"), siraBtn("ADET", "Adet")), h("span", { class: "bosluk" }),
        buton("CSV", "ikincil", () => indir(RP.yillikCsvAdi(st.yil, st.yerleske, R.bugun()), RP.yillikCsv(ozet)), "tablo-csv")),
      ozetKutulari([ozet.personelSayisi, "Personel"], [ozet.fmAdedi, "FM"], [R.saatOndalik(ozet.toplamDk), "Saat", true], [ozet.ortalamaDk === null ? "—" : RP.saatKisa(Math.round(ozet.ortalamaDk)), `Düzenli ort. sa (${ozet.duzenliSayisi} kişi)`]),
      h("div", { class: "ikincil" }, duzenliKuralMetni(ozet.donemAySayisi, false)),
      ozet.satirlar.length ? ozet.satirlar.map((x) => yillikSatir(x, enYuksek)) : h("p", { class: "not" }, "Bu yıl için gösterilecek personel veya kayıt yok.")));
  }

  function yillikSatir(x, enYuksek) {
    const tur = RP.amirFarkTuru(x);
    const fark = x.duzenli
      ? h("div", { class: "fark " + tur.toLowerCase() }, tur === "ALTINDA" ? ikon("asagi") : tur === "USTUNDE" ? ikon("asagi", "ters") : null, RP.amirFarkMetni(x))
      : h("span", { class: "cip" }, ikon("bilgi"), RP.DUZENLI_DEGIL_ETIKETI);
    const cubuk = h("div", { class: "cubuk" }, h("div", { class: "cubuk-dolgu" }));
    cubuk.firstChild.style.width = Math.round((x.toplamDk / enYuksek) * 100) + "%";
    const maks = Math.max(1, ...x.aylikDk);
    const grafik = h("div", { class: "grafik", role: "img", "aria-label": x.aylikDk.map((dk, i) => `${AY_UZUN[i]} ${RP.saatKisa(dk)} saat`).join(", ") },
      x.aylikDk.map((dk, i) => {
        const g = h("div", { class: "sutun-dolgu" + (dk > 0 && dk === maks ? " en" : "") });
        g.style.height = Math.max(dk > 0 ? 3 : 0, Math.round((dk / maks) * 72)) + "px";
        return h("div", { class: "sutun" }, h("div", { class: "deger rakam" }, dk ? RP.saatTam(dk) : "–"), h("div", { class: "sutun-kutu" }, g), h("div", { class: "ayad" }, AY_KISA[i]));
      }));
    grafik.hidden = true;
    const ok = ikon("asagi");
    const baslik = h("button", { type: "button", class: "acilir", "aria-expanded": "false", onclick: () => {
      grafik.hidden = !grafik.hidden; baslik.setAttribute("aria-expanded", String(!grafik.hidden)); ok.classList.toggle("ters", !grafik.hidden);
    } },
      h("div", { class: "kolon-dar" },
        h("div", { class: "satir" }, basHarf(x.ad), h("div", { class: "baslik-s" }, x.ad), x.listedeVar ? null : h("span", { class: "cip" }, ikon("bilgi"), "listede yok"), h("span", { class: "bosluk" }),
          h("div", { class: "buyuk-saat rakam" }, R.saatOndalik(x.toplamDk), h("small", null, " sa")), ok),
        h("div", { class: "satir" }, h("span", { class: "ikincil rakam" }, "Sicil ", x.sicil, " ·"), x.yerleske ? hat(x.yerleske, 28) : null, h("span", { class: "ikincil rakam" }, "· ", x.adet, " FM")),
        cubuk,
        h("div", { class: "ikincil rakam" }, "Son FM: ", x.sonFm ? R.tarihTr(x.sonFm) : "—"), fark));
    return h("div", { class: "kart " + (x.yerleske || "").toLowerCase() }, baslik, grafik);
  }

  cizRapor();
  return h("div", null,
    ustCubuk("Raporlar", geri, h("button", { type: "button", class: "ust-btn", "aria-label": "Yenile", onclick: yenile }, ikon("yenile"))),
    h("div", { class: "sayfa" }, ustAlan, icerik));
}

// ---------------------------------------------------------------- Raporlar (vardiya amiri, rol=personel): salt okunur, yalnız kendi hattı (TASARIM §11)
const amirDurum = { tur: "aylik", ay: R.bugun().slice(0, 7), yil: Number(R.bugun().slice(0, 4)), siralama: "SAAT", artan: true };

function ekranAmirRaporu() {
  const o = durum.oturum;
  const st = amirDurum;
  const buAy = R.bugun().slice(0, 7), buYil = Number(R.bugun().slice(0, 4));
  const ustAlan = h("div", { class: "kolon" });
  const icerik = h("div", { class: "kolon" });
  let surum = 0;
  let hatKodu = null;

  const secici = (etiket, onceki, sonraki, sonrakiPasif) => h("div", { class: "ay-secici" },
    h("button", { type: "button", class: "btn btn-ikon btn-ikincil", "aria-label": "Önceki", onclick: onceki }, ikon("sol")),
    h("div", { class: "ay" }, ikon("takvim"), etiket),
    h("button", { type: "button", class: "btn btn-ikon btn-ikincil", "aria-label": "Sonraki", disabled: sonrakiPasif, onclick: sonraki }, ikon("ileri")));

  const yenile = () => { D.onbellekTemizle(); ciz(); };
  const ciz = async () => {
    const bu = ++surum;
    ustAlan.replaceChildren(h("div", { class: "satir" }, hat(hatKodu || "", 44), h("div", null, h("div", { class: "baslik-s" }, `${hatKodu || ""} hattı`), h("div", { class: "ikincil" }, "Salt okunur · yalnız kendi hattınız"))),
      bolumlu([{ id: "aylik", etiket: "Aylık", ikon: "takvim" }, { id: "yillik", etiket: "Yıllık", ikon: "rapor" }], st.tur, (t) => { st.tur = t; ciz(); }));
    const aylik = st.tur === "aylik";
    const ust = aylik
      ? secici(R.ayAdi(st.ay), () => { st.ay = R.ayKaydir(st.ay, -1); ciz(); }, () => { st.ay = R.ayKaydir(st.ay, 1); ciz(); }, st.ay >= buAy)
      : secici(String(st.yil), () => { st.yil--; ciz(); }, () => { st.yil++; ciz(); }, st.yil >= buYil);
    const ilerleme = h("div", { class: "ilerleme-iz" }, h("div", { class: "ilerleme-dolgu" }));
    const bandMetni = h("span", null, "Kayıtlar yükleniyor");
    const yuk = h("div", { class: "kolon" }, h("div", { class: "bant" }, ikon("bilgi"), bandMetni), aylik ? null : ilerleme);
    icerik.replaceChildren(ust, yuk);
    let ozet;
    try {
      ozet = await D.amirRaporu(o, { ay: aylik ? st.ay : null, yil: aylik ? Number(st.ay.slice(0, 4)) : st.yil, bugun: R.bugun(), siralama: st.siralama, artan: st.artan }, (ay, n) => {
        if (bu !== surum) return;
        bandMetni.textContent = `Kayıtlar yükleniyor: ${n} ayın ${RP.sayiEki(ay)}`;
        ilerleme.firstChild.style.width = Math.round((ay / n) * 100) + "%";
      });
    } catch (e) {
      if (bu !== surum) return;
      yuk.replaceWith(bant("hata", O.hataMetni(e, "Rapor")));
      return;
    }
    if (bu !== surum) return;
    yuk.replaceWith(govdeCiz(ozet, aylik));
  };

  const siraBtn = (id, etiket) => {
    const secili = st.siralama === id;
    const yon = secili ? (st.artan ? "artan" : "azalan") : "";
    return h("button", { type: "button", class: "seg" + (secili ? " secili" : ""), "aria-pressed": String(secili),
      "aria-label": `${id === "SAAT" ? "Saate" : "Adede"} göre${secili ? ", " + yon : ""}`,
      onclick: () => { if (secili) st.artan = !st.artan; else { st.siralama = id; st.artan = true; } ciz(); } },
      secili ? ikon("asagi", st.artan ? "ters" : "") : null, etiket);
  };

  const govdeCiz = (ozet, aylik) => {
    const n = ozet.donemAySayisi;
    const kural = duzenliKuralMetni(n, aylik);
    return h("div", { class: "kolon" },
      h("div", { class: "bolumlu", role: "group" }, siraBtn("SAAT", "Saat"), siraBtn("ADET", "Adet")),
      ozetKutulari([ozet.personelSayisi, "Personel"], [ozet.fmAdedi, "FM"], [R.saatOndalik(ozet.toplamDk), "Saat", true],
        [ozet.ortalamaDk === null ? "—" : RP.saatKisa(Math.round(ozet.ortalamaDk)), `Düzenli ort. sa (${ozet.duzenliSayisi} kişi)`]),
      h("div", { class: "ikincil" }, kural),
      ozet.satirlar.length ? ozet.satirlar.map((x) => amirSatiri(x, aylik)) : h("p", { class: "not" }, "Bu hatta gösterilecek personel yok."));
  };

  const farkAlani = (x) => {
    if (!x.duzenli) return h("span", { class: "cip" }, ikon("bilgi"), RP.DUZENLI_DEGIL_ETIKETI);
    const tur = RP.amirFarkTuru(x);
    return h("div", { class: "fark " + tur.toLowerCase() }, tur === "ALTINDA" ? ikon("asagi") : tur === "USTUNDE" ? ikon("asagi", "ters") : null, RP.amirFarkMetni(x));
  };

  const amirSatiri = (x, aylik) => {
    const govde = h("div", { class: "kolon-dar" },
      h("div", { class: "satir" }, basHarf(x.ad), h("div", { class: "baslik-s" }, x.ad), h("span", { class: "bosluk" }),
        h("div", { class: "buyuk-saat rakam" }, R.saatOndalik(x.toplamDk), h("small", null, " sa"))),
      h("div", { class: "ikincil rakam" }, "Sicil ", x.sicil, " · ", x.adet, " FM"),
      h("div", { class: "ikincil rakam" }, "Son FM: ", x.sonFm ? R.tarihTr(x.sonFm) : "—"),
      farkAlani(x));
    if (aylik) return h("div", { class: "kart " + x.yerleske.toLowerCase() }, h("div", { class: "satir" }, govde));
    const maks = Math.max(1, ...x.aylikDk);
    const grafik = h("div", { class: "grafik", role: "img", "aria-label": x.aylikDk.map((dk, i) => `${AY_UZUN[i]} ${RP.saatKisa(dk)} saat, ${x.aylikAdet[i]} FM`).join(", ") },
      x.aylikDk.map((dk, i) => {
        const g = h("div", { class: "sutun-dolgu" + (dk > 0 && dk === maks ? " en" : "") });
        g.style.height = Math.max(dk > 0 ? 3 : 0, Math.round((dk / maks) * 72)) + "px";
        return h("div", { class: "sutun" }, h("div", { class: "deger rakam" }, dk ? RP.saatTam(dk) : "–"), h("div", { class: "sutun-kutu" }, g), h("div", { class: "ayad" }, AY_KISA[i]), h("div", { class: "ayad rakam" }, x.aylikAdet[i] ? x.aylikAdet[i] + "×" : "·"));
      }));
    grafik.hidden = true;
    const ok = ikon("asagi");
    const baslik = h("button", { type: "button", class: "acilir", "aria-expanded": "false", onclick: () => {
      grafik.hidden = !grafik.hidden; baslik.setAttribute("aria-expanded", String(!grafik.hidden)); ok.classList.toggle("ters", !grafik.hidden);
    } }, govde, ok);
    return h("div", { class: "kart " + x.yerleske.toLowerCase() }, baslik, grafik);
  };

  // Hat oturumdan alınır; tanımsızsa veri istenmez.
  icerik.replaceChildren(yukleniyor("Hattınız belirleniyor…"));
  (async () => {
    try {
      if (!D.personelListesi().length) await D.personelGetir(o);
      hatKodu = D.amirHatti(o);
    } catch (e) {
      icerik.replaceChildren(bant("uyari", O.hataMetni(e, "Rapor")));
      return;
    }
    ciz();
  })();
  return h("div", null,
    ustCubuk("Raporlar", geri, h("button", { type: "button", class: "ust-btn", "aria-label": "Yenile", onclick: () => { if (hatKodu) yenile(); } }, ikon("yenile"))),
    h("div", { class: "sayfa" }, ustAlan, icerik));
}

// ---------------------------------------------------------------- Kullanıcılar (yönetici)
// Web'de biber yoktur: kullanıcı ekleme ve şifre sıfırlama telefondaki uygulamadan yapılır. Rol, yerleşke ve silme burada.
function ekranKullanicilar() {
  const o = durum.oturum;
  const icerik = h("div", { class: "kolon" });
  const mesajYeri = h("div", { class: "kolon" });
  let satirlar = [];
  let arama = "";

  const mesaj = (tur, metin) => mesajYeri.replaceChildren(metin ? bant(tur, metin) : "");

  const yukle = async () => {
    icerik.replaceChildren(yukleniyor("Kullanıcılar yükleniyor…"));
    try {
      if (!D.personelListesi().length) await D.personelGetir(o).catch(() => {});
      satirlar = await KU.listele(o);
      listeCiz();
    } catch (e) {
      icerik.replaceChildren(bant("hata", O.hataMetni(e, "Kullanıcı listesi")), buton("Yeniden dene", "ikincil", yukle, "yenile"));
    }
  };

  /** Yazma işlemi: kaydedilirken listeyi gizler, bitince taze listeyi yükler. */
  const calistir = async (islem, basari) => {
    mesaj();
    icerik.replaceChildren(yukleniyor("Kaydediliyor…"));
    let hata = null;
    try { await islem(); } catch (e) { hata = O.hataMetni(e, "İşlem"); }
    await yukle();
    if (hata) mesaj("hata", hata); else mesaj("basari", basari);
  };

  const rolDiyalogu = (s) => {
    const yeni = s.yonetici ? "personel" : "yonetici";
    diyalog({
      baslik: "Rol değiştirilsin mi?", ikonAd: "yonetici",
      metin: `${s.meta.ad} şu an ${s.yonetici ? "yönetici" : "personel"}. ${yeni === "yonetici" ? "Yönetici olursa her yerleşkeye FM girebilir, rapor görür ve kullanıcıları yönetir." : "Personel olursa yalnızca kendi yerleşkesine FM girebilir; rapor ve kullanıcı yönetimi kapanır."}`,
      eylemler: [{ metin: yeni === "yonetici" ? "Yönetici yap" : "Personel yap", tur: "ana", islem: () => calistir(() => KU.rolDegistir(o, s, yeni), `${s.meta.ad} artık ${yeni === "yonetici" ? "yönetici" : "personel"}.`) }, { metin: "Vazgeç", tur: "ikincil" }],
    });
  };

  const yerleskeDiyalogu = (s) => {
    const y = KU.satirYerleskesi(s, D.personelListesi());
    const sec = (deger, basari) => () => calistir(async () => {
      await KU.yerleskeAta(o, s, deger);
      if (s.kayit.h.toLowerCase() === o.h.toLowerCase()) { o.metaYerleske = deger; O.oturumYaz(o); }
    }, basari);
    diyalog({
      baslik: "Yerleşke ata", ikonAd: "yerleske",
      metin: [`${s.meta.ad} · şu an: ${y.yerleske ? y.yerleske + (y.kaynak === "ATANMIS" ? " (atanmış)" : " (personel listesinden)") : "tanımsız"}`, "Otomatik seçilirse yerleşke personel listesinden (sicile göre) bulunur."],
      eylemler: [
        { metin: "M2", tur: "ikincil", islem: sec("M2", `${s.meta.ad} → M2 olarak atandı.`) },
        { metin: "M7", tur: "ikincil", islem: sec("M7", `${s.meta.ad} → M7 olarak atandı.`) },
        { metin: "Otomatik (personel listesinden)", tur: "ikincil", islem: sec(null, `${s.meta.ad} için atama kaldırıldı; yerleşke personel listesinden bulunur.`) },
        { metin: "Vazgeç", tur: "metin" },
      ],
    });
  };

  const silDiyalogu = (s) => diyalog({
    baslik: "Kullanıcı silinsin mi?",
    metin: [`${s.meta?.ad ?? "Bu kayıt"}${s.meta ? " (" + s.meta.kullanici + ")" : ""} listeden çıkarılır ve bir daha giriş yapamaz.`, "Kişinin cihazındaki oturum kapanır. Teknik bilgisi olan biri token'ı saklamış olabilir; tam iptal için PC'den token yenilenmeli."],
    eylemler: [{ metin: "Sil", tur: "tehlike", ikon: "sil", islem: () => calistir(() => KU.sil(o, s), "Kullanıcı silindi.") }, { metin: "Vazgeç", tur: "ikincil" }],
  });

  const kart = (s) => {
    const ben = String(s.kayit.h).toLowerCase() === String(o.h).toLowerCase();
    const y = KU.satirYerleskesi(s, D.personelListesi());
    const ad = s.meta?.ad ?? "Bilgisi okunamadı";
    const kaynakMetni = { ATANMIS: "atanmış", LISTEDEN: "listeden", TANIMSIZ: "tanımsız" }[y.kaynak];
    return h("div", { class: "kart " + (y.yerleske || "").toLowerCase() },
      h("div", { class: "satir ust-hiza" }, basHarf(ad),
        h("div", { class: "kolon-dar" }, h("div", { class: "baslik-s" }, ad, ben ? " (siz)" : ""), h("div", { class: "ikincil rakam" }, s.meta ? "Sicil: " + s.meta.kullanici : "Kullanıcı bilgisi yok (eski kayıt)")),
        h("span", { class: "bosluk" }), y.yerleske ? hat(y.yerleske, 40) : null),
      h("div", { class: "satir chip-satiri" },
        s.meta ? h("span", { class: "cip " + (s.yonetici ? "ana" : "") }, ikon(s.yonetici ? "yonetici" : "personel-kask"), s.yonetici ? "Yönetici" : "Personel") : null,
        h("span", { class: "cip" }, y.yerleske ? `${y.yerleske} · ${kaynakMetni}` : "Yerleşke tanımsız"),
        s.durum === KU.DURUM.ILK_GIRIS ? h("span", { class: "cip uyari" }, "İlk giriş bekliyor") : null,
        s.durum === KU.DURUM.SURESI_DOLDU ? h("span", { class: "cip hata" }, "Geçici şifre süresi doldu") : null),
      s.meta ? h("div", { class: "satir eylem-satiri" },
        ben ? null : buton(s.yonetici ? "Personel yap" : "Yönetici yap", "ikincil btn-kucuk", () => rolDiyalogu(s), "yonetici"),
        buton("Yerleşke", "ikincil btn-kucuk", () => yerleskeDiyalogu(s), "yerleske"),
        ben ? null : buton("Sil", "tehlike btn-kucuk", () => silDiyalogu(s), "sil")) : null);
  };

  const listeCiz = () => {
    const sorgu = R.aramaNormal(arama);
    const gorunen = satirlar.filter((s) => !sorgu || R.aramaNormal(s.meta?.ad ?? "").includes(sorgu) || R.aramaNormal(s.meta?.kullanici ?? "").includes(sorgu));
    const yon = satirlar.filter((s) => s.yonetici).length;
    icerik.replaceChildren(
      h("div", { class: "ikincil" }, `${satirlar.length} kullanıcı · ${yon} yönetici · ${satirlar.length - yon} personel`),
      ...(gorunen.length ? gorunen.map(kart) : [h("p", { class: "ikincil" }, "Eşleşen kullanıcı yok.")]));
  };

  const ara = h("input", { id: "kara", type: "search", placeholder: "Ad veya sicil ara", autocomplete: "off", autocapitalize: "off", spellcheck: "false", oninput: (e) => { arama = e.target.value; if (satirlar.length) listeCiz(); } });
  yukle();
  return h("div", null, ustCubuk("Kullanıcılar", geri, h("button", { type: "button", class: "ust-btn", "aria-label": "Yenile", onclick: yukle }, ikon("yenile"))),
    h("div", { class: "sayfa" },
      bant("bilgi", "Kullanıcı ekleme ve şifre sıfırlama telefondaki FM Mesai uygulamasından yapılır; webde geçici şifre oluşturulamaz."),
      mesajYeri, alan("Ara", ara, "ara", "kara"), icerik));
}

// ---------------------------------------------------------------- sürüm / güncelleme (web: sayfa yayınlandığında kendiliğinden güncellenir)
/** Yayındaki config.js'ten güncel SURUM'u okur (önbelleksiz). Yayındaki sürüm null ise okunamamıştır. */
async function yayindakiSurum() {
  const r = await fetch("config.js", { cache: "no-store" });
  if (!r.ok) throw new Error("HTTP " + r.status);
  const m = /SURUM\s*=\s*"([^"]+)"/.exec(await r.text());
  return m ? m[1] : null;
}

/** Tarayıcıdaki önbelleği ve service worker'ı temizleyip sayfayı yeniler. */
async function yenidenYukle() {
  try {
    if ("serviceWorker" in navigator) for (const k of await navigator.serviceWorker.getRegistrations()) await k.unregister();
    if (window.caches) for (const a of await caches.keys()) await caches.delete(a);
  } catch (e) { /* yine de yenile */ }
  location.reload();
}

function guncellemeAlani() {
  const sonuc = h("div", { class: "kolon" });
  const dugme = buton("Güncellemeyi denetle", "ikincil", async () => {
    dugme.mesgul(true, "Denetleniyor…");
    try {
      const yeni = await yayindakiSurum();
      if (yeni && yeni !== SURUM) {
        sonuc.replaceChildren(bant("uyari", `Yeni sürüm var: ${yeni} (şu an ${SURUM}).`), buton("Şimdi yenile", "ana", yenidenYukle, "yenile"));
      } else {
        sonuc.replaceChildren(bant("basari", "Güncelsiniz."));
      }
    } catch (e) {
      sonuc.replaceChildren(bant("hata", "Sürüm denetlenemedi. İnternet bağlantınızı kontrol edin."));
    }
    dugme.mesgul(false);
  }, "yenile");
  return h("div", { class: "kolon" }, dugme, sonuc,
    h("div", { class: "ikincil" }, "Web sürümü yayınlandığında her açılışta kendiliğinden güncellenir. Eski ekran görüyorsanız yukarıdaki düğmeyi kullanın. Android uygulamasının güncellemesi uygulamanın kendi ekranından yapılır."));
}

// ---------------------------------------------------------------- Ayarlar
function ekranAyarlar() {
  const o = durum.oturum;
  const yonetici = o.rol === "yonetici";
  const cikis = () => diyalog({
    baslik: "Oturum kapatılsın mı?", ikonAd: "cikis", metin: "Tarayıcıdaki oturum ve anahtarlar silinir. Tekrar girmek için şifreniz gerekir.",
    eylemler: [{ metin: "Oturumu kapat", tur: "tehlike", ikon: "cikis", islem: () => { O.tamCikis(); D.onbellekTemizle(); durum.oturum = null; durum.telafi = null; sifirla(() => ekranGiris()); } }, { metin: "Vazgeç", tur: "ikincil" }],
  });
  return h("div", null, ustCubuk("Ayarlar", geri),
    h("div", { class: "sayfa" },
      h("div", { class: "kart" }, h("div", { class: "satir" }, basHarf(o.ad), h("div", null, h("div", { class: "baslik-s" }, o.ad), h("div", { class: "ikincil rakam" }, "Kullanıcı adı: ", o.kullanici))),
        h("div", { class: "satir" }, h("span", { class: "cip " + (yonetici ? "ana" : "") }, ikon(yonetici ? "yonetici" : "personel-kask"), yonetici ? "Yönetici" : "Personel"))),
      h("div", { class: "kart" }, h("div", { class: "baslik-s" }, "Hakkında"), h("div", { class: "ikincil rakam" }, "FM Mesai web sürümü ", SURUM), h("div", { class: "ikincil" }, "Veriler Android uygulamasıyla aynı depoya yazılır; telefon ve web aynı kayıtları görür."), guncellemeAlani()),
      buton("Şifre değiştir", "ikincil", () => git(ekranSifreDegistir), "anahtar"),
      buton("Oturumu kapat", "tehlike", cikis, "cikis")));
}

// ---------------------------------------------------------------- başlangıç
function zamanMetni(d) {
  const p = (n) => String(n).padStart(2, "0");
  const ofs = -d.getTimezoneOffset(), a = Math.abs(ofs);
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}${ofs >= 0 ? "+" : "-"}${p(Math.floor(a / 60))}:${p(a % 60)}`;
}

async function baslat() {
  if ("serviceWorker" in navigator && (location.protocol === "https:" || location.hostname === "localhost")) {
    navigator.serviceWorker.register("sw.js").catch(() => {});
  }
  sifirla(() => yukleniyor("Oturum kontrol ediliyor…"));
  try {
    const s = await O.baslangicKontrolu();
    if (s.tur === "hazir") { durum.oturum = s.oturum; durum.cevrimdisi = s.cevrimdisi; sifirla(ekranAna); }
    else sifirla(() => ekranGiris(s.mesaj));
  } catch (e) {
    sifirla(() => ekranGiris(O.hataMetni(e)));
  }
}

baslat();
