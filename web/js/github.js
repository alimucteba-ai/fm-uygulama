// FM Mesai web: GitHub erişimi (GitHubIstemci.kt'nin karşılığı). Raw + Contents API + Git Data API.
import { b64, b64Coz } from "./kripto.js";

const API = "https://api.github.com";
const TE = new TextEncoder();
const TD = new TextDecoder("utf-8");

export class HttpHatasi extends Error {
  constructor(kod, mesaj) {
    super(mesaj);
    this.kod = kod;
  }
}
/** Contents API'de sha uyuşmazlığı (409) veya geçersiz istek (422): yeniden oku-birleştir-yeniden dene. */
export class CakismaHatasi extends HttpHatasi {
  constructor(kod) {
    super(kod, `Dosya başka bir cihazda değişmiş (${kod})`);
  }
}
/** Ağ yok / istek gönderilemedi (fetch TypeError). */
export class AgHatasi extends Error {
  constructor() {
    super("İnternet bağlantısı yok");
  }
}

const COMMIT_KIMLIGI = { name: "FM Mesai", email: "fm-mesai@users.noreply.github.com" };

function hataMesaji(kod, govde) {
  if (kod === 409 || kod === 422) return new CakismaHatasi(kod);
  let ek = "";
  try {
    const m = JSON.parse(govde)?.message;
    if (m) ek = `: ${m}`;
  } catch (e) {
    /* gövde JSON değil */
  }
  const mesaj =
    kod === 401 ? "GitHub yetkisi reddedildi (401). Erişim anahtarının süresi dolmuş olabilir; sayfayı yenileyin veya yöneticinize başvurun."
    : kod === 403 ? `GitHub erişimi reddedildi (403)${ek}`
    : kod === 404 ? "GitHub'da bulunamadı (404)"
    : `GitHub hatası (${kod})${ek}`;
  return new HttpHatasi(kod, mesaj);
}

async function istek(url, { token = null, accept = "application/vnd.github+json", yontem = "GET", govde = null } = {}) {
  const basliklar = { Accept: accept, "X-GitHub-Api-Version": "2022-11-28" };
  if (token) basliklar.Authorization = `Bearer ${token}`;
  if (govde !== null) basliklar["Content-Type"] = "application/json; charset=utf-8";
  try {
    return await fetch(url, { method: yontem, headers: basliklar, body: govde === null ? undefined : JSON.stringify(govde), cache: "no-store", referrerPolicy: "no-referrer" });
  } catch (e) {
    throw new AgHatasi();
  }
}

async function metinOku(y) {
  return y.text();
}

const repoUrl = (repo, yol) => `${API}/repos/${repo}/contents/${yol.replace(/^\/+/, "").split("/").map(encodeURIComponent).join("/")}`;

/** Herkese açık depodan ham dosya (raw.githubusercontent.com, token'sız). Yoksa null. */
export async function acikDosya(repo, yol) {
  let y;
  try {
    y = await fetch(`https://raw.githubusercontent.com/${repo}/main/${yol.replace(/^\/+/, "")}?t=${Date.now()}`, { cache: "no-store", referrerPolicy: "no-referrer" });
  } catch (e) {
    throw new AgHatasi();
  }
  const g = await metinOku(y);
  if (y.status === 404) return null;
  if (!y.ok) throw hataMesaji(y.status, g);
  return g;
}

/** Contents API ile ham içerik (raw önbelleği gecikirse). token null ise kimliksiz. ref → o commit'teki içerik. Yoksa null. */
export async function apiHamDosya(repo, yol, token, ref = null) {
  const url = repoUrl(repo, yol) + (ref ? `?ref=${ref}` : "");
  const y = await istek(url, { token, accept: "application/vnd.github.raw+json" });
  const g = await metinOku(y);
  if (y.status === 404) return null;
  if (!y.ok) throw hataMesaji(y.status, g);
  return g;
}

// ---------------------------------------------------------------- Git Data API (fm-ayar, §3.5)
const gitUrl = (repo, yol) => `${API}/repos/${repo}/git/${yol}`;

async function gitIstek(token, url, yontem, govde) {
  const y = await istek(url, { token, yontem, govde });
  const g = await metinOku(y);
  if (!y.ok) throw hataMesaji(y.status, g);
  try {
    return JSON.parse(g || "{}");
  } catch (e) {
    return {};
  }
}

export async function anaDalSha(token, repo) {
  const r = await gitIstek(token, gitUrl(repo, "ref/heads/main"), "GET", null);
  if (!r?.object?.sha) throw new HttpHatasi(0, "Ayar deposunda main dalı okunamadı");
  return r.object.sha;
}

export async function commitAgaci(token, repo, commitSha) {
  const r = await gitIstek(token, gitUrl(repo, `commits/${commitSha}`), "GET", null);
  if (!r?.tree?.sha) throw new HttpHatasi(0, "Ayar deposunda commit ağacı okunamadı");
  return r.tree.sha;
}

/**
 * Tek commit'lik geçmişle yazar: blob → ağaç (base_tree ile diğer dosyalar korunur) → commit (parents: []) →
 * ref'i yeniden okur; değişmemişse PATCH force. Ref değişmişse CakismaHatasi (çağıran baştan tekrar eder).
 * dosyalar: { yol: icerikMetni }
 */
export async function tekCommitYaz(token, repo, beklenenSha, agacSha, dosyalar, mesaj) {
  const girdiler = [];
  for (const [yol, icerik] of Object.entries(dosyalar)) {
    const blob = await gitIstek(token, gitUrl(repo, "blobs"), "POST", { content: b64(TE.encode(icerik)), encoding: "base64" });
    if (!blob.sha) throw new HttpHatasi(0, "Blob oluşturulamadı");
    girdiler.push({ path: yol, mode: "100644", type: "blob", sha: blob.sha });
  }
  const agac = await gitIstek(token, gitUrl(repo, "trees"), "POST", { base_tree: agacSha, tree: girdiler });
  if (!agac.sha) throw new HttpHatasi(0, "Ağaç oluşturulamadı");
  const commit = await gitIstek(token, gitUrl(repo, "commits"), "POST", {
    message: mesaj, tree: agac.sha, parents: [], author: COMMIT_KIMLIGI, committer: COMMIT_KIMLIGI,
  });
  if (!commit.sha) throw new HttpHatasi(0, "Commit oluşturulamadı");
  if ((await anaDalSha(token, repo)) !== beklenenSha) throw new CakismaHatasi(409);
  await gitIstek(token, gitUrl(repo, "refs/heads/main"), "PATCH", { sha: commit.sha, force: true });
  return commit.sha;
}

// ---------------------------------------------------------------- özel depo (fm-veri)
/** Dosyayı okur → {icerik, sha}; yoksa null. */
export async function dosyaOku(token, repo, yol) {
  const url = repoUrl(repo, yol);
  const y = await istek(url, { token });
  const g = await metinOku(y);
  if (y.status === 404) return null;
  if (!y.ok) throw hataMesaji(y.status, g);
  const kok = JSON.parse(g);
  if (Array.isArray(kok)) throw new HttpHatasi(y.status, `Beklenmeyen yanıt: ${yol} bir klasör`);
  if (kok.encoding === "base64" && kok.content) return { icerik: TD.decode(b64Coz(kok.content)), sha: kok.sha };
  // 1 MB üstü dosyalarda içerik gelmez; ham içerik ayrıca istenir.
  const ham = await istek(url, { token, accept: "application/vnd.github.raw+json" });
  const hg = await metinOku(ham);
  if (!ham.ok) throw hataMesaji(ham.status, hg);
  return { icerik: hg, sha: kok.sha };
}

/** Dosyayı yazar (yeni dosyada sha=null). Yeni sha döner. 409/422 → CakismaHatasi. */
export async function dosyaYaz(token, repo, yol, icerik, sha, mesaj) {
  const govde = { message: mesaj, content: b64(TE.encode(icerik)), author: COMMIT_KIMLIGI, committer: COMMIT_KIMLIGI };
  if (sha) govde.sha = sha;
  const y = await istek(repoUrl(repo, yol), { token, yontem: "PUT", govde });
  const g = await metinOku(y);
  if (!y.ok) throw hataMesaji(y.status, g);
  try {
    return JSON.parse(g)?.content?.sha ?? "";
  } catch (e) {
    return "";
  }
}

/** Klasördeki .json dosyalarının yolları. Klasör yoksa boş liste. */
export async function klasorListele(token, repo, yol) {
  const y = await istek(repoUrl(repo, yol), { token });
  const g = await metinOku(y);
  if (y.status === 404) return [];
  if (!y.ok) throw hataMesaji(y.status, g);
  const dizi = JSON.parse(g);
  if (!Array.isArray(dizi)) return [];
  return dizi.filter((e) => e.type === "file" && typeof e.path === "string" && e.path.endsWith(".json")).map((e) => e.path);
}

/** Deponun tüm ağacı tek istekte (git/trees/main?recursive=1) — yalnız dosya (blob) girdileri [{yol, sha}]. Boş depo → []. */
export async function agacListele(token, repo) {
  const y = await istek(`${API}/repos/${repo}/git/trees/main?recursive=1`, { token });
  const g = await metinOku(y);
  if (y.status === 404 || y.status === 409) return [];
  if (!y.ok) throw hataMesaji(y.status, g);
  const kok = JSON.parse(g);
  return (kok.tree || []).filter((e) => e.type === "blob" && e.path && e.sha).map((e) => ({ yol: e.path, sha: e.sha }));
}

/** Blob içeriği (git/blobs/{sha}, ham). */
export async function blobOku(token, repo, sha) {
  const y = await istek(`${API}/repos/${repo}/git/blobs/${sha}`, { token, accept: "application/vnd.github.raw+json" });
  const g = await metinOku(y);
  if (!y.ok) throw hataMesaji(y.status, g);
  return g;
}
