// About: a one-page project overview for presenting (problem, how it works, architecture, live results, stack).
import { api } from '../api.js';
import { el } from '../util.js';

export async function mount(root) {
  root.replaceChildren(el('div', { class: 'page' }, el('div', { class: 'about' }, ...content())));
  fillResults();
}

export function shown() { fillResults(); }

function content() {
  return [
    el('section', { class: 'hero' },
      el('h1', {}, 'Dispatch Copilot'),
      el('p', { class: 'lead' }, 'An AI assistant for emergency dispatchers in Bengaluru. It understands calls in English, Hindi, Kannada '
        + 'and code-mixed speech, pins them on the map, ranks them by urgency, and decides which ambulance, fire engine or police '
        + 'unit to send, with an explanation for every decision.'),
      el('div', { style: 'display:flex;gap:var(--sp-2);flex-wrap:wrap' },
        el('button', { class: 'btn primary', onclick: () => document.dispatchEvent(new CustomEvent('start-tour')) }, 'Start guided demo'),
        el('button', { class: 'btn', onclick: () => document.dispatchEvent(new CustomEvent('show-view', { detail: 'live' })) }, 'Open the live dashboard'))),
    el('div', { class: 'disclaimer' }, el('b', {}, 'Prototype on simulated data. '),
      'Not connected to any real emergency service. In a real emergency, call 112.'),

    el('section', { class: 'box' }, el('h2', {}, 'The problem'),
      el('ul', {},
        el('li', {}, 'Callers describe emergencies in mixed languages ("Silk board ke paas aag lagi hai") and name landmarks, not addresses.'),
        el('li', {}, 'Dispatchers must decide quickly which call is most urgent and which of many units to send, often during a surge such as monsoon flooding.'),
        el('li', {}, 'Any automated help must explain itself, so a human can trust or override it.'))),

    el('section', { class: 'box' }, el('h2', {}, 'How it works'),
      el('div', { class: 'flow' },
        step(1, 'Understand', 'A trained model (ONNX) plus multilingual rules extract type, severity, people, hazards and the place.'),
        step(2, 'Locate', 'Fuzzy matching against 165 OpenStreetMap landmarks with Hindi and Kannada names, with an uncertainty radius.'),
        step(3, 'Prioritise', 'A transparent weighted score (0-100); every factor is shown. Nearby duplicates merge into one incident.'),
        step(4, 'Assign', 'The Hungarian algorithm matches units to calls optimally; idle ambulances are pre-positioned where calls are expected.'),
        step(5, 'Track', 'Units drive along real roads; surges are detected with DBSCAN and mutual aid is called in.'))),

    el('section', { class: 'box' }, el('h2', {}, 'Architecture'), architecture()),

    el('section', { class: 'box' }, el('h2', {}, 'Results'),
      el('div', { class: 'results', id: 'about-results' }, el('div', { class: 'muted' }, 'Loading measured results…')),
      el('p', { class: 'muted', style: 'margin:var(--sp-3) 0 0', id: 'about-source' })),

    el('section', { class: 'box' }, el('h2', {}, 'What is technically interesting'),
      el('ul', {},
        el('li', {}, el('b', {}, 'Machine learning: '), 'TF-IDF character n-grams and logistic regression trained in Python on 5,000 synthetic code-mixed calls, '
          + 'exported to ONNX and re-implemented in Java; Java and Python agree to within 0.00001.'),
        el('li', {}, el('b', {}, 'Optimisation: '), 'a hand-written Hungarian algorithm (tested against brute force on 300 random cases) and '
          + 'maximal-coverage pre-positioning from a kernel density estimate of past calls.'),
        el('li', {}, el('b', {}, 'Explainability: '), 'every extracted field shows its confidence and the exact words that justified it; every priority shows its factors.'),
        el('li', {}, el('b', {}, 'Databases: '), 'plain JDBC with hand-written DAOs, explicit transactions and SELECT … FOR UPDATE row locks, '
          + 'proven by concurrency tests; runs on H2, PostgreSQL or MySQL.'),
        el('li', {}, el('b', {}, 'Evidence: '), 'a seeded benchmark against a naive dispatcher, a held-out model evaluation, a load test and 352 automated tests.'))),

    el('section', { class: 'box' }, el('h2', {}, 'Built with'),
      el('div', { class: 'stack' }, ...['Java 21', 'Spring Boot (HTTP + SSE)', 'Plain JDBC', 'H2 / PostgreSQL / MySQL', 'HikariCP',
        'scikit-learn', 'PyTorch (baseline)', 'ONNX Runtime', 'Leaflet', 'OpenStreetMap data', 'Web Speech API', 'JUnit 5'].map(t => el('span', { class: 'chip' }, t)))),

    el('section', { class: 'box' }, el('h2', {}, 'Limitations and next steps'),
      el('ul', {},
        el('li', {}, 'All calls and incidents are simulated; a real deployment would need anonymised real call data to retrain and validate.'),
        el('li', {}, 'Roads are main roads only, without one-way streets or live traffic (a time-of-day multiplier stands in).'),
        el('li', {}, 'The optimised strategy improves average response clearly; critical-call performance depends on fleet size and is reported honestly in the Benchmark tab.'),
        el('li', {}, 'Next: a transformer model on a GPU, live traffic, hospital transport, and multi-operator accounts.'))),
  ];
}

function step(n, title, text) {
  return el('div', { class: 'flow-step' }, el('span', { class: 'n' }, `0${n}`), el('b', {}, title), el('span', { class: 'muted' }, text));
}

/** Plain SVG block diagram, colored through CSS (works in both themes). */
function architecture() {
  const box = (x, y, w, title, sub, hl) => `<g class="${hl ? 'hl' : ''}"><rect x="${x}" y="${y}" width="${w}" height="54" rx="8"/>`
    + `<text x="${x + 12}" y="${y + 23}">${title}</text><text class="sub" x="${x + 12}" y="${y + 41}">${sub}</text></g>`;
  const svg = `<svg class="arch" viewBox="0 0 1000 250" role="img" aria-label="Architecture: browser, Spring web layer, Java core, JDBC persistence">
    <defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto"><path d="M0 0 L10 5 L0 10 z"/></marker></defs>
    ${box(10, 20, 200, 'Browser', 'map, queue, mic, quick report')}
    ${box(260, 20, 210, 'Spring Boot', 'REST + live updates (SSE)')}
    ${box(520, 20, 220, 'Message pipeline', 'language → extract → locate', true)}
    ${box(790, 20, 200, 'Extractors', 'ONNX model · rules · LLM')}
    ${box(520, 110, 220, 'Simulation engine', 'priority · dedup · surge', true)}
    ${box(790, 110, 200, 'Assignment', 'Hungarian · pre-positioning')}
    ${box(260, 110, 210, 'Routing', 'OSRM → OSM road graph (A*)')}
    ${box(520, 190, 220, 'JDBC DAOs', 'transactions · row locks')}
    ${box(790, 190, 200, 'Database', 'H2 / PostgreSQL / MySQL')}
    <path d="M210 47 H258"/><path d="M470 47 H518"/><path d="M740 47 H788"/>
    <path d="M630 74 V108"/><path d="M740 137 H788"/><path d="M520 137 H472"/>
    <path d="M630 164 V188"/><path d="M740 217 H788"/>
    <path d="M520 137 C 400 137, 380 80, 365 76"/>
  </svg>`;
  const wrap = el('div', {});
  wrap.innerHTML = svg;
  return wrap;
}

async function fillResults() {
  const box = document.getElementById('about-results');
  if (!box) return;
  const tiles = [];
  const notes = [];
  try {
    const b = await api('/api/benchmarks/latest');
    if (b.table) {
      const find = (v) => Object.entries(b.table).find(([k]) => k.split('|')[0] === v)?.[1];
      const base = find('baseline'), best = find('optimized+prepos') || find('optimized');
      if (base && best) {
        const m0 = base['mean response (min)'], m1 = best['mean response (min)'];
        tiles.push(tile(`${m1.toFixed(1)} min`, 'Mean response time', `vs ${m0.toFixed(1)} min for the naive baseline (${pct(m1, m0)})`));
        tiles.push(tile(`${best['within target (%)'].toFixed(0)}%`, 'Calls reached within target',
          `vs ${base['within target (%)'].toFixed(0)}% for the baseline`));
        notes.push(`Benchmark: your latest stored run "${b.label}" (${b.incidents} calls per seed; same calls for every strategy).`);
      }
    }
  } catch { /* no benchmark yet */ }
  if (!tiles.length) tiles.push(tile('–', 'Benchmark', 'Run one on the Benchmark tab to fill this in'));
  try {
    const m = await api('/api/models');
    const ml = m.java.find(x => x.extractor === 'ml');
    if (ml) {
      tiles.push(tile(`${(ml.type_accuracy * 100).toFixed(1)}%`, 'Incident type accuracy', `on ${m.heldOutSize} held-out calls with unseen wording`));
      tiles.push(tile(`${(ml.location_top1 * 100).toFixed(1)}%`, 'Location found correctly', 'top-1 landmark on the same held-out calls'));
      notes.push('Model results: evaluated live on the bundled held-out test set (Models tab).');
    }
  } catch { /* models unavailable */ }
  box.replaceChildren(...tiles);
  document.getElementById('about-source').textContent = notes.join(' ');
}

function tile(v, label, sub) {
  return el('div', { class: 'result' }, el('span', { class: 'label' }, label), el('span', { class: 'v' }, v), el('span', { class: 's' }, sub));
}

function pct(now, before) {
  const d = (now - before) / before * 100;
  return `${d < 0 ? '' : '+'}${d.toFixed(0)}%`;
}
