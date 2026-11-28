#!/usr/bin/env python3
"""Train and compare incident-type and severity classifiers on the synthetic code-mixed dataset.

Models
  (a) TF-IDF character n-grams (char_wb 2-4) + multinomial logistic regression   [deployable: ONNX + pure Java]
  (b) Small neural baseline: fastText-style bag of hashed char n-grams (EmbeddingBag) with two linear heads
  (c) Fine-tuned multilingual transformer (MuRIL / IndicBERT): only when a GPU and `transformers` are available;
      otherwise skipped and recorded as skipped.

Outputs (committed so the app works out of the box)
  src/main/resources/models/tfidf_lr.json     vocabulary, idf and sparse weights (pure-Java fallback)
  src/main/resources/models/type.onnx         ONNX export of the type head (input: TF-IDF row)
  src/main/resources/models/severity.onnx     ONNX export of the severity head
  src/main/resources/models/ml_metrics.json   held-out metrics for every model (shown in the Models view)
  src/main/resources/models/heldout_test.jsonl the held-out test set (Java evaluates rules / ML / LLM on it)
  src/test/resources/ml_parity.json           Python probabilities for a few texts (Java parity test)
"""
import json, pathlib, time, random, sys
import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, f1_score, confusion_matrix

ROOT = pathlib.Path(__file__).resolve().parent
OUT = ROOT.parent / "src/main/resources/models"
TEST_RES = ROOT.parent / "src/test/resources"
TYPES = ["FIRE", "MEDICAL", "ACCIDENT", "CRIME", "RESCUE", "OTHER"]
SEVS = [1, 2, 3, 4, 5]


def load(name):
    return [json.loads(l) for l in (ROOT / "data" / f"{name}.jsonl").read_text().splitlines() if l.strip()]


def report(name, rows, type_pred, sev_pred, seconds, extra=None):
    yt = [r["type"] for r in rows]
    ys = [r["severity"] for r in rows]
    sev_pred = [int(s) for s in sev_pred]
    by_lang = {}
    for r, p in zip(rows, type_pred):
        by_lang.setdefault(r["lang"], []).append(r["type"] == p)
    m = {
        "model": name,
        "type_accuracy": round(accuracy_score(yt, type_pred), 4),
        "type_macro_f1": round(f1_score(yt, type_pred, average="macro", labels=TYPES), 4),
        "severity_accuracy": round(accuracy_score(ys, sev_pred), 4),
        "severity_macro_f1": round(f1_score(ys, sev_pred, average="macro", labels=SEVS), 4),
        "severity_within_one": round(float(np.mean([abs(a - b) <= 1 for a, b in zip(ys, sev_pred)])), 4),
        "type_accuracy_by_language": {k: round(float(np.mean(v)), 4) for k, v in sorted(by_lang.items())},
        "type_confusion": {"labels": TYPES, "matrix": confusion_matrix(yt, type_pred, labels=TYPES).tolist()},
        "severity_confusion": {"labels": SEVS, "matrix": confusion_matrix(ys, sev_pred, labels=SEVS).tolist()},
        "train_seconds": round(seconds, 2),
    }
    if extra:
        m.update(extra)
    print(f"  {name:<22} type acc {m['type_accuracy']:.3f}  macro-F1 {m['type_macro_f1']:.3f}  "
          f"sev acc {m['severity_accuracy']:.3f}  within-1 {m['severity_within_one']:.3f}")
    return m


# ----------------------------------------------------------------------------------- (a) TF-IDF + LR
def train_tfidf_lr(train, val):
    vec = TfidfVectorizer(analyzer="char_wb", ngram_range=(2, 4), lowercase=True, sublinear_tf=True, min_df=2,
                          max_features=30000, dtype=np.float32)
    Xtr = vec.fit_transform([r["text"] for r in train])
    Xva = vec.transform([r["text"] for r in val])
    best = {}
    for head, key in (("type", "type"), ("severity", "severity")):
        ytr = [r[key] for r in train]
        yva = [r[key] for r in val]
        scores = []
        for C in (1, 3, 10, 30):
            clf = LogisticRegression(C=C, max_iter=3000)
            clf.fit(Xtr, ytr)
            scores.append((f1_score(yva, clf.predict(Xva), average="macro"), C, clf))
        f1, C, clf = max(scores, key=lambda s: s[0])
        print(f"  tfidf+lr {head}: best C={C} (val macro-F1 {f1:.3f})")
        best[head] = clf
    return vec, best["type"], best["severity"]


# ----------------------------------------------------------------------------------- (b) small neural baseline
def train_neural(train, val, test, seed=0):
    import torch
    import torch.nn as nn
    torch.manual_seed(seed)
    random.seed(seed)
    BUCKETS, DIM = 2 ** 18, 64

    def grams(text):
        out = []
        for w in text.lower().split():
            w = f" {w} "
            for n in (2, 3, 4):
                for i in range(max(1, len(w) - n + 1)):
                    out.append(hash(w[i:i + n]) % BUCKETS)   # PYTHONHASHSEED is fixed by train.sh
        return out or [0]

    class Net(nn.Module):
        def __init__(self):
            super().__init__()
            self.emb = nn.EmbeddingBag(BUCKETS, DIM, mode="mean")
            self.drop = nn.Dropout(0.2)
            self.t = nn.Linear(DIM, len(TYPES))
            self.s = nn.Linear(DIM, len(SEVS))

        def forward(self, idx, off):
            h = self.drop(self.emb(idx, off))
            return self.t(h), self.s(h)

    def batch(rows):
        ids, offs = [], []
        for r in rows:
            offs.append(len(ids))
            ids.extend(grams(r["text"]))
        return torch.tensor(ids), torch.tensor(offs)

    net = Net()
    opt = torch.optim.Adam(net.parameters(), lr=0.02)
    lossf = nn.CrossEntropyLoss()
    t0 = time.time()
    best_state, best_f1 = None, -1
    for epoch in range(12):
        net.train()
        random.shuffle(train)
        for k in range(0, len(train), 64):
            b = train[k:k + 64]
            ids, offs = batch(b)
            lt, ls = net(ids, offs)
            loss = lossf(lt, torch.tensor([TYPES.index(r["type"]) for r in b])) + \
                lossf(ls, torch.tensor([r["severity"] - 1 for r in b]))
            opt.zero_grad()
            loss.backward()
            opt.step()
        net.eval()
        with torch.no_grad():
            lt, _ = net(*batch(val))
            f1 = f1_score([r["type"] for r in val], [TYPES[i] for i in lt.argmax(1).tolist()], average="macro")
        if f1 > best_f1:
            best_f1, best_state = f1, {k: v.clone() for k, v in net.state_dict().items()}
    net.load_state_dict(best_state)
    net.eval()
    with torch.no_grad():
        lt, ls = net(*batch(test))
    secs = time.time() - t0
    return [TYPES[i] for i in lt.argmax(1).tolist()], [i + 1 for i in ls.argmax(1).tolist()], secs, best_f1


# ----------------------------------------------------------------------------------- export
def export(vec, clf_t, clf_s, test):
    OUT.mkdir(parents=True, exist_ok=True)
    vocab = {k: int(v) for k, v in vec.vocabulary_.items()}

    def head(clf):
        rows = []
        for c in range(len(clf.classes_)):
            w = clf.coef_[c]
            nz = np.nonzero(np.abs(w) > 1e-4)[0]
            rows.append({"i": nz.tolist(), "v": [float(f"{x:.5g}") for x in w[nz]]})
        return {"classes": [str(c) for c in clf.classes_], "coef": rows, "intercept": [float(x) for x in clf.intercept_]}

    model = {"version": time.strftime("%Y-%m-%d"), "analyzer": "char_wb", "ngram_min": 2, "ngram_max": 4,
             "lowercase": True, "sublinear_tf": True, "norm": "l2", "vocab": vocab,
             "idf": [float(f"{x:.6g}") for x in vec.idf_], "type": head(clf_t), "severity": head(clf_s)}
    (OUT / "tfidf_lr.json").write_text(json.dumps(model, ensure_ascii=False, separators=(",", ":")))

    onnx_ok = False
    try:
        from skl2onnx import convert_sklearn
        from skl2onnx.common.data_types import FloatTensorType
        dim = len(vec.idf_)
        for name, clf in (("type", clf_t), ("severity", clf_s)):
            onx = convert_sklearn(clf, initial_types=[("input", FloatTensorType([None, dim]))],
                                  options={id(clf): {"zipmap": False}}, target_opset=17)
            (OUT / f"{name}.onnx").write_bytes(onx.SerializeToString())
        onnx_ok = True
    except Exception as e:  # keep training usable without skl2onnx; Java then uses the pure-Java fallback
        print("  ONNX export skipped:", e)

    # parity vectors: Java must reproduce these probabilities from tfidf_lr.json (and from ONNX)
    sample = [r["text"] for r in test[:25]] + ["Fire near Silk Board junction", "ಕೋರಮಂಗಲದಲ್ಲಿ ಬೆಂಕಿ", "आग लगी है",
                                               "  double  spaces and UPPER case  ", "x"]
    X = vec.transform(sample)
    parity = [{"text": t, "type": clf_t.predict_proba(X[k]).tolist()[0], "severity": clf_s.predict_proba(X[k]).tolist()[0]}
              for k, t in enumerate(sample)]
    TEST_RES.mkdir(parents=True, exist_ok=True)
    (TEST_RES / "ml_parity.json").write_text(json.dumps({"type_classes": [str(c) for c in clf_t.classes_],
                                                          "severity_classes": [str(c) for c in clf_s.classes_],
                                                          "cases": parity}, ensure_ascii=False))
    (OUT / "heldout_test.jsonl").write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in test) + "\n")
    size = (OUT / "tfidf_lr.json").stat().st_size
    print(f"  exported tfidf_lr.json ({size // 1024} KB), onnx={onnx_ok}, parity cases={len(parity)}")
    return onnx_ok


def main():
    train, val, test = load("train"), load("val"), load("test")
    print(f"data: train {len(train)}, val {len(val)}, held-out test {len(test)} (synthetic; test uses held-out phrasings)")
    results = []

    t0 = time.time()
    vec, clf_t, clf_s = train_tfidf_lr(train, val)
    secs = time.time() - t0
    Xte = vec.transform([r["text"] for r in test])
    results.append(report("tfidf-char-lr", test, clf_t.predict(Xte).tolist(), clf_s.predict(Xte).tolist(), secs,
                          {"features": len(vec.idf_), "deployable": True}))

    try:
        tp, sp, secs, vf1 = train_neural(list(train), val, test)
        results.append(report("neural-charbag", test, tp, sp, secs, {"val_type_macro_f1": round(vf1, 4),
                                                                      "deployable": False,
                                                                      "note": "fastText-style EmbeddingBag over hashed char n-grams"}))
    except ImportError:
        results.append({"model": "neural-charbag", "skipped": "PyTorch not installed"})

    try:
        import torch
        has_gpu = torch.cuda.is_available()
    except ImportError:
        has_gpu = False
    try:
        import transformers  # noqa: F401
        has_tf = True
    except ImportError:
        has_tf = False
    reason = None if (has_gpu and has_tf) else \
        f"skipped: GPU available={has_gpu}, transformers installed={has_tf} (MuRIL/IndicBERT fine-tuning needs both)"
    results.append({"model": "muril-finetune", "skipped": reason or "not run in this build"})
    print("  muril-finetune:", reason or "not run")

    onnx_ok = export(vec, clf_t, clf_s, test)
    meta = {"generated": time.strftime("%Y-%m-%d %H:%M"), "dataset": {"train": len(train), "val": len(val), "test": len(test),
            "synthetic": True, "note": "Template-generated; test set uses phrasings held out from training."},
            "deployed": "tfidf-char-lr", "onnx": onnx_ok, "python_models": results}
    (OUT / "ml_metrics.json").write_text(json.dumps(meta, indent=1, ensure_ascii=False))
    print("wrote", OUT / "ml_metrics.json")


if __name__ == "__main__":
    sys.exit(main())
