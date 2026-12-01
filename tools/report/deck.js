// Dispatch Copilot presentation as an editable PowerPoint file (13.33 x 7.5 in, 16:9).
const fs = require('fs');
const path = require('path');
const pptxgen = require('pptxgenjs');
const { applyTheme } = require('/home/ajeet/.claude/skills/synced/af0f20ce-1ad4-49a6-ac26-717d1638e515_3c4fad15-e0e1-4f1b-b746-4ea469539921/pptx/scripts/apply_theme.js');

const IMG = '/home/ajeet/.claude/jobs/3246146c/tmp/deck_img/';
const SIZES = JSON.parse(fs.readFileSync('/home/ajeet/.claude/jobs/3246146c/tmp/img_sizes.json'));
const SLIDES = '/home/ajeet/.claude/jobs/3246146c/tmp/deck/project/slides/';
const OUT = process.argv[2] || '/home/ajeet/emergency/Dispatch_Copilot_Presentation.pptx';
const LINK = 'dispatch-copilot.anshuman140307.workers.dev';
const TEAM = 'Anshuman Vijayvargiya  ·  Lava Hegde  ·  Khushi KP  ·  Aarnav Vohra';

const THEME = {
  name: 'Dispatch Copilot',
  headFontFace: 'Arial', bodyFontFace: 'Arial',
  colors: { dk1: '0B111C', lt1: 'F3F0E9', dk2: '18202E', lt2: 'A7B3C6', accent1: 'FF5A47', accent2: '5AB0FF',
    accent3: '3DD68C', accent4: 'C7362A', accent5: '131C2B', accent6: '4A5568', hlink: 'FF5A47', folHlink: 'C7362A' },
};
const K = THEME.colors;
const INK = '0B111C', INK2 = '131C2B', LINE = '26324A', PAPER = 'F3F0E9', CARD_L = 'FBF9F4', BORDER_L = 'D9D2C3';
const TXT_D = '18202E', MUT_D = '4A5568', MUT = 'A7B3C6', CORAL = 'FF5A47', CORAL_D = 'C7362A', GREEN = '3DD68C';
const MONO = 'Courier New';

const pres = new pptxgen();
pres.layout = 'LAYOUT_WIDE';
pres.theme = { headFontFace: 'Arial', bodyFontFace: 'Arial' };
pres.title = 'Dispatch Copilot';
pres.author = 'Anshuman Vijayvargiya, Lava Hegde, Khushi KP, Aarnav Vohra';
pres.subject = 'OOP with Java (25AIAEC37) project, Dept. of AIML, MSRIT';

const X = 0.89, W = 11.56;              // 128 px margins on a 1920 px canvas
const footer = (dark) => ([
  { text: { text: 'DISPATCH COPILOT', options: { x: X, y: 6.86, w: 5, h: 0.3, fontFace: MONO, fontSize: 12, color: dark ? MUT : MUT_D, charSpacing: 2, margin: 0 } } },
]);
function layout(name, bg, dark) {
  pres.defineSlideMaster({
    title: name,
    background: { color: bg },
    objects: [
      ...footer(dark),
      { placeholder: { options: { name: 'title', type: 'title', x: X, y: 1.05, w: W, h: 1.25, fontFace: 'Arial', fontSize: 36, bold: true,
        color: bg === CORAL ? INK : (dark ? PAPER : TXT_D), valign: 'top', margin: 0 }, text: '' } },
    ],
    slideNumber: { x: 11.95, y: 6.86, w: 0.5, h: 0.3, fontFace: MONO, fontSize: 12, color: bg === CORAL ? INK : (dark ? MUT : MUT_D), align: 'right' },
  });
}
layout('DARK', INK, true);
layout('DARK_ALT', INK2, true);
layout('LIGHT', PAPER, false);
layout('ACCENT', CORAL, true);
pres.defineSlideMaster({ title: 'COVER', background: { color: INK }, objects: [] });

function notesFor(id) {
  const html = fs.readFileSync(SLIDES + id + '.html', 'utf8');
  const m = html.match(/<aside>([\s\S]*?)<\/aside>/);
  return m ? m[1].trim() : '';
}
const isDark = (m) => m !== 'LIGHT';
function slide(id, master, section, eyebrow, title) {
  const s = pres.addSlide({ masterName: master, sectionTitle: section });
  const dark = isDark(master);
  if (eyebrow) s.addText(eyebrow.toUpperCase(), { x: X, y: 0.7, w: W, h: 0.32, fontFace: MONO, fontSize: 12, bold: true, charSpacing: 4,
    color: master === 'ACCENT' ? INK : (dark ? CORAL : CORAL_D), margin: 0, isTextBox: true, objectName: 'Eyebrow' });
  if (title) s.addText(title, { placeholder: 'title' });
  s.addNotes(notesFor(id));
  return s;
}
function img(s, file, x, y, w, h, alt, opts = {}) {
  const [iw, ih] = SIZES[file];
  const r = Math.min(w / iw, h / ih), dw = iw * r, dh = ih * r;
  s.addImage({ path: IMG + file, x: x + (w - dw) / 2, y: y + (h - dh) / 2, w: dw, h: dh, altText: alt, objectName: file, ...opts });
  return { x: x + (w - dw) / 2, y: y + (h - dh) / 2, w: dw, h: dh };
}
function card(s, x, y, w, h, dark, opts = {}) {
  s.addShape(pres.shapes.ROUNDED_RECTANGLE, { x, y, w, h, rectRadius: 0.12,
    fill: { color: opts.fill || (dark ? INK2 : CARD_L) },
    line: { color: opts.line || (dark ? LINE : BORDER_L), width: opts.lineW || 1 }, objectName: opts.name || 'Card' });
}
const T = (s, text, o) => s.addText(text, { margin: 0, isTextBox: true, valign: 'top', ...o });

// ------------------------------------------------------------ 1 cover
pres.addSection({ title: 'Why it is hard' });
{
  const s = pres.addSlide({ masterName: 'COVER', sectionTitle: 'Why it is hard' });
  s.addImage({ path: IMG + 's_live.jpg', x: 4.44, y: 0, w: 8.89, h: 7.5, sizing: { type: 'cover', w: 8.89, h: 7.5 }, transparency: 55, altText: 'Dispatch Copilot live dashboard', objectName: 'Backdrop' });
  s.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 6.2, h: 7.5, fill: { color: INK }, line: { color: INK }, objectName: 'Shade' });
  s.addShape(pres.shapes.RECTANGLE, { x: 6.2, y: 0, w: 1.6, h: 7.5, fill: { color: INK, transparency: 45 }, line: { color: INK, transparency: 45 }, objectName: 'Fade' });
  T(s, 'OOP WITH JAVA · 25AIAEC37 · DEPT. OF AIML, MSRIT', { x: X, y: 2.0, w: 8, h: 0.32, fontFace: MONO, fontSize: 12, bold: true, color: CORAL, charSpacing: 4 });
  s.addText([{ text: 'Dispatch', options: { color: PAPER, breakLine: true } }, { text: 'Copilot', options: { color: CORAL } }],
    { x: X, y: 2.45, w: 8, h: 2.3, fontFace: 'Arial', fontSize: 72, bold: true, margin: 0, valign: 'top', lineSpacingMultiple: 0.9, isTextBox: true, objectName: 'Title' });
  T(s, 'From a panicked call in any language to the right ambulance, explained, in under 10 milliseconds.', { x: X, y: 4.75, w: 6.3, h: 0.9, fontSize: 18, color: 'D5DCE6' });
  T(s, TEAM, { x: X, y: 5.85, w: 9, h: 0.3, fontSize: 12, color: MUT });
  T(s, [{ text: 'Guide: Shweta M     ', options: { color: MUT } }, { text: LINK, options: { color: CORAL, fontFace: MONO, hyperlink: { url: 'https://' + LINK } } }], { x: X, y: 6.2, w: 9, h: 0.3, fontSize: 12 });
  s.addNotes(notesFor('cover'));
}

// ------------------------------------------------------------ 2 problem
{
  const s = slide('problem', 'LIGHT', 'Why it is hard', 'The problem', 'A 112 call in Bengaluru is three hard problems at once');
  const items = [
    ['01 · LANGUAGE', 'Callers mix languages', 'English, Hindi and Kannada in one sentence, in two scripts, with typos and panic.'],
    ['02 · PLACE', 'Places are landmarks', '“Near Silk Board signal” is not an address. Spellings vary: silkboard, silk bord, silk bored, and the same name in Kannada script.'],
    ['03 · CHOICE', 'Nearest isn’t best', 'With many calls waiting, sending each one its nearest unit leaves the next call with a distant one.'],
  ];
  const cw = (W - 2 * 0.3) / 3;
  items.forEach(([k, h, p], i) => {
    const x = X + i * (cw + 0.3), y = 2.55;
    card(s, x, y, cw, 3.7, false);
    T(s, k, { x: x + 0.3, y: y + 0.32, w: cw - 0.6, h: 0.3, fontFace: MONO, fontSize: 12, bold: true, color: CORAL_D });
    T(s, h, { x: x + 0.3, y: y + 0.85, w: cw - 0.6, h: 0.9, fontSize: 22, bold: true, color: TXT_D });
    T(s, p, { x: x + 0.3, y: y + 1.75, w: cw - 0.6, h: 1.8, fontSize: 15, color: MUT_D, lineSpacingMultiple: 1.15 });
  });
}

// ------------------------------------------------------------ 3 call
{
  const s = slide('call', 'DARK_ALT', 'Why it is hard', 'A real input', null);
  T(s, '“bhai silk board ke paas aag lagi hai, building mein log phase hai”', { x: X, y: 1.35, w: 11, h: 1.8, fontSize: 36, bold: true, color: PAPER, lineSpacingMultiple: 1.05, objectName: 'Quote' });
  T(s, 'Brother, there’s a fire near Silk Board, people are trapped in the building.', { x: X, y: 3.25, w: 11, h: 0.5, fontSize: 16, color: MUT });
  const chips = [['FIRE', true], ['Near Silk Board Junction'], ['severity 4/5'], ['hazards: fire, trapped'], ['Hindi · romanized'], ['▲ HIGH · 57', true]];
  let x = X, y = 4.15;
  chips.forEach(([t, hot]) => {
    const w = 0.35 + t.length * 0.118;
    if (x + w > X + W) { x = X; y += 0.65; }
    s.addShape(pres.shapes.ROUNDED_RECTANGLE, { x, y, w, h: 0.48, rectRadius: 0.24, fill: { color: INK }, line: { color: hot ? CORAL : LINE, width: 1 }, objectName: 'Chip' });
    s.addText(t, { x, y, w, h: 0.48, fontFace: MONO, fontSize: 12, color: hot ? CORAL : PAPER, align: 'center', valign: 'middle', margin: 0, isTextBox: true });
    x += w + 0.15;
  });
  T(s, 'Extracted in about 3 ms, before the dispatcher presses Send.', { x: X, y: y + 0.85, w: 11, h: 0.35, fontSize: 12, color: MUT });
}

// ------------------------------------------------------------ 4 pipeline
pres.addSection({ title: 'How it works' });
{
  const s = slide('pipeline', 'DARK', 'How it works', 'How it works', 'Five steps, every one explained');
  const steps = [
    ['Understand', 'ML model + multilingual rules pull out type, severity, people and hazards, with evidence.'],
    ['Locate', '165-place gazetteer, fuzzy matching, confidence radius.'],
    ['Rank', 'A 0–100 priority score whose every term is visible.'],
    ['Assign', 'Hungarian algorithm picks units for all waiting calls together.'],
    ['Move', 'Units drive real roads; idle ambulances re-position to where calls will come.'],
  ];
  const gap = 0.15, cw = (W - 4 * gap) / 5;
  steps.forEach(([h, p], i) => {
    const x = X + i * (cw + gap), y = 2.45;
    card(s, x, y, cw, 3.9, true);
    T(s, String(i + 1), { x: x + 0.2, y: y + 0.3, w: 1, h: 0.4, fontFace: MONO, fontSize: 16, bold: true, color: CORAL });
    T(s, h, { x: x + 0.2, y: y + 0.85, w: cw - 0.4, h: 0.45, fontSize: 17, bold: true, color: PAPER });
    T(s, p, { x: x + 0.2, y: y + 1.45, w: cw - 0.4, h: 2.3, fontSize: 14, color: MUT, lineSpacingMultiple: 1.15 });
  });
}

// ------------------------------------------------------------ 5 dashboard
{
  const s = slide('dashboard', 'DARK_ALT', 'How it works', 'The dashboard', null);
  T(s, 'One screen for the whole city', { x: X, y: 1.08, w: 3.5, h: 1.9, fontSize: 32, bold: true, color: PAPER, objectName: 'Title' });
  const r = img(s, 's_live.jpg', 4.6, 1.15, 7.85, 5.5, 'Live dashboard: priority queue on the left, map of Bengaluru with units and routes in the centre, unit list on the right');
  T(s, [
    { text: 'Left: ', options: { bold: true, color: PAPER } }, { text: 'the queue, ranked by priority.', options: { color: MUT, breakLine: true } },
    { text: ' ', options: { breakLine: true } },
    { text: 'Centre: ', options: { bold: true, color: PAPER } }, { text: '39 units on live routes.', options: { color: MUT, breakLine: true } },
    { text: ' ', options: { breakLine: true } },
    { text: 'Right: ', options: { bold: true, color: PAPER } }, { text: 'why each call ranks where it does.', options: { color: MUT } },
  ], { x: X, y: 3.2, w: 3.4, h: 2.4, fontSize: 15 });
  // title is narrower on this slide (image on the right)
}

// ------------------------------------------------------------ 6 understand
{
  const s = slide('understand', 'DARK', 'How it works', 'Step 1 · Understand', 'It reads Hinglish, Kannada and typos');
  img(s, 'preview_crop.jpg', X, 2.4, 7.2, 3.9, 'Live extraction panel showing type FIRE, location Near Silk Board Junction, severity 4 of 5, hazards fire and trapped, priority HIGH 57');
  const x = 8.55;
  T(s, '91.4%', { x, y: 2.45, w: 3.9, h: 0.75, fontSize: 40, bold: true, color: PAPER });
  T(s, 'incident type correct', { x, y: 3.2, w: 3.9, h: 0.35, fontSize: 13, color: MUT });
  T(s, '21.8 → 81.6%', { x, y: 3.85, w: 3.9, h: 0.75, fontSize: 36, bold: true, color: CORAL });
  T(s, 'severity correct: keyword rules vs our trained model', { x, y: 4.6, w: 3.9, h: 0.6, fontSize: 13, color: MUT });
  T(s, '500 held-out messages · TF-IDF + logistic regression, exported to ONNX and run from Java', { x, y: 5.45, w: 3.9, h: 0.8, fontSize: 12, color: MUT });
}

// ------------------------------------------------------------ 7 locate
{
  const s = slide('locate', 'LIGHT', 'How it works', 'Step 2 · Locate', '“Near silk bord signal” lands on the right junction');
  const items = [['GAZETTEER', '165', TXT_D, 'Bengaluru places with aliases in Latin, Devanagari and Kannada script.'],
    ['FUZZY MATCH', '98.4%', TXT_D, 'Top-1 location accuracy, using Jaro-Winkler similarity for misspellings.'],
    ['LEARNS FROM FIXES', '90 → 97%', CORAL_D, 'When a dispatcher drags a pin to correct it, repeat phrasings are matched right next time.']];
  const cw = (W - 0.6) / 3;
  items.forEach(([k, n, c, p], i) => {
    const x = X + i * (cw + 0.3), y = 2.45;
    card(s, x, y, cw, 3.8, false);
    T(s, k, { x: x + 0.3, y: y + 0.32, w: cw - 0.6, h: 0.3, fontFace: MONO, fontSize: 12, bold: true, color: CORAL_D });
    T(s, n, { x: x + 0.3, y: y + 0.8, w: cw - 0.6, h: 0.9, fontFace: MONO, fontSize: 36, bold: true, color: c });
    T(s, p, { x: x + 0.3, y: y + 1.9, w: cw - 0.6, h: 1.7, fontSize: 15, color: MUT_D, lineSpacingMultiple: 1.15 });
  });
}

// ------------------------------------------------------------ 8 rank (native bar chart)
{
  const s = slide('rank', 'LIGHT', 'How it works', 'Step 3 · Rank', 'A priority score you can read');
  T(s, 'Score = 100 × Σ weight × factor, each factor scaled 0–1', { x: X, y: 1.95, w: 7.5, h: 0.4, fontSize: 14, color: MUT_D });
  const labels = ['Severity', 'People at risk', 'Hazards', 'Vulnerable people', 'Waiting time', 'Confidence', 'Repeat reports'];
  const vals = [45, 15, 15, 10, 5, 5, 5];
  s.addChart(pres.charts.BAR, [{ name: 'Weight (%)', labels: labels.slice().reverse(), values: vals.slice().reverse() }], {
    x: X - 0.1, y: 2.4, w: 7.6, h: 3.75, barDir: 'bar', chartColors: [TXT_D], invertedColors: [TXT_D],
    showValue: true, dataLabelPosition: 'outEnd', dataLabelColor: TXT_D, dataLabelFontSize: 12, dataLabelFontFace: '+mn-lt',
    catAxisLabelColor: MUT_D, catAxisLabelFontSize: 13, catAxisLabelFontFace: '+mn-lt', catAxisLineShow: false,
    valAxisHidden: true, valGridLine: { style: 'none' }, catGridLine: { style: 'none' }, showLegend: false, barGapWidthPct: 45,
    altText: 'Priority weights: severity 45, people at risk 15, hazards 15, vulnerable people 10, waiting time 5, confidence 5, repeat reports 5',
    objectName: 'Weights chart',
  });
  T(s, '+10 points when the call is part of a detected surge', { x: X, y: 6.2, w: 7.5, h: 0.35, fontSize: 13, color: MUT_D });
  img(s, 's_detail.jpg', 9.0, 2.0, 3.4, 4.6, 'Incident details panel with the original message, highlighted evidence and each extracted field with its confidence');
}

// ------------------------------------------------------------ 9 assign
{
  const s = slide('assign', 'DARK', 'How it works', 'Step 4 · Assign', 'Nearest-first is not best-first');
  const cols = [
    ['NEAREST FREE UNIT, ONE CALL AT A TIME', [['Call 1 ← Unit A', '2 min'], ['Call 2 ← Unit B', '14 min']], 'Total 16 min', PAPER, LINE, MUT],
    ['HUNGARIAN, ALL WAITING CALLS TOGETHER', [['Call 1 ← Unit B', '5 min'], ['Call 2 ← Unit A', '4 min']], 'Total 9 min', CORAL, CORAL, CORAL],
  ];
  const cw = (W - 0.3) / 2;
  cols.forEach(([k, rows, total, tc, lc, kc], i) => {
    const x = X + i * (cw + 0.3), y = 2.4;
    card(s, x, y, cw, 3.55, true, { line: lc, lineW: i ? 2 : 1 });
    T(s, k, { x: x + 0.35, y: y + 0.3, w: cw - 0.7, h: 0.3, fontFace: MONO, fontSize: 12, bold: true, color: kc });
    rows.forEach(([a, b], j) => T(s, [{ text: a + ' · ', options: { color: PAPER } }, { text: b, options: { color: PAPER, fontFace: MONO } }],
      { x: x + 0.35, y: y + 0.85 + j * 0.6, w: cw - 0.7, h: 0.5, fontSize: 22 }));
    s.addShape(pres.shapes.LINE, { x: x + 0.35, y: y + 2.2, w: cw - 0.7, h: 0, line: { color: LINE, width: 1 }, objectName: 'Rule' });
    T(s, total, { x: x + 0.35, y: y + 2.4, w: cw - 0.7, h: 0.8, fontSize: 36, bold: true, color: tc });
  });
  T(s, 'Illustrative example. Kuhn’s Hungarian method finds the minimum-total assignment in O(n³); our implementation is checked against brute force in 301 tests.',
    { x: X, y: 6.15, w: W, h: 0.5, fontSize: 12, color: MUT });
}

// ------------------------------------------------------------ 10 results
pres.addSection({ title: 'Results' });
{
  const s = slide('results', 'ACCENT', 'Results', 'Results · same 2,500 calls for every strategy, 5 seeds', 'Same calls, faster help');
  const stats = [['−34%', '95th-percentile response for critical calls: 33.3 → 22.0 min'], ['51%', 'critical calls reached within target, up from 39%'], ['−9.5%', 'mean response time: 15.6 → 14.1 min']];
  const cw = (W - 0.6) / 3;
  stats.forEach(([n, l], i) => {
    const x = X + i * (cw + 0.3);
    T(s, n, { x, y: 2.75, w: cw, h: 1.3, fontSize: 66, bold: true, color: INK });
    T(s, l, { x, y: 4.25, w: cw - 0.2, h: 0.9, fontSize: 15, color: INK });
  });
  T(s, 'Hungarian + pre-positioning vs nearest free unit · metro fleet of 39 units · simulated Bengaluru', { x: X, y: 6.15, w: W, h: 0.35, fontSize: 12, color: INK });
}

// ------------------------------------------------------------ 11 strategies (native table)
{
  const s = slide('strategies', 'DARK_ALT', 'Results', 'Benchmark', 'Four strategies, one workload');
  const hdr = ['Metric (metro fleet, 39 units)', 'Nearest free', 'Priority greedy', 'Hungarian', 'Hungarian + pre-pos.'];
  const rows = [['Mean response (min)', '15.58', '15.72', '15.67', '14.10 best'], ['p95 response (min)', '44.50', '41.50', '39.50', '37.17 best'],
    ['Critical mean (min)', '11.48', '11.88', '11.72', '9.43 best'], ['Critical p95 (min)', '33.33', '28.17', '27.17', '22.00 best'],
    ['Within target (%)', '72.80', '73.92', '74.00', '77.24 best'], ['Delayed beyond 2× target', '225', '203', '196', '174 best']];
  const head = hdr.map((h, i) => ({ text: h, options: { bold: true, fontSize: 13, color: MUT, align: i ? 'right' : 'left', fill: { color: INK2 } } }));
  const body = rows.map(r => r.map((c, i) => ({ text: c, options: { color: i === 4 ? GREEN : PAPER, bold: i === 4, align: i ? 'right' : 'left', fill: { color: INK2 } } })));
  s.addTable([head, ...body], { x: X, y: 2.35, w: W, colW: [3.9, 1.7, 1.9, 1.7, 2.36], fontSize: 15, fontFace: 'Arial',
    border: { type: 'solid', pt: 0.75, color: LINE }, rowH: 0.48, margin: [0, 0.12, 0, 0.12], valign: 'middle', objectName: 'Strategy table' });
  T(s, 'Smaller fleets gain more: 12 units 39.4 → 34.1 min, 26 units 18.1 → 15.7 min mean response.', { x: X, y: 5.95, w: W, h: 0.4, fontSize: 13, color: MUT });
}

// ------------------------------------------------------------ 12 surge
{
  const s = slide('surge', 'DARK', 'Results', 'Step 5 · Move', 'It sees a disaster forming');
  const cw = (W - 0.3) / 2;
  [['s_surge.jpg', 'Surge detection', 'DBSCAN finds 4+ calls within 1.2 km in 30 min, raises their priority and requests mutual aid.', 'Monsoon scenario: surge area drawn around Bellandur with a banner announcing the surge and mutual aid'],
   ['s_heat.jpg', 'Pre-positioning', 'Every 15 minutes, idle ambulances move to the posts that cover the most expected demand.', 'Coverage heat map of expected demand with pre-positioned ambulances']]
    .forEach(([f, h, p, alt], i) => {
      const x = X + i * (cw + 0.3);
      img(s, f, x, 2.2, cw, 3.3, alt);
      T(s, h, { x, y: 5.6, w: cw, h: 0.4, fontSize: 16, bold: true, color: PAPER });
      T(s, p, { x, y: 6.0, w: cw, h: 0.6, fontSize: 12, color: MUT });
    });
}

// ------------------------------------------------------------ 13 architecture
pres.addSection({ title: 'How it is built' });
{
  const s = slide('architecture', 'LIGHT', 'How it is built', 'Design', 'Interfaces at every seam');
  const lines = [['Strategy pattern: ', 'Extractor, AssignmentStrategy, RoutingService and DispatchStore each have 2–3 swappable implementations.'],
    ['Plain JDBC: ', 'transactions, row locks and indexes written by hand, no ORM.'],
    ['Spring only for HTTP: ', 'the core is plain Java, so the benchmark runs the same engine in memory.']];
  const runs = [];
  lines.forEach(([b, t], i) => { runs.push({ text: b, options: { bold: true, color: TXT_D } }); runs.push({ text: t, options: { color: MUT_D, breakLine: i < lines.length - 1, paraSpaceAfter: 14 } }); });
  T(s, runs, { x: X, y: 2.35, w: 3.6, h: 4.0, fontSize: 14, lineSpacingMultiple: 1.1 });
  card(s, 4.75, 2.2, 7.7, 4.35, false);
  img(s, 'architecture.jpg', 4.9, 2.35, 7.4, 4.05, 'Layered architecture: browser dashboard, Spring web tier with REST and SSE, plain-Java core with pipeline, extractors, geocoder, engine, strategies, pre-positioning and routing, and a JDBC persistence tier');
}

// ------------------------------------------------------------ 14 correctness
{
  const s = slide('correctness', 'DARK', 'How it is built', 'Engineering', 'Built to stay right under pressure');
  const items = [['THROUGHPUT', '6.9 ms', 'p95 per report at 3,000 messages a minute, zero failures.'],
    ['NO DOUBLE DISPATCH', 'FOR UPDATE', 'Each claim is one JDBC transaction that row-locks its units, or rolls back.'],
    ['INDEXED QUEUE', '12.8 → 2.3', 'ms to load the open queue from 100,000 incidents, after reading the EXPLAIN plan.'],
    ['TESTED', '355 + 46', 'JUnit tests plus end-to-end checks in a real browser, all passing.']];
  const gap = 0.2, cw = (W - 3 * gap) / 4;
  items.forEach(([k, n, p], i) => {
    const x = X + i * (cw + gap), y = 2.35;
    card(s, x, y, cw, 3.9, true);
    T(s, k, { x: x + 0.28, y: y + 0.3, w: cw - 0.5, h: 0.3, fontFace: MONO, fontSize: 11, bold: true, color: CORAL });
    T(s, n, { x: x + 0.28, y: y + 0.8, w: cw - 0.5, h: 0.7, fontFace: MONO, fontSize: 21, bold: true, color: PAPER });
    T(s, p, { x: x + 0.28, y: y + 1.7, w: cw - 0.5, h: 2.0, fontSize: 14, color: MUT, lineSpacingMultiple: 1.15 });
  });
}

// ------------------------------------------------------------ 15 voice
{
  const s = slide('voice', 'LIGHT', 'How it is built', 'Voice input', 'Speak in any browser, even offline');
  const cw = 5.5;
  card(s, X, 2.35, cw, 1.55, false);
  T(s, 'CHROME · EDGE', { x: X + 0.3, y: 2.6, w: cw - 0.6, h: 0.3, fontFace: MONO, fontSize: 12, bold: true, color: CORAL_D });
  T(s, 'The browser’s own speech service, live as you talk.', { x: X + 0.3, y: 3.05, w: cw - 0.6, h: 0.7, fontSize: 15, color: MUT_D });
  card(s, X, 4.15, cw, 2.1, false, { line: CORAL_D, lineW: 2 });
  T(s, 'BRAVE · FIREFOX · ANYTHING ELSE', { x: X + 0.3, y: 4.4, w: cw - 0.6, h: 0.3, fontFace: MONO, fontSize: 12, bold: true, color: CORAL_D });
  T(s, 'OpenAI’s Whisper model runs inside the page, served by our own server. Audio never leaves the laptop.', { x: X + 0.3, y: 4.85, w: cw - 0.6, h: 1.2, fontSize: 15, color: MUT_D });
  const x = 7.0, w = 5.4;
  T(s, 'What Whisper heard from a Hindi clip:', { x, y: 2.4, w, h: 0.35, fontSize: 13, color: MUT_D });
  T(s, '“Silph board ke pas ag lagi hai, lukh fah se hui hai”', { x, y: 2.8, w, h: 0.9, fontSize: 18, italic: true, color: TXT_D });
  T(s, 'What the system made of it:', { x, y: 3.85, w, h: 0.35, fontSize: 13, color: MUT_D });
  T(s, 'FIRE · Near Silk Board Junction', { x, y: 4.25, w, h: 0.45, fontFace: MONO, fontSize: 16, bold: true, color: CORAL_D });
  T(s, 'About 5 seconds for a 5-second clip on a laptop CPU.', { x, y: 4.9, w, h: 0.4, fontSize: 13, color: MUT_D });
}

// ------------------------------------------------------------ 16 quick
{
  const s = slide('quick', 'DARK_ALT', 'How it is built', 'Usability', 'Three clicks when there’s no time to type');
  T(s, 'Pick a type, search a place, tick what’s wrong. Keyboard shortcut N.', { x: X, y: 2.5, w: 3.9, h: 0.9, fontSize: 15, color: MUT });
  T(s, 'Plus a guided demo, undo for every resolve and pin drag, and a layout that works on a phone.', { x: X, y: 3.55, w: 3.9, h: 1.2, fontSize: 15, color: MUT });
  img(s, 's_quick.png', 5.1, 2.5, 4.75, 4.15, 'Quick report form with incident type buttons, place search, severity choices and hazard chips');
  img(s, 's_mobile.jpg', 10.1, 2.5, 2.35, 4.15, 'Dashboard on a mobile phone screen');
}

// ------------------------------------------------------------ 17 limits
pres.addSection({ title: 'Next steps' });
{
  const s = slide('limits', 'LIGHT', 'Next steps', 'Honest limits', 'What we’d do next');
  const cols = [['TODAY', ['Calls, units and traffic are simulated', 'Training data is synthetic, so accuracy is an upper bound', '165 places; unknown ones get a low-confidence guess']],
    ['NEXT', ['Test on anonymised real call transcripts', 'Fine-tune MuRIL on a GPU for severity', 'Live traffic and hospital bed availability', 'A telephony gateway that transcribes live calls']]];
  const cw = (W - 0.3) / 2;
  cols.forEach(([k, items], i) => {
    const x = X + i * (cw + 0.3), y = 2.35;
    card(s, x, y, cw, 3.95, false);
    T(s, k, { x: x + 0.35, y: y + 0.3, w: cw - 0.7, h: 0.3, fontFace: MONO, fontSize: 12, bold: true, color: CORAL_D });
    T(s, items.map((t, j) => ({ text: t, options: { bullet: true, breakLine: j < items.length - 1, paraSpaceAfter: 10 } })),
      { x: x + 0.35, y: y + 0.8, w: cw - 0.7, h: 3.0, fontSize: 16, color: MUT_D });
  });
}

// ------------------------------------------------------------ 18 thanks
{
  const s = pres.addSlide({ masterName: 'COVER', sectionTitle: 'Next steps' });
  s.addImage({ path: IMG + 's_surge.jpg', x: 0, y: 0, w: 13.333, h: 7.5, sizing: { type: 'cover', w: 13.333, h: 7.5 }, transparency: 70, altText: '', objectName: 'Backdrop' });
  s.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 8.2, h: 7.5, fill: { color: INK, transparency: 15 }, line: { color: INK, transparency: 15 }, objectName: 'Shade' });
  T(s, 'LIVE DEMO NEXT', { x: X, y: 1.6, w: 8, h: 0.32, fontFace: MONO, fontSize: 12, bold: true, color: CORAL, charSpacing: 4 });
  s.addText([{ text: 'Thank you.', options: { color: PAPER, breakLine: true } }, { text: 'Questions?', options: { color: CORAL } }],
    { x: X, y: 2.05, w: 8, h: 2.3, fontSize: 72, bold: true, margin: 0, valign: 'top', lineSpacingMultiple: 0.9, isTextBox: true, objectName: 'Title' });
  T(s, 'Try it: type a report in any language, or run the “Monsoon flooding in Bellandur” scenario and watch the surge.', { x: X, y: 4.45, w: 7, h: 0.9, fontSize: 16, color: 'D5DCE6' });
  T(s, [{ text: LINK, options: { hyperlink: { url: 'https://' + LINK } } }], { x: X, y: 5.4, w: 8, h: 0.45, fontFace: MONO, fontSize: 16, bold: true, color: CORAL });
  T(s, TEAM + '  ·  Guide: Shweta M', { x: X, y: 6.2, w: 11, h: 0.3, fontSize: 12, color: MUT });
  s.addNotes(notesFor('thanks'));
}

pres.writeFile({ fileName: OUT }).then(async (f) => { await applyTheme(OUT, THEME); console.log('wrote', f); });
