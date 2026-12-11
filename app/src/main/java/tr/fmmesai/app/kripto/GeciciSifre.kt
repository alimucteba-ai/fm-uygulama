package tr.fmmesai.app.kripto

/**
 * Geçici şifrenin üretildiği TEK yer (TASARIM §3, proje yöneticisi kuralı 2026-12-11).
 * Şimdilik geçici şifre = sicil no (kullanıcı adı). Karar değişirse (ör. 10 karakterlik rastgele kod)
 * yalnızca uret() değişir; doğrulama, girilen şifre + biber ile kaydın AES-GCM çözümüyle yapılır
 * (girişte "şifre == sicil" gibi bir ön kontrol yoktur). PC'deki gecici_sifre_uret ile aynı olmalı.
 */
object GeciciSifre {

    /**
     * Geçici şifreyi üretir. Şimdilik normalize edilmiş sicil döner: trim + küçük harf, tamamı rakamsa
     * baştaki sıfırlar atılır ("009459" → "9459"); PC'deki gecici_sifre_uret ile aynı.
     */
    fun uret(sicil: String): String {
        val s = FmKripto.kullaniciAdiNormal(sicil)
        return if (s.isNotEmpty() && s.all { it in '0'..'9' }) s.trimStart('0').ifEmpty { "0" } else s
    }
}
