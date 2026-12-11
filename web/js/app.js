// FM Mesai web — arayüz (Aşama 1): giriş, yeni şifre, ana ekran, yerleşke yetkisi, FM girişi, Kayıtlarım, Ayarlar.
// Görünüm: Yön B (fm-tasarim-v3). Tüm kullanıcı verisi textContent ile yazılır (innerHTML yalnız statik ikonlar için).
import { SURUM } from "../config.js";
import { IKONLAR, HAT_ROZETLERI } from "./ikonlar.js";
import * as O from "./oturum.js";
import * as D from "./depo.js";
import * as R from "./kurallar.js";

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

// ---------------------------------------------------------------- Ayarlar
function ekranAyarlar() {
  const o = durum.oturum;
  const yonetici = o.rol === "yonetici";
  const cikis = () => diyalog({
    baslik: "Oturum kapatılsın mı?", ikonAd: "cikis", metin: "Tarayıcıdaki oturum ve anahtarlar silinir. Tekrar girmek için şifreniz gerekir.",
    eylemler: [{ metin: "Oturumu kapat", tur: "tehlike", ikon: "cikis", islem: () => { O.tamCikis(); durum.oturum = null; durum.telafi = null; sifirla(() => ekranGiris()); } }, { metin: "Vazgeç", tur: "ikincil" }],
  });
  return h("div", null, ustCubuk("Ayarlar", geri),
    h("div", { class: "sayfa" },
      h("div", { class: "kart" }, h("div", { class: "satir" }, basHarf(o.ad), h("div", null, h("div", { class: "baslik-s" }, o.ad), h("div", { class: "ikincil rakam" }, "Kullanıcı adı: ", o.kullanici))),
        h("div", { class: "satir" }, h("span", { class: "cip " + (yonetici ? "ana" : "") }, ikon(yonetici ? "yonetici" : "personel-kask"), yonetici ? "Yönetici" : "Personel"))),
      h("div", { class: "kart" }, h("div", { class: "baslik-s" }, "Hakkında"), h("div", { class: "ikincil rakam" }, "FM Mesai web sürümü ", SURUM), h("div", { class: "ikincil" }, "Veriler Android uygulamasıyla aynı depoya yazılır; telefon ve web aynı kayıtları görür.")),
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
