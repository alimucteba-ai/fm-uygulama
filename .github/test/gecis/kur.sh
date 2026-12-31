#!/usr/bin/env bash
# src/ altındaki eski sürümün testlerini bu testle, Keystore kasasını düz bellek kasasıyla değiştirir (yalnız CI kopyasında).
set -eu
M=src/app/src/main/java/tr/fmmesai/app
T=src/app/src/test/java/tr/fmmesai/app
rm -rf src/app/src/test/java; mkdir -p "$T"
cp t/.github/test/gecis/GecisTesti.kt "$T/"
python3 - "$M" "$T" <<'P'
import re, sys
M, T = sys.argv[1:]
s = open('t/app/src/test/java/tr/fmmesai/app/SahteGitHub.kt', encoding='utf-8').read()
s = s.replace('import tr.fmmesai.app.kripto.Kasa\n', '')
s = re.sub(r'class BellekKasa : Kasa \{.*?\n\}\n', '', s, flags=re.S)
open(T + '/SahteGitHub.kt', 'w', encoding='utf-8').write(s)
y = M + '/kripto/CihazKasasi.kt'
k = open(y, encoding='utf-8').read()
arayuz = 'interface Kasa' in k
o = 'override ' if arayuz else ''
govde = f'''class CihazKasasi(context: Context){" : Kasa" if arayuz else ""} {{
    private val prefs = context.getSharedPreferences("fm_kasa", Context.MODE_PRIVATE)
    {o}fun yaz(ad: String, deger: String) {{ prefs.edit().putString(ad, deger).apply() }}
    {o}fun oku(ad: String): String? = prefs.getString(ad, null)
    {o}fun sil(ad: String) {{ prefs.edit().remove(ad).apply() }}
    {o}fun hepsiniSil() {{ prefs.edit().clear().apply() }}
}}
'''
ust = '''class KasaHatasi : Exception("x")
interface Kasa {
    fun yaz(ad: String, deger: String)
    fun oku(ad: String): String?
    fun sil(ad: String)
    fun hepsiniSil()
}
''' if arayuz else ''
open(y, 'w', encoding='utf-8').write('package tr.fmmesai.app.kripto\n\nimport android.content.Context\n\n' + ust + govde)
yeni = 'hesaplar: HesapDeposu' in open(M + '/veri/OturumYoneticisi.kt', encoding='utf-8').read()
open(T + '/Kurucu.kt', 'w', encoding='utf-8').write('''package tr.fmmesai.app

import tr.fmmesai.app.kripto.CihazKasasi
import tr.fmmesai.app.veri.*

fun oturumYoneticisi(g: GitHubIstemci, a: AyarDeposu, k: CihazKasasi, y: YerelDepo) =
    OturumYoneticisi(g, a, k, y''' + (', HesapDeposu(g)' if yeni else '') + ')\n')
P
