package tr.fmmesai.app.veri

/**
 * Gömülü varsayılan FM telafi türleri (kaynak: prosedurler/HR-01_fm-telafi-turleri.md, 2026-12-11).
 * Veri deposunda `ayarlar/telafi-turleri.json` varsa o kullanılır; bu liste yalnızca yedektir.
 * Not: "AY SONU BORDRO VE PUANTAJ ÇAL." ekranda kesik görünüyordu; SAP'deki tam metinle doğrulanacak.
 */
object TelafiVarsayilan {

    val SIK = listOf(
        "ACİL DURUM NÖBETİ",
        "HAFTASONU BAKIM NÖBETİ",
        "ACİL TEKNİK BAKIM VE ONARIM",
        "GEÇİCİ/KESİN KABUL İŞLERİ",
        "PERSONEL EKSİKLİĞİ",
    )

    val TUM = listOf(
        "8 MART DÜNYA KADINLAR GÜNÜ",
        "ACİL DURUM NÖBETİ",
        "ACİL TEKNİK BAKIM VE ONARIM",
        "ANAVERİ VE RAPORLAMA",
        "ANKARAY PROJESİ SİMULASYON",
        "AY SONU BORDRO VE PUANTAJ ÇAL.",
        "BİLGİ İŞL. GÜNCELLEME ÇALIŞ.",
        "BİLGİ SİS. BAK.KUR.VERS. GÜNC.",
        "BÜTÇE ÇALIŞMASI",
        "EĞİTİM VERİLMESİ",
        "GEÇİCİ/KESİN KABUL İŞLERİ",
        "HAFTASONU BAKIM NÖBETİ",
        "İKLİM KOŞULLU - KAR ÇALIŞMASI",
        "İŞE GİRİŞ VE ÇIKIŞ İŞLEMLERİ",
        "LOJİSTİK VE TAŞIMA İŞLERİ",
        "MALZEME NAKLİ",
        "MARKA VE MÜŞTERİ ETKİNLİK",
        "METRO SİMULASYON ÇALIŞMASI",
        "MÜLAKAT ORGANİZASYON",
        "PERSONEL EKSİKLİĞİ",
        "PROJE REVİZYON İŞLERİ",
        "PROJE TASARIM ÇALIŞMASI",
        "RAPOR KULLANDIRMA",
        "RAY TEMİZLİK BAKIM-ONARIM ÇAL.",
        "REFAKAT",
        "RESMİ TATİLDE ÇALIŞMASI",
        "SEFER UZAMASI - DİĞER NEDENLİ",
        "SEFER UZAMASI - İKLİM KOŞULLU",
        "SEFER UZAMASI - MAÇ NEDENİYLE",
        "SET PROJESİ ÇALIŞMASI",
        "STOK SAYIM ÇALIŞMALARI",
        "TEKNİK ÇİZİM",
        "TOPLANTI",
        "YAZILIM GELİŞTİRME ÇALIŞMALARI",
        "YEMEK ÜRETİM HİZMETİ",
        "YENİ EKİPMAN MONTAJI VE TESTİ",
        "YENİ HATLARA TEKNİK DESTEK",
        "YILLIK İZİN KULLANDIRMA",
        "YK İMZA ÇALIŞMASI",
    )

    val VARSAYILAN = TelafiTurleri(sik = SIK, tum = TUM)
}
