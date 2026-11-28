package com.example.dispatch.extraction;

import com.example.dispatch.domain.LanguageInfo;

import java.util.Set;

/** Script counting plus marker words for romanized Hindi and Kannada. */
public final class LanguageDetector {
    private static final Set<String> HI = Set.of("hai", "hain", "nahi", "nahin", "ke", "ka", "ki", "ko", "mein", "me",
            "paas", "aag", "log", "bhai", "jaldi", "raha", "rahi", "rahe", "gaya", "gayi", "kya", "koi", "bahut", "hua",
            "hui", "ho", "se", "aur", "yahan", "wahan", "lagi", "samne", "saamne", "peeche", "bachao", "madad", "bhejo",
            "karo", "ek", "do", "teen", "par", "pe", "abhi", "kripya", "jal", "ghayal", "behosh", "takkar", "chori",
            "hamare", "mera", "meri", "unka", "phas", "gaye", "paani", "bhar", "ladai");
    private static final Set<String> KN = Set.of("ide", "alli", "hattira", "beku", "illa", "banni", "jana", "swalpa",
            "bega", "aagide", "ondu", "guru", "maadi", "enu", "yaaru", "hogide", "biddide", "nodi", "saar", "sir",
            "benki", "nalli", "dalli", "munde", "hinde", "pakka", "bali", "kallatana", "apaghata", "neeru", "mane",
            "magu", "ajji", "ajja", "tumba", "thumba", "sikki", "eradu", "mooru", "ibbaru", "obba", "kalisi",
            "kalsi", "hattiraa", "agide", "ಬನ್ನಿ", "ide.");
    private static final Set<String> EN = Set.of("the", "is", "are", "near", "there", "please", "help", "people",
            "fire", "accident", "someone", "and", "in", "on", "at", "of", "a", "an", "send", "ambulance", "police",
            "injured", "trapped", "road", "junction", "opposite", "behind", "with", "has", "have", "my", "hurry",
            "bleeding", "unconscious", "lady", "man", "woman", "child", "car", "bike", "bus", "building", "metro");

    public LanguageInfo detect(String text) {
        int dev = 0, kan = 0, lat = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 'ऀ' && ch <= 'ॿ') dev++;
            else if (ch >= 'ಀ' && ch <= '೿') kan++;
            else if (Text.isLatin(ch)) lat++;
        }
        int total = Math.max(1, dev + kan + lat);
        int hi = 0, kn = 0, en = 0;
        for (Text.Token t : Text.tokens(Text.lower(text))) {
            if (HI.contains(t.text())) hi++;
            if (KN.contains(t.text()) || t.text().endsWith("alli") || t.text().endsWith("ide")) kn++;
            if (EN.contains(t.text())) en++;
        }
        double fDev = dev / (double) total, fKan = kan / (double) total, fLat = lat / (double) total;

        if (fKan >= 0.2 || fDev >= 0.2) {
            String primary = fKan >= fDev ? "kn" : "hi";
            boolean mixedScript = fLat >= 0.2;
            String script = mixedScript ? "Mixed" : (primary.equals("kn") ? "Kannada" : "Devanagari");
            return new LanguageInfo(primary, script, mixedScript && en > 0);
        }
        // Latin script: decide between English, romanized Hindi and romanized Kannada.
        if (hi == 0 && kn == 0) return new LanguageInfo("en", "Latin", false);
        String primary = kn > hi ? "kn" : "hi";
        int native_ = Math.max(hi, kn);
        boolean mixed = en >= 2 && native_ >= 1;
        if (!mixed && en > native_ * 2) return new LanguageInfo("en", "Latin", false);
        return new LanguageInfo(primary, "Latin", mixed);
    }
}
