#!/usr/bin/env python3
"""Synthetic labeled emergency calls for Bengaluru: English, Hindi (Devanagari and romanized), Kannada (script and
romanized), and code-mixed Hinglish / Kanglish.

THE DATA IS SYNTHETIC. Calls are composed from hand-written phrase banks with random noise. They are useful for
comparing models and for catching regressions, but they do not reflect the true distribution of real calls (real
callers ramble, interrupt themselves, misreport, and use far more varied vocabulary). Any accuracy measured on this
data is an upper bound on what to expect on real calls.

Leakage control: every phrase bank is split 80/20 with a fixed seed. Train and validation use only the 80% part;
the held-out test set uses only the 20% part for type cues, so test accuracy measures generalization to unseen
wording, not memorized templates. Splits also use separate random seeds.

Output: ml/data/{train,val,test}.jsonl with fields text, type, severity, people, hazards, lang, place.
"""
import json, random, pathlib, argparse

ROOT = pathlib.Path(__file__).resolve().parent
PLACES = json.loads((ROOT.parent / "src/main/resources/data/bengaluru_places.json").read_text())["places"]
LANGS = ["en", "hi-Latn", "hi-Deva", "kn-Latn", "kn-Knda", "hinglish", "kanglish"]
TYPES = ["FIRE", "MEDICAL", "ACCIDENT", "CRIME", "RESCUE", "OTHER"]

# type cues per language family: "en", "hi" (romanized), "hd" (Devanagari), "kn" (romanized), "kd" (Kannada script)
CUES = {
    "FIRE": {
        "en": ["there is a fire", "building on fire", "a shop caught fire", "flames coming out", "house is burning",
               "gas cylinder blast", "short circuit fire", "fire in the kitchen", "car is burning", "huge blaze",
               "transformer caught fire", "smoke and fire from the godown", "fire broke out", "tyres burning on road",
               "factory fire"],
        "hi": ["aag lagi hai", "ghar jal raha hai", "dukaan mein aag", "cylinder phat gaya", "aag ki lapatein",
               "gaadi jal rahi hai", "short circuit se aag", "factory mein aag lag gayi", "bahut aag hai", "aag fail rahi hai"],
        "hd": ["आग लगी है", "घर जल रहा है", "दुकान में आग", "सिलेंडर फट गया", "आग की लपटें", "गाड़ी जल रही है",
               "शॉर्ट सर्किट से आग", "फैक्ट्री में आग लग गई"],
        "kn": ["benki biddide", "mane uriyuttide", "angadige benki", "cylinder spota aagide", "gaadi hottikondu uriyuttide",
               "factory alli benki", "benki hothide", "short circuit inda benki"],
        "kd": ["ಬೆಂಕಿ ಬಿದ್ದಿದೆ", "ಮನೆ ಉರಿಯುತ್ತಿದೆ", "ಅಂಗಡಿಗೆ ಬೆಂಕಿ", "ಸಿಲಿಂಡರ್ ಸ್ಫೋಟ ಆಗಿದೆ", "ಕಾರ್ಖಾನೆಯಲ್ಲಿ ಬೆಂಕಿ",
               "ಬೆಂಕಿ ಹೊತ್ತಿಕೊಂಡಿದೆ"],
    },
    "MEDICAL": {
        "en": ["someone collapsed", "having a heart attack", "severe chest pain", "not breathing properly", "fainted on the road",
               "having a seizure", "pregnant woman in labour", "sugar level very low", "drank poison", "snake bite",
               "stroke symptoms", "vomiting blood", "high fever and fits", "allergic reaction, face swollen", "fell down unconscious"],
        "hi": ["behosh ho gaye", "dil ka daura pada", "seene mein dard", "saans nahi le pa rahe", "chakkar aa gaya",
               "daure pad rahe hai", "delivery ka dard ho raha hai", "zeher kha liya", "saanp ne kaat liya", "tabiyat bahut kharab hai"],
        "hd": ["बेहोश हो गए", "दिल का दौरा पड़ा", "सीने में दर्द", "सांस नहीं ले पा रहे", "चक्कर आ गया", "प्रसव का दर्द",
               "ज़हर खा लिया", "सांप ने काट लिया"],
        "kn": ["prajne tappidaare", "hrudayaghata aagide", "ede novu tumba ide", "usiru aadtilla", "talesuttu biddaru",
               "heruge novu shuru aagide", "visha kudididdare", "haavu kachchide"],
        "kd": ["ಪ್ರಜ್ಞೆ ತಪ್ಪಿದ್ದಾರೆ", "ಹೃದಯಾಘಾತ ಆಗಿದೆ", "ಎದೆ ನೋವು ತುಂಬಾ ಇದೆ", "ಉಸಿರಾಡುತ್ತಿಲ್ಲ", "ಹೆರಿಗೆ ನೋವು",
               "ಹಾವು ಕಚ್ಚಿದೆ"],
    },
    "ACCIDENT": {
        "en": ["accident happened", "car hit a bike", "bus and lorry collided", "truck overturned", "two wheeler skidded",
               "hit and run", "auto rammed a pedestrian", "car crashed into divider", "pile up on the flyover",
               "bike rider fell", "cab hit a pole", "head on collision"],
        "hi": ["accident ho gaya", "gaadi ne bike ko thok diya", "bus aur truck ki takkar", "truck palat gaya", "bike fisal gayi",
               "auto ne aadmi ko maar diya", "car divider se takra gayi", "flyover pe haadsa"],
        "hd": ["दुर्घटना हो गई", "गाड़ी ने बाइक को टक्कर मारी", "बस और ट्रक की टक्कर", "ट्रक पलट गया", "हादसा हुआ है"],
        "kn": ["apaghata aagide", "car bike ge dikki hodeyitu", "bus mattu lorry dikki", "lorry urulide", "bike jaaridide",
               "auto manushyanige gudditu"],
        "kd": ["ಅಪಘಾತ ಆಗಿದೆ", "ಕಾರು ಬೈಕ್‌ಗೆ ಡಿಕ್ಕಿ", "ಬಸ್ ಮತ್ತು ಲಾರಿ ಡಿಕ್ಕಿ", "ಲಾರಿ ಉರುಳಿದೆ", "ಬೈಕ್ ಜಾರಿ ಬಿದ್ದಿದೆ"],
    },
    "CRIME": {
        "en": ["chain snatching", "my house was robbed", "someone stole my bag", "two men fighting with knives",
               "a man is threatening people", "burglars broke in", "a woman is being harassed", "mob is beating a man",
               "phone snatched", "shots fired", "kidnapping attempt", "gang fight"],
        "hi": ["chori ho gayi", "chain chheen li", "ladai ho rahi hai", "maar peet ho rahi hai", "chaku nikala hai",
               "ghar mein chor ghus gaye", "ladki ko pareshan kar rahe", "goli chali"],
        "hd": ["चोरी हो गई", "चेन छीन ली", "लड़ाई हो रही है", "मारपीट हो रही है", "चाकू निकाला है", "घर में चोर घुस गए"],
        "kn": ["kallatana aagide", "chain kitkondu hodru", "jagala aagtide", "hodedaata nadeetide", "chaaku torisutta idaane",
               "manege kallaru nuggidaare"],
        "kd": ["ಕಳ್ಳತನ ಆಗಿದೆ", "ಸರ ಕಿತ್ತುಕೊಂಡು ಹೋದರು", "ಜಗಳ ಆಗುತ್ತಿದೆ", "ಹಲ್ಲೆ ನಡೆಯುತ್ತಿದೆ", "ಚಾಕು ತೋರಿಸುತ್ತಿದ್ದಾನೆ"],
    },
    "RESCUE": {
        "en": ["people trapped in a lift", "flood water entering houses", "wall collapsed on workers", "child fell into a borewell",
               "tree fell on a car", "building collapsed", "someone is drowning in the lake", "fell into an open manhole",
               "stuck in a flooded underpass", "roof caved in", "landslide near the quarry"],
        "hi": ["lift mein phas gaye", "ghar mein paani bhar gaya", "deewar gir gayi", "bachcha borewell mein gir gaya",
               "ped gaadi pe gir gaya", "imarat gir gayi", "jheel mein doob raha hai", "underpass mein phas gaye"],
        "hd": ["लिफ्ट में फंस गए", "घर में पानी भर गया", "दीवार गिर गई", "बच्चा बोरवेल में गिर गया", "इमारत गिर गई",
               "झील में डूब रहा है"],
        "kn": ["lift alli sikkihakondidare", "manege neeru nuggide", "gode kusididide", "magu borewell ge biddide",
               "mara car mele biddide", "kere alli mulugtiddaare"],
        "kd": ["ಲಿಫ್ಟ್‌ನಲ್ಲಿ ಸಿಕ್ಕಿಹಾಕಿಕೊಂಡಿದ್ದಾರೆ", "ಮನೆಗೆ ನೀರು ನುಗ್ಗಿದೆ", "ಗೋಡೆ ಕುಸಿದಿದೆ", "ಮಗು ಬೋರ್‌ವೆಲ್‌ಗೆ ಬಿದ್ದಿದೆ",
               "ಕೆರೆಯಲ್ಲಿ ಮುಳುಗುತ್ತಿದ್ದಾರೆ"],
    },
    "OTHER": {
        "en": ["loud noise from the next building", "stray dogs attacking", "suspicious bag lying there", "power line sparking",
               "a lost child crying", "water pipe burst on the road", "someone is creating nuisance", "street light fell"],
        "hi": ["bahut shor ho raha hai", "awaara kutte kaat rahe", "sandigdh bag pada hai", "bijli ka taar gir gaya",
               "bachcha kho gaya hai"],
        "hd": ["बहुत शोर हो रहा है", "आवारा कुत्ते काट रहे", "संदिग्ध बैग पड़ा है", "बिजली का तार गिर गया"],
        "kn": ["tumba gadala aagtide", "beedi naayi kachchtide", "anumanaspada bag ide", "current wire biddide"],
        "kd": ["ತುಂಬಾ ಗಲಾಟೆ ಆಗುತ್ತಿದೆ", "ಬೀದಿ ನಾಯಿ ಕಚ್ಚುತ್ತಿದೆ", "ಅನುಮಾನಾಸ್ಪದ ಬ್ಯಾಗ್ ಇದೆ", "ಕರೆಂಟ್ ತಂತಿ ಬಿದ್ದಿದೆ"],
    },
}

# severity cues: index 0..4 for severity 1..5 (level 2 and 3 are often silent)
SEV = {
    "en": [["minor", "small", "not serious", "nobody hurt badly"], ["", "please help"], ["", "need help fast"],
           ["serious", "badly hurt", "it is spreading", "very bad"], ["critical", "dying", "life threatening", "very serious, hurry"]],
    "hi": [["chhota sa", "thoda sa", "zyada serious nahi"], ["", "madad chahiye"], ["", "jaldi aao"],
           ["gambhir hai", "bahut bura haal", "fail raha hai"], ["bahut gambhir", "mar jayega", "jaan ka khatra hai"]],
    "hd": [["छोटा सा", "थोड़ा सा"], ["", "मदद चाहिए"], ["", "जल्दी आओ"], ["गंभीर है", "बहुत बुरा हाल"], ["बहुत गंभीर", "जान का खतरा है"]],
    "kn": [["swalpa", "sanna", "jaasti illa"], ["", "sahaya beku"], ["", "bega banni"], ["gambhira aagide", "tumba ketta sthiti"],
           ["tumba gambhira", "saayuttaare", "praana apaayadalli"]],
    "kd": [["ಸ್ವಲ್ಪ", "ಸಣ್ಣ"], ["", "ಸಹಾಯ ಬೇಕು"], ["", "ಬೇಗ ಬನ್ನಿ"], ["ಗಂಭೀರ ಆಗಿದೆ", "ತುಂಬಾ ಕೆಟ್ಟ ಸ್ಥಿತಿ"], ["ತುಂಬಾ ಗಂಭೀರ", "ಪ್ರಾಣಾಪಾಯ"]],
}

HAZ = {
    "TRAPPED": {"en": "people trapped inside", "hi": "log andar phase hai", "hd": "लोग अंदर फंसे हैं", "kn": "jana olage sikkihakondidare", "kd": "ಜನ ಒಳಗೆ ಸಿಕ್ಕಿಹಾಕಿಕೊಂಡಿದ್ದಾರೆ"},
    "BLEEDING": {"en": "bleeding a lot", "hi": "khoon beh raha hai", "hd": "खून बह रहा है", "kn": "rakta hogtide", "kd": "ರಕ್ತ ಹೋಗುತ್ತಿದೆ"},
    "UNCONSCIOUS": {"en": "he is unconscious", "hi": "hosh nahi hai", "hd": "होश नहीं है", "kn": "prajne illa", "kd": "ಪ್ರಜ್ಞೆ ಇಲ್ಲ"},
    "SMOKE": {"en": "lots of smoke", "hi": "bahut dhuan hai", "hd": "बहुत धुआं है", "kn": "tumba hoge ide", "kd": "ತುಂಬಾ ಹೊಗೆ ಇದೆ"},
    "WEAPON": {"en": "he has a knife", "hi": "uske paas chaku hai", "hd": "उसके पास चाकू है", "kn": "avana hatra chaaku ide", "kd": "ಅವನ ಹತ್ರ ಚಾಕು ಇದೆ"},
    "FLOODING": {"en": "water level is rising", "hi": "paani badh raha hai", "hd": "पानी बढ़ रहा है", "kn": "neeru jaasti aagtide", "kd": "ನೀರು ಹೆಚ್ಚಾಗುತ್ತಿದೆ"},
}
TYPE_HAZ = {"FIRE": ["TRAPPED", "SMOKE"], "MEDICAL": ["UNCONSCIOUS"], "ACCIDENT": ["BLEEDING", "UNCONSCIOUS", "TRAPPED"],
            "CRIME": ["WEAPON", "BLEEDING"], "RESCUE": ["TRAPPED", "FLOODING"], "OTHER": []}

REL = {"en": ["near {p}", "opposite {p}", "behind {p}", "next to {p}", "at {p}", "in {p}", "{p}"],
       "hi": ["{p} ke paas", "{p} ke saamne", "{p} ke peeche", "{p} mein", "{p} par"],
       "hd": ["{p} के पास", "{p} के सामने", "{p} के पीछे", "{p} में"],
       "kn": ["{p} hattira", "{p} munde", "{p} hinde", "{p} alli", "{p} bali"],
       "kd": ["{p} ಹತ್ತಿರ", "{p} ಮುಂದೆ", "{p} ಹಿಂದೆ", "{p} ಬಳಿ"]}
FILLER = {"en": ["hello", "sir please", "please send someone", "hurry", "is this the emergency number", "quickly", "help"],
          "hi": ["hello bhaiya", "sir please", "jaldi bhejo", "madad karo", "suno", "haan ji"],
          "hd": ["हेलो", "जल्दी भेजो", "मदद करो", "सुनिए"],
          "kn": ["hello sir", "bega banni", "dayavittu", "guru", "saar"],
          "kd": ["ಹಲೋ", "ಬೇಗ ಬನ್ನಿ", "ದಯವಿಟ್ಟು", "ಸಾರ್"]}
PEOPLE = {"en": "{n} people", "hi": "{n} log", "hd": "{n} लोग", "kn": "{n} jana", "kd": "{n} ಜನ"}
VAGUE = {"en": ["somewhere around here", "on the main road", "near the big temple", "behind the bus stop", "near my house"],
         "hi": ["yahin paas mein", "main road par", "mandir ke paas"], "hd": ["यहीं पास में", "मेन रोड पर"],
         "kn": ["illi hattira", "main road alli", "devasthana hattira"], "kd": ["ಇಲ್ಲೇ ಹತ್ತಿರ", "ಮುಖ್ಯ ರಸ್ತೆಯಲ್ಲಿ"]}


def split_banks(seed=17):
    """80/20 split of every phrase bank. Returns (seen, held_out) dicts with the same shape as CUES."""
    r = random.Random(seed)
    seen, held = {}, {}
    for t, fam in CUES.items():
        seen[t], held[t] = {}, {}
        for f, phrases in fam.items():
            ps = phrases[:]
            r.shuffle(ps)
            k = max(1, round(len(ps) * 0.2))
            held[t][f], seen[t][f] = ps[:k], ps[k:]
    return seen, held


def place_name(p, fam, r):
    """A name for the place in the family's script when one exists, else the English or romanized form."""
    aliases = [p["name"]] + p["aliases"]
    deva = [a for a in aliases if any("ऀ" <= c <= "ॿ" for c in a)]
    knda = [a for a in aliases if any("ಀ" <= c <= "೿" for c in a)]
    latin = [a for a in aliases if a.isascii()]
    if fam == "hd" and deva:
        return r.choice(deva)
    if fam == "kd" and knda:
        return r.choice(knda)
    return r.choice(latin)


def noise(text, r, p):
    """Typos (swap / drop / double), case and punctuation noise for Latin text."""
    out = []
    for w in text.split(" "):
        if w.isascii() and len(w) > 3 and r.random() < p:
            i = r.randrange(len(w) - 1)
            op = r.random()
            if op < 0.35:
                w = w[:i] + w[i + 1] + w[i] + w[i + 2:]
            elif op < 0.7:
                w = w[:i] + w[i + 1:]
            else:
                w = w[:i] + w[i] + w[i:]
        out.append(w)
    s = " ".join(out)
    if r.random() < 0.3:
        s = s.lower()
    if r.random() < 0.2:
        s = s.replace(",", "")
    return s


def family(lang, r):
    return {"en": "en", "hi-Latn": "hi", "hi-Deva": "hd", "kn-Latn": "kn", "kn-Knda": "kd",
            "hinglish": r.choice(["hi", "en"]), "kanglish": r.choice(["kn", "en"])}[lang]


def make(r, banks):
    lang = r.choice(LANGS)
    t = r.choices(TYPES, weights=[14, 30, 24, 16, 10, 6])[0]
    sev = r.choices([1, 2, 3, 4, 5], weights=[12, 25, 30, 20, 13])[0]
    hz = [h for h in TYPE_HAZ[t] if r.random() < (0.15 + 0.15 * sev)]
    if sev >= 4 and TYPE_HAZ[t] and not hz:
        hz = [r.choice(TYPE_HAZ[t])]
    if sev <= 1:
        hz = []
    people = 1 if r.random() < 0.6 else r.randint(2, 8 if sev < 4 else 15)

    parts = []
    f = family(lang, r)
    if r.random() < 0.4:
        parts.append(r.choice(FILLER[f]))
    parts.append(r.choice(banks[t][f]))
    # code-mixing: the second half may switch language
    f2 = family(lang, r) if lang in ("hinglish", "kanglish") else f
    p = r.choice(PLACES)
    if r.random() < 0.1:
        loc = r.choice(VAGUE[f2])
        place = None
    else:
        loc = r.choice(REL[f2]).format(p=place_name(p, f2, r))
        place = p["id"]
    parts.insert(r.randrange(len(parts) + 1), loc)
    for h in hz:
        parts.append(HAZ[h][family(lang, r) if lang in ("hinglish", "kanglish") else f])
    if people > 1 and r.random() < 0.7:
        parts.append(PEOPLE[f2].format(n=people))
    cue = r.choice(SEV[f2][sev - 1])
    if cue:
        parts.insert(r.randrange(len(parts) + 1), cue)
    sep = r.choice([", ", " ", ". ", " - "])
    text = sep.join(x for x in parts if x)
    text = noise(text, r, 0.08 if lang != "en" else 0.05)
    return {"text": text, "type": t, "severity": sev, "people": people, "hazards": hz, "lang": lang, "place": place}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--n", type=int, default=5000)
    a = ap.parse_args()
    seen, held = split_banks()
    out = ROOT / "data"
    out.mkdir(exist_ok=True)
    n_test = n_val = a.n // 10
    n_train = a.n - n_test - n_val
    for name, n, seed, banks in [("train", n_train, 101, seen), ("val", n_val, 202, seen), ("test", n_test, 303, held)]:
        r = random.Random(seed)
        rows = [make(r, banks) for _ in range(n)]
        (out / f"{name}.jsonl").write_text("\n".join(json.dumps(x, ensure_ascii=False) for x in rows) + "\n")
        print(f"{name}: {n} rows (seed {seed})")


if __name__ == "__main__":
    main()
