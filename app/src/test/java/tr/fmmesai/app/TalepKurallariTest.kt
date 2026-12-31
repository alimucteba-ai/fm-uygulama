package tr.fmmesai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tr.fmmesai.app.kripto.HesapKripto
import tr.fmmesai.app.veri.FmKurallari
import tr.fmmesai.app.veri.KisiselKayit
import tr.fmmesai.app.veri.KisiselKurallari
import tr.fmmesai.app.veri.TalepKurallari
import java.time.LocalDate

class TalepKurallariTest {

    @Test
    fun `ay siniri`() {
        fun h(t: String, b: String) = TalepKurallari.ayHatasi(t, LocalDate.parse(b))
        assertNull(h("2026-08-31", "2026-08-31"))
        assertNull(h("2026-08-01", "2026-08-31"))
        assertNotNull("31'inde başlayan gece mesaisi ayın 1'inde geçmiş aydır", h("2026-08-31", "2026-09-01"))
        assertNotNull(h("2026-09-02", "2026-09-01"))
        assertNotNull("yıl farkı", h("2025-08-31", "2026-08-31"))
        assertNotNull(h("2026-12-31", "2027-01-01"))
        assertNotNull(h("", "2026-08-31"))
        assertNotNull(h("2026-02-30", "2026-02-28"))
    }

    @Test
    fun `aylik dagilim yalniz kendi aylari`() {
        fun k(t: String, dk: Int) = KisiselKayit(t, "M2", t, "17:00", "19:00", false, dk, "x", "y", "z")
        val d = KisiselKurallari.aylikDagilim(listOf(k("2026-01-05", 120), k("2026-01-31", 60), k("2026-12-01", 30)))
        assertEquals(12, d.size)
        assertEquals(2 to 180, d[0])
        assertEquals(0 to 0, d[1])
        assertEquals(1 to 30, d[11])
    }

    @Test
    fun `zarf boyu icerigi ele vermez`() {
        val kp = HesapKripto.yeniKp()
        val az = HesapKripto.zarfla(kp, "k/a/2026.json", "{}")
        val cok = HesapKripto.zarfla(kp, "k/a/2026.json", "{" + "ş".repeat(500) + "}")
        assertEquals(az.length, cok.length)
        assertEquals("{}", HesapKripto.zarfAc(kp, "k/a/2026.json", az)!!.trim())
        assertNull(HesapKripto.zarfAc(HesapKripto.yeniKp(), "k/a/2026.json", az))
        assertNull(HesapKripto.zarfAc(kp, "k/b/2026.json", az))
        assertEquals(32, HesapKripto.yeniPid().length)
        assertEquals("2026-08", FmKurallari.ay("2026-08-31"))
    }
}
