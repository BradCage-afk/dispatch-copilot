package com.example.dispatch.extraction;

import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.Vulnerable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Multilingual keyword lexicon: English, romanized Hindi / Kannada, Devanagari and Kannada script.
 * Latin keywords match on word boundaries; a trailing '*' allows any suffix ("burn*" matches "burning").
 * Indic-script keywords match as substrings, because case and postposition suffixes attach to the word.
 */
final class Lexicon {
    private Lexicon() {}

    static final Map<IncidentType, List<String>> TYPE = new EnumMap<>(IncidentType.class);
    static final Map<Hazard, List<String>> HAZARD = new EnumMap<>(Hazard.class);
    static final Map<Vulnerable, List<String>> VULNERABLE = new EnumMap<>(Vulnerable.class);

    static {
        TYPE.put(IncidentType.FIRE, List.of(
                "fire", "fires", "burn*", "blaze", "flame*", "on fire", "caught fire", "short circuit", "cylinder blast",
                "gas leak", "explosion", "blast",
                "aag", "aagi", "ag lagi", "ag lag gayi", "aag lag*", "jal raha", "jal rahi", "jal rahe", "jal gaya", "lapat*", "dhuan",
                "आग", "जल रह", "लपट", "धुआं", "धुआँ", "विस्फोट", "सिलेंडर",
                "benki", "bengi", "hottik*", "hothik*", "uriyuttide",
                "ಬೆಂಕಿ", "ಹೊತ್ತಿ", "ಉರಿ", "ಸ್ಫೋಟ", "ಸಿಲಿಂಡರ್"));
        TYPE.put(IncidentType.MEDICAL, List.of(
                "heart attack", "chest pain", "unconscious", "collapsed", "collapse", "faint*", "not breathing",
                "breathing problem", "breathless", "seizure*", "fits", "stroke", "pregnant", "labour", "labor pain",
                "delivery", "diabetic", "sugar low", "poison*", "overdose", "snake bite", "snakebite", "vomit*",
                "sick", "ill", "medical", "fever", "allergic",
                "behosh", "saans", "dil ka daura", "chakkar", "bimar", "beemar", "dard", "prasav", "zeher",
                "बेहोश", "सांस", "साँस", "दिल का दौरा", "बीमार", "दर्द", "प्रसव", "ज़हर", "जहर", "चक्कर",
                "usiru", "prajne*", "edenovu", "ede novu", "hrudayaghata", "kaayile", "aarogya", "heruge", "murchhe",
                "ಉಸಿರು", "ಪ್ರಜ್ಞೆ", "ಎದೆ ನೋವು", "ಹೃದಯಾಘಾತ", "ಹೆರಿಗೆ", "ಮೂರ್ಛೆ", "ಅಸ್ವಸ್ಥ", "ಕಾಯಿಲೆ", "ಹಾವು ಕಚ್ಚಿ"));
        TYPE.put(IncidentType.ACCIDENT, List.of(
                "accident", "crash*", "collid*", "collision", "hit by", "run over", "overturn*", "skid*",
                "rammed", "pile up", "pileup", "two wheeler", "lorry", "truck", "bus hit", "car hit", "bike",
                "takkar", "haadsa", "hadsa", "palat gaya", "palat gayi", "thok diya",
                "टक्कर", "हादसा", "दुर्घटना", "पलट", "एक्सीडेंट",
                "apaghata", "dikki*", "urul*",
                "ಅಪಘಾತ", "ಡಿಕ್ಕಿ", "ಉರುಳಿ", "ಆಕ್ಸಿಡೆಂಟ್", "ಬೈಕ್", "ಲಾರಿ"));
        TYPE.put(IncidentType.CRIME, List.of(
                "robbery", "robbed", "rob", "theft", "stolen", "steal*", "snatch*", "chain snatching", "burglar*",
                "break in", "broke in", "assault*", "attack*", "stab*", "shot", "shooting", "gun", "knife", "fight*",
                "beating", "harass*", "molest*", "kidnap*", "abduct*", "threat*", "mob", "riot",
                "chori", "chor", "loot", "ladai", "maar peet", "maarpeet", "chaku", "goli", "jhagda", "apharan",
                "चोरी", "चोर", "लूट", "लड़ाई", "मारपीट", "चाकू", "गोली", "झगड़ा", "अपहरण", "हमला",
                "kallatana", "kalla", "jagala", "halle", "chaaku", "dhamki",
                "ಕಳ್ಳತನ", "ಕಳ್ಳ", "ಜಗಳ", "ಹಲ್ಲೆ", "ಚಾಕು", "ದರೋಡೆ", "ಬೆದರಿಕೆ", "ಅಪಹರಣ"));
        TYPE.put(IncidentType.RESCUE, List.of(
                "trapped", "stuck", "flood*", "waterlogg*", "water logging", "water entering", "drown*",
                "building collapse*", "wall collapse*", "collapsed building", "tree fell", "tree fallen", "fell into",
                "borewell", "manhole", "lift stuck", "landslide", "submerged", "rescue",
                "phas gaye", "phase hue", "fanse", "fas gaye", "phas*", "paani bhar", "doob", "deewar gir", "ped gir",
                "फंसे", "फँसे", "बाढ़", "पानी भर", "डूब", "दीवार गिर", "पेड़ गिर", "मलबे",
                "sikkihak*", "sikki*", "pravaha", "neeru nugg*", "mulug*", "kusid*", "mara biddide",
                "ಸಿಕ್ಕಿ", "ಪ್ರವಾಹ", "ನೀರು ನುಗ್ಗ", "ಮುಳುಗ", "ಕುಸಿ", "ಮರ ಬಿದ್ದ", "ನೆರೆ"));
        TYPE.put(IncidentType.OTHER, List.of(
                "noise", "stray", "power cut", "suspicious", "lost child", "missing", "nuisance"));

        HAZARD.put(Hazard.FIRE, List.of("fire", "burn*", "blaze", "flame*", "aag", "ag lagi", "आग", "लपट", "benki", "ಬೆಂಕಿ", "ಉರಿ"));
        HAZARD.put(Hazard.SMOKE, List.of("smoke", "smoky", "fumes", "dhuan", "dhuaan", "धुआं", "धुआँ", "hoge", "ಹೊಗೆ"));
        HAZARD.put(Hazard.TRAPPED, List.of("trapped", "stuck", "can't get out", "cannot get out", "locked inside",
                "phas*", "fanse", "fas gaye", "फंस", "फँस", "sikki*", "ಸಿಕ್ಕಿ", "ಸಿಲುಕಿ", "siluk*"));
        HAZARD.put(Hazard.BLEEDING, List.of("bleed*", "blood", "khoon", "khun", "खून", "रक्त", "rakta", "raktha", "ರಕ್ತ"));
        HAZARD.put(Hazard.UNCONSCIOUS, List.of("unconscious", "not responding", "unresponsive", "fainted", "not breathing",
                "passed out", "behosh", "बेहोश", "hosh nahi", "prajne illa*", "prajneyilla*", "prajne tappi*", "ಪ್ರಜ್ಞೆ", "ಮೂರ್ಛೆ"));
        HAZARD.put(Hazard.FLOODING, List.of("flood*", "waterlogg*", "water entering", "water level", "submerged",
                "paani bhar", "बाढ़", "पानी भर", "pravaha", "neeru nugg*", "ಪ್ರವಾಹ", "ನೀರು ನುಗ್ಗ", "ನೆರೆ"));
        HAZARD.put(Hazard.WEAPON, List.of("knife", "gun", "pistol", "sword", "rod", "machete", "weapon*", "stab*",
                "chaku", "goli", "talwar", "चाकू", "गोली", "तलवार", "बंदूक", "chaaku", "ಚಾಕು", "ಬಂದೂಕು", "ಮಚ್ಚು", "machchu"));

        VULNERABLE.put(Vulnerable.CHILD, List.of("child", "children", "kid", "kids", "baby", "babies", "infant",
                "toddler", "boy", "girl", "school", "student*", "bachcha", "bachche", "bacha", "bachi", "बच्च",
                "बच्ची", "magu", "makkalu", "ಮಗು", "ಮಕ್ಕಳು", "ಹುಡುಗ"));
        VULNERABLE.put(Vulnerable.ELDERLY, List.of("old man", "old woman", "old lady", "elderly", "aged", "senior citizen",
                "grandmother", "grandfather", "grandma", "grandpa", "dadi", "nani", "dada", "buzurg", "budhe", "बुजुर्ग",
                "बूढ़", "दादी", "नानी", "ajji", "ajja", "ಅಜ್ಜಿ", "ಅಜ್ಜ", "ವೃದ್ಧ", "vruddha"));
        VULNERABLE.put(Vulnerable.PREGNANT, List.of("pregnant", "labour", "labor pain", "expecting mother", "garbhvati",
                "garbhavati", "गर्भवती", "प्रसव", "garbhini", "ಗರ್ಭಿಣಿ", "ಹೆರಿಗೆ"));
    }

    /** Words that make an incident more severe. */
    static final List<String> INTENSIFIERS = List.of(
            "serious*", "critical", "severe", "badly", "massive", "huge", "big fire", "spreading", "spread*", "dying",
            "dead", "died", "death", "many", "lots of", "urgent", "emergency", "hurry", "jaldi", "immediately",
            "gambhir", "bahut", "bahut zyada", "fail rahi", "fail raha", "mar gaya", "maut",
            "गंभीर", "बहुत", "फैल", "मौत", "जल्दी", "तुरंत",
            "tumba", "thumba", "gambhira", "harad*", "saavu", "bega", "turtu",
            "ಗಂಭೀರ", "ತುಂಬಾ", "ಹರಡ", "ಸಾವು", "ಬೇಗ", "ತುರ್ತು");

    /** Words that make an incident less severe. */
    static final List<String> DIMINISHERS = List.of(
            "minor", "small", "slight*", "no injur*", "nobody hurt", "no one hurt", "not serious", "under control",
            "chhota", "chota", "thoda", "halka", "छोटा", "थोड़ा", "हल्का",
            "swalpa", "sanna", "ಸ್ವಲ್ಪ", "ಸಣ್ಣ");

    /** Nouns that a count can attach to ("3 people", "paanch log", "ಮೂರು ಜನ"). */
    static final List<String> PEOPLE_NOUNS = List.of(
            "people", "persons", "person", "men", "women", "injured", "victims", "passengers", "workers", "students",
            "children", "kids", "members", "families", "family", "residents", "labourers", "guys",
            "log", "logon", "aadmi", "admi", "aurat", "ghayal", "लोग", "आदमी", "घायल", "व्यक्ति",
            "jana", "janaru", "ಜನ", "ಮಂದಿ", "mandi", "gayalu", "ಗಾಯಾಳು");

    static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
            Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4),
            Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8),
            Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("dozen", 12), Map.entry("twenty", 20),
            Map.entry("ek", 1), Map.entry("do", 2), Map.entry("teen", 3), Map.entry("char", 4), Map.entry("chaar", 4),
            Map.entry("paanch", 5), Map.entry("panch", 5), Map.entry("chhe", 6), Map.entry("saat", 7),
            Map.entry("aath", 8), Map.entry("nau", 9), Map.entry("das", 10), Map.entry("bees", 20),
            Map.entry("एक", 1), Map.entry("दो", 2), Map.entry("तीन", 3), Map.entry("चार", 4), Map.entry("पांच", 5),
            Map.entry("पाँच", 5), Map.entry("छह", 6), Map.entry("सात", 7), Map.entry("आठ", 8), Map.entry("दस", 10),
            Map.entry("ondu", 1), Map.entry("obba", 1), Map.entry("eradu", 2), Map.entry("ibbaru", 2),
            Map.entry("mooru", 3), Map.entry("muru", 3), Map.entry("mooru jana", 3), Map.entry("naalku", 4),
            Map.entry("nalku", 4), Map.entry("aidu", 5), Map.entry("aaru", 6), Map.entry("hattu", 10),
            Map.entry("ಒಂದು", 1), Map.entry("ಒಬ್ಬ", 1), Map.entry("ಎರಡು", 2), Map.entry("ಇಬ್ಬರು", 2), Map.entry("ಮೂರು", 3),
            Map.entry("ನಾಲ್ಕು", 4), Map.entry("ಐದು", 5), Map.entry("ಆರು", 6), Map.entry("ಹತ್ತು", 10));

    /** Quantifiers meaning "a lot of people". */
    static final List<String> MANY_PEOPLE = List.of("many people", "lots of people", "several people", "crowd",
            "bahut log", "kai log", "bahut saare", "बहुत लोग", "कई लोग", "tumba jana", "thumba jana", "ತುಂಬಾ ಜನ",
            "ಹಲವು ಜನ", "ಹಲವರು");

    /** Plural people words without a count ("people trapped", "log phase hain", "ಜನ ಸಿಕ್ಕಿ"): assume a few. */
    static final List<String> SOME_PEOPLE = List.of("people", "persons", "residents", "passengers", "workers",
            "labourers", "students", "children", "kids", "families", "log", "logon", "लोग", "jana", "janaru", "ಜನ",
            "ಮಕ್ಕಳು", "makkalu", "bachche", "बच्चे");

    /** Words implying a single person. */
    static final List<String> ONE_PERSON = List.of("someone", "somebody", "a man", "a woman", "a person", "a boy",
            "a girl", "my father", "my mother", "my wife", "my husband", "old man", "old lady", "ek aadmi",
            "ek ladka", "ek aurat", "koi", "एक आदमी", "एक व्यक्ति", "obba", "ಒಬ್ಬ", "ಒಬ್ಬರು");

    /**
     * Relation markers that introduce or close a location phrase. English markers come before the place;
     * Hindi and Kannada postpositions come after it.
     */
    static final List<String> PREFIX_MARKERS = List.of("in front of", "next to", "opposite to", "opposite", "opp",
            "behind", "beside", "near", "nr", "close to", "at", "in", "on", "outside", "inside");

    static final List<String> SUFFIX_MARKERS = List.of(
            "ke saamne", "ke samne", "ke paas", "ke pas", "ke peeche", "ke piche", "ke bagal", "ke nazdeek",
            "के सामने", "के पास", "के पीछे", "के बगल", "के नजदीक", "mein", "me", "par", "pe", "में", "पर",
            "hattira", "hatra", "munde", "edurugade", "eduru", "hinde", "pakka", "bali", "alli", "nalli",
            "ಹತ್ತಿರ", "ಮುಂದೆ", "ಎದುರು", "ಹಿಂದೆ", "ಪಕ್ಕ", "ಬಳಿ");

    /** Tokens that never belong to a place name. */
    static final List<String> STOP = List.of("the", "a", "an", "please", "pls", "plz", "help", "hurry", "quick",
            "fast", "and", "there", "here", "is", "are", "was", "has", "have", "with", "someone", "people", "send",
            "ambulance", "come", "urgent", "now", "sir", "madam", "bhai", "jaldi", "hai", "ho",
            "raha", "rahi", "gaya", "gayi", "koi", "ek", "aap", "please", "guru", "saar", "banni", "bega", "ide",
            "aagide", "my", "our", "of", "to", "from", "it", "this", "that", "very", "big", "huge", "where");
}
