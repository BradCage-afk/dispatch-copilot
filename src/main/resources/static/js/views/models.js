// Models view: rule-based vs trained ML vs LLM extractor on the same held-out set.
import { api, post } from '../api.js';
import { el, cssVar, toast } from '../util.js';
import { barRows } from '../charts.js';

const pct = (v) => v == null ? '–' : `${(v * 100).toFixed(1)}%`;
const COLS = [['type_accuracy', 'Type accuracy'], ['type_macro_f1', 'Type macro-F1'], ['severity_accuracy', 'Severity accuracy'],
  ['severity_macro_f1', 'Severity macro-F1'], ['severity_within_one', 'Severity ±1 level'], ['location_top1', 'Location top-1']];
const NAMES = { rules: 'Rule-based', 'ml-raw': 'Trained ML (no safety floor)', ml: 'Trained ML + safety floor (deployed)', llm: 'LLM (Claude)', 'tfidf-char-lr': 'TF-IDF char + LR (Python)',
  'neural-charbag': 'Neural char-bag (Python)', 'muril-finetune': 'MuRIL fine-tune' };

export async function mount(root) {
  root.replaceChildren(el('div', { class: 'page' }, el('h1', {}, 'Models'), el('div', { class: 'muted' }, 'Evaluating extractors on the held-out set…')));
  let d;
  try { d = await api('/api/models'); } catch (e) { toast('Models', e.message, 'error'); return; }
  render(root, d);
}

function render(root, d) {
  const java = [...d.java];
  if (d.llm && d.llm.extractor) java.push(d.llm);
  const training = d.training?.python_models || [];
  const series = (k) => cssVar(`--series-${k + 1}`);

  const best = {};
  for (const [k] of COLS) best[k] = Math.max(...java.map(m => m[k] ?? -1));
  const table = el('table', {},
    el('tr', {}, el('th', {}, 'Extractor (Java, same held-out set)'), ...COLS.map(([, l]) => el('th', { class: 'num' }, l)), el('th', { class: 'num' }, 'ms / msg')),
    ...java.map((m, i) => el('tr', {}, el('td', {}, el('span', { class: 'swatch', style: `--c:${series(i)}` }), NAMES[m.extractor] || m.extractor, m.n < d.heldOutSize ? ` (first ${m.n})` : ''),
      ...COLS.map(([k]) => el('td', { class: `num ${m[k] === best[k] ? 'better' : ''}` }, pct(m[k]), m[k] === best[k] ? ' ✓' : '')),
      el('td', { class: 'num' }, m.ms_per_message?.toFixed(2)))));

  const pyTable = el('table', {},
    el('tr', {}, el('th', {}, 'Training run (Python, type + severity only)'), el('th', { class: 'num' }, 'Type acc'), el('th', { class: 'num' }, 'Type macro-F1'),
      el('th', { class: 'num' }, 'Severity acc'), el('th', { class: 'num' }, 'Severity ±1'), el('th', {}, 'Notes')),
    ...training.map(m => el('tr', {}, el('td', {}, NAMES[m.model] || m.model),
      ...(m.skipped ? [el('td', { colspan: 4, class: 'muted' }, m.skipped)] : [m.type_accuracy, m.type_macro_f1, m.severity_accuracy, m.severity_within_one].map(v => el('td', { class: 'num' }, pct(v)))),
      el('td', { class: 'muted' }, m.skipped ? '' : `${m.deployable ? 'deployed (ONNX + Java)' : 'not deployed'} · train ${m.train_seconds}s`))));

  const llmBox = el('div', { class: 'box' }, el('div', { class: 'label' }, 'LLM extractor'),
    d.llm && d.llm.extractor ? el('div', {}, `Evaluated on ${d.llm.n} held-out messages.`) : el('div', { class: 'muted' }, d.llm?.status || ''),
    el('button', { class: 'btn small', style: 'margin-top:var(--sp-2)', onclick: async (e) => {
      e.target.disabled = true; e.target.textContent = 'Evaluating… (calls the API)';
      try { await post('/api/models/evaluate-llm?limit=50'); render(root, await api('/api/models')); }
      catch (err) { toast('LLM evaluation', err.message, 'warn'); e.target.disabled = false; e.target.textContent = 'Evaluate LLM on 50 messages'; }
    } }, 'Evaluate LLM on 50 messages'));

  const langs = Object.keys(java[0]?.type_accuracy_by_language || {});
  const langCharts = el('div', { class: 'grid2' });
  const cms = el('div', { class: 'grid2' });

  root.replaceChildren(el('div', { class: 'page' },
    el('div', {}, el('h1', {}, 'Extractor comparison'),
      el('p', { class: 'muted' }, `${d.heldOutSize} held-out synthetic messages across English, Hindi, Kannada and code-mixed variants. The test set uses phrasings held out from training, so it measures generalization to unseen wording. The data is synthetic: treat these as upper bounds for real calls. ML runtime here: ${d.mlRuntime}.`)),
    el('div', { class: 'box' }, table), el('div', { class: 'box' }, pyTable), llmBox,
    el('div', { class: 'box' }, el('div', { class: 'label', style: 'margin-bottom:var(--sp-3)' }, 'Type accuracy by language'), langCharts),
    el('div', { class: 'box' }, el('div', { class: 'label', style: 'margin-bottom:var(--sp-3)' }, 'Confusion matrices (rows = true, columns = predicted)'), cms),
    el('div', { class: 'box' }, el('div', { class: 'label', style: 'margin-bottom:var(--sp-3)' }, 'Per-message predictions (first 80)'), predictions(java))));

  for (const lang of langs) {
    const c = el('div', {});
    langCharts.append(c);
    barRows(c, java.map((m, i) => ({ name: NAMES[m.extractor] || m.extractor, color: series(i), value: m.type_accuracy_by_language[lang] ?? 0 })),
      { title: lang, fmt: pct, better: 'higher' });
  }
  for (const m of java) {
    cms.append(matrix(`${NAMES[m.extractor]} · type`, m.type_confusion), matrix(`${NAMES[m.extractor]} · severity`, m.severity_confusion));
  }
}

function matrix(title, cm) {
  const labels = cm.labels, mat = cm.matrix;
  const max = Math.max(1, ...mat.flat());
  const grid = el('div', { class: 'cm', style: `grid-template-columns: 80px repeat(${labels.length}, 1fr)` });
  grid.append(el('div', {}), ...labels.map(l => el('div', { class: 'faint' }, String(l).slice(0, 4))));
  mat.forEach((row, r) => {
    grid.append(el('div', { class: 'faint', style: 'text-align:right' }, String(labels[r])));
    row.forEach((v, c) => {
      const a = v / max;
      grid.append(el('div', {
        title: `true ${labels[r]}, predicted ${labels[c]}: ${v}`,
        style: `background: color-mix(in oklab, var(--series-1) ${Math.round(a * 85)}%, var(--surface-2)); color: ${a > 0.55 ? 'var(--on-color)' : 'var(--text)'}; border-radius: 3px; ${r === c ? 'outline: 1px solid var(--border-strong);' : ''}`,
      }, String(v)));
    });
  });
  return el('div', {}, el('div', { class: 'label', style: 'margin-bottom:var(--sp-2)' }, title), grid);
}

function predictions(evals) {
  const rows = evals[0]?.predictions || [];
  const others = evals.slice(1).map(e => e.predictions);
  return el('div', { style: 'max-height:420px;overflow:auto' }, el('table', {},
    el('tr', {}, el('th', {}, 'Message'), el('th', {}, 'Lang'), el('th', {}, 'True'),
      ...evals.map(e => el('th', {}, `${NAMES[e.extractor]}: type (conf) · sev`))),
    ...rows.map((p, k) => el('tr', {}, el('td', { lang: 'und', style: 'max-width:420px' }, p.text), el('td', {}, p.lang), el('td', {}, `${p.type} · ${p.severity}`),
      ...[p, ...others.map(o => o[k])].map(q => q ? el('td', { class: q.predType === q.type ? '' : 'worse' },
        `${q.predType === q.type ? '✓' : '✗'} ${q.predType} (${q.typeConf.toFixed(2)}) · ${q.predSeverity}`) : el('td', {}, '–'))))));
}
