package tr.fmmesai.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import tr.fmmesai.app.kripto.FmKripto
import tr.fmmesai.app.kripto.KriptoHatasi
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime

class KriptoTest {

    private val simdi: OffsetDateTime = OffsetDateTime.parse("2026-12-11T12:00:00+03:00")

    private fun hexBayt(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun pbkdf2_rfc7914_vektoru() {
        val dk = FmKripto.pbkdf2Sha256("passwd".toByteArray(), "salt".toByteArray(), 1, 64)
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            FmKripto.hex(dk),
        )
    }

    @Test
    fun pbkdf2_4096_iterasyon() {
        val dk = FmKripto.pbkdf2Sha256("password".toByteArray(), "salt".toByteArray(), 4096, 32)
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", FmKripto.hex(dk))
    }

    @Test
    fun pbkdf2_turkce_sifre_utf8() {
        // Python: hashlib.pbkdf2_hmac('sha256', 'şifre123'.encode(), b'0123456789abcdef', 1000, 32)
        val dk = FmKripto.sifredenAnahtar("şifre123", "0123456789abcdef".toByteArray(), 1000)
        assertEquals("0265d6ad97837d7f463529ed37ea1f7d372ba779e2ff1d7fa3351ee97e4c2583", FmKripto.hex(dk))
    }

    @Test
    fun kullanici_hash_normallestirir() {
        val beklenen = "ea126e513ed99d731c6283cb3f5eac6eec22fc7ae1fab29973c59509c6831fda" // sha256("fm:ali.veli")
        assertEquals(beklenen, FmKripto.kullaniciHash("ali.veli"))
        assertEquals(beklenen, FmKripto.kullaniciHash("  ALI.Veli \n"))
    }

    @Test
    fun aes_gcm_gidis_donus() {
        val k = ByteArray(32) { it.toByte() }
        val iv = ByteArray(12) { (it + 1).toByte() }
        val duz = "{\"token\":\"x\"}".toByteArray()
        val ct = FmKripto.aesGcmSifrele(k, iv, duz)
        assertEquals(duz.size + 16, ct.size)
        assertArrayEquals(duz, FmKripto.aesGcmCoz(k, iv, ct))
    }

    // Python (cryptography AESGCM) ile üretilmiş sahte veri: kullanıcı ali.veli, şifre "Şifre-123", iter 1000.
    private val ornekKullanicilar = """{"surum": 1, "kullanicilar": [{"h": "0000000000000000000000000000000000000000000000000000000000000000", "salt": "AAAAAAAAAAAAAAAAAAAAAA==", "iter": 1000, "iv": "AAAAAAAAAAAAAAAA", "ct": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=="}, {"h": "ea126e513ed99d731c6283cb3f5eac6eec22fc7ae1fab29973c59509c6831fda", "salt": "AAECAwQFBgcICQoLDA0ODw==", "iter": 1000, "iv": "ZGVmZ2hpamtsbW5v", "ct": "z+o6Umt4TSXtKMXRvF6zzU82MzteJt4QjGoyyeAulSiX7y8wJ9HT6mbe2yVs5g2GzVX5qW86w/lDX2HNqqnIQ60JuvWwhvPvPcaRDqNWanXSwB3NOKcYZg99WLhZ1eaWIX9+gvSlHkhHnNYTQLHPyCVOxaMmr8qK3hmWVOuaASyfvUc="}]}"""
    private val ornekErisim = """{"surum": 1, "iv": "yMnKy8zNzs/Q0dLT", "ct": "3mvajdgzzOBkv6GKiwxtofObQx+lrSy0DqEH1ulRE90HH0qTvg9S/qH9L+DdBi/Y1L9suUNXWTtTfzoYQaXqqKpOIfhPkew+VJg="}"""

    @Test
    fun python_ile_uretilmis_giris_cozulur() {
        // v1 kaydı (meta yok): ad/rol ct'den okunur.
        val c = FmKripto.girisCoz(ornekKullanicilar, ornekErisim, " Ali.Veli ", "Şifre-123", "", simdi)
        assertEquals("ali.veli", c.kullanici)
        assertEquals("Ali Veli", c.ad)
        assertEquals("yonetici", c.rol)
        assertEquals(false, c.gecici)
        assertArrayEquals(ByteArray(32) { (it + 32).toByte() }, c.anahtar)
        assertEquals("github_pat_TEST", c.erisim.token)
        assertEquals("ornek/fm-veri", c.erisim.veriRepo)
    }

    @Test
    fun yanlis_sifre_reddedilir() {
        try {
            FmKripto.girisCoz(ornekKullanicilar, ornekErisim, "ali.veli", "yanlis", "", simdi)
            fail("Yanlış şifre kabul edildi")
        } catch (e: KriptoHatasi) {
            assertEquals("Kullanıcı adı veya şifre hatalı", e.message)
        }
    }

    @Test
    fun bilinmeyen_kullanici_reddedilir() {
        try {
            FmKripto.girisCoz(ornekKullanicilar, ornekErisim, "yok.boyle", "Şifre-123", "", simdi)
            fail("Bilinmeyen kullanıcı kabul edildi")
        } catch (e: KriptoHatasi) {
            assertEquals("Kullanıcı adı veya şifre hatalı", e.message)
        }
    }

    /**
     * PC script'inin (scriptler/fm-app) ürettiği test vektörü: app/src/test/resources/test-vektor.json
     * Biçim: {"kullanici","sifre","kullanicilar": <kullanicilar.json>, "erisim": <erisim.enc>,
     *         "beklenen": {"rol","ad","token","veri_repo"}}. Dosya yoksa test atlanır.
     */
    @Test
    fun pc_test_vektoru_cozulur() {
        val kaynak = javaClass.classLoader?.getResource("test-vektor.json")
        assumeTrue("test-vektor.json yok; test atlandı", kaynak != null)
        val metin = String(kaynak!!.readBytes(), StandardCharsets.UTF_8).removePrefix("﻿")
        val kok = Json.parseToJsonElement(metin).jsonObject

        fun icerik(e: JsonElement?): String {
            assertNotNull(e)
            return if (e is JsonPrimitive && e.isString) e.content else e.toString()
        }
        fun alan(o: JsonObject, ad: String): String = (o[ad] as? JsonPrimitive)?.contentOrNull
            ?: throw AssertionError("test-vektor.json: '$ad' alanı yok")

        val c = FmKripto.girisCoz(
            kullanicilarJson = icerik(kok["kullanicilar"]),
            erisimJson = icerik(kok["erisim"]),
            kullaniciAdi = alan(kok, "kullanici"),
            sifre = alan(kok, "sifre"),
            biber = "",
            simdi = simdi,
        )
        val beklenen = kok["beklenen"]?.jsonObject ?: throw AssertionError("test-vektor.json: 'beklenen' yok")
        assertEquals(alan(beklenen, "rol"), c.rol)
        assertEquals(alan(beklenen, "ad"), c.ad)
        assertEquals(alan(beklenen, "token"), c.erisim.token)
        assertEquals(alan(beklenen, "veri_repo"), c.erisim.veriRepo)
        assertEquals(FmKripto.kullaniciAdiNormal(alan(kok, "kullanici")), c.kullanici)
    }

    @Test
    fun hex_donusumu() {
        assertEquals("00ff10", FmKripto.hex(hexBayt("00ff10")))
    }
}
