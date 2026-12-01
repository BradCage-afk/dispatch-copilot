// Dispatch Copilot, 10-slide presentation as an editable PowerPoint file (13.33 x 7.5 in).
const fs = require('fs');
const pptxgen = require('pptxgenjs');
const { applyTheme } = require('/home/ajeet/.claude/skills/synced/af0f20ce-1ad4-49a6-ac26-717d1638e515_3c4fad15-e0e1-4f1b-b746-4ea469539921/pptx/scripts/apply_theme.js');

const IMG = '/home/ajeet/.claude/jobs/3246146c/tmp/deck_img/';
const SIZES = JSON.parse(fs.readFileSync('/home/ajeet/.claude/jobs/3246146c/tmp/img_sizes.json'));
const OUT = process.argv[2] || '/home/ajeet/emergency/Dispatch_Copilot_Presentation.pptx';
const LINK = 'dispatch-copilot.anshuman140307.workers.dev';

// ---- palette: one dark background, one card tone, one accent
const BG = '0E1116', CARD = '171B22', EDGE = '262C36', TEXT = 'F2F4F7', MUTED = '9AA3B2', ACCENT = 'FF5A4F', BLUE = '4FB3FF', GOOD = '34D399';
const THEME = { name: 'Dispatch Copilot', headFontFace: 'Calibri', bodyFontFace: 'Calibri',
  colors: { dk1: BG, lt1: TEXT, dk2: CARD, lt2: MUTED, accent1: ACCENT, accent2: BLUE, accent3: GOOD, accent4: EDGE, accent5: 'FFB84D', accent6: 'A78BFA', hlink: ACCENT, folHlink: ACCENT } };

const pres = new pptxgen();
pres.layout = 'LAYOUT_WIDE';
pres.theme = { headFontFace: 'Calibri', bodyFontFace: 'Calibri' };
pres.title = 'Dispatch Copilot';
pres.author = 'Anshuman Vijayvargiya, Lava Hegde, Khushi KP, Aarnav Vohra';
pres.subject = 'Object Oriented Programming with Java (25AIAEC37), Dept. of AIML, MSRIT';

const M = 0.6, W = 13.333 - 2 * M;
pres.defineSlideMaster({
  title: 'CONTENT', background: { color: BG },
  objects: [
    { placeholder: { options: { name: 'title', type: 'title', x: M, y: 0.78, w: W, h: 0.75, fontFace: 'Calibri', fontSize: 32, bold: true, color: TEXT, valign: 'top', margin: 0 }, text: '' } },
    { text: { text: 'Dispatch Copilot  ·  OOP with Java', options: { x: M, y: 7.0, w: 5, h: 0.25, fontSize: 10, color: MUTED, margin: 0 } } },
  ],
  slideNumber: { x: 12.23, y: 7.0, w: 0.5, h: 0.25, fontSize: 10, color: MUTED, align: 'right' },
});
pres.defineSlideMaster({ title: 'TITLE', background: { color: BG }, objects: [] });

const T = (s, text, o) => s.addText(text, { margin: 0, isTextBox: true, valign: 'top', fontFace: 'Calibri', ...o });
function content(kicker, title, notes) {
  const s = pres.addSlide({ masterName: 'CONTENT' });
  T(s, kicker.toUpperCase(), { x: M, y: 0.45, w: W, h: 0.3, fontSize: 12, bold: true, color: ACCENT, charSpacing: 3, objectName: 'Kicker' });
  s.addText(title, { placeholder: 'title' });
  s.addNotes(notes);
  return s;
}
function card(s, x, y, w, h, o = {}) {
  s.addShape(pres.shapes.ROUNDED_RECTANGLE, { x, y, w, h, rectRadius: 0.1, fill: { color: o.fill || CARD }, line: { color: o.line || EDGE, width: o.lw || 0.75 }, objectName: o.name || 'Card' });
}
function img(s, file, x, y, w, h, alt, name) {
  const [iw, ih] = SIZES[file]; const r = Math.min(w / iw, h / ih); const dw = iw * r, dh = ih * r;
  const px = x + (w - dw) / 2, py = y + (h - dh) / 2;
  s.addShape(pres.shapes.ROUNDED_RECTANGLE, { x: px - 0.06, y: py - 0.06, w: dw + 0.12, h: dh + 0.12, rectRadius: 0.08, fill: { color: CARD }, line: { color: EDGE, width: 0.75 }, objectName: (name || file) + ' frame' });
  s.addImage({ path: IMG + file, x: px, y: py, w: dw, h: dh, altText: alt, objectName: name || file });
}
const stat = (s, x, y, w, big, label, color = TEXT, size = 36) => {
  T(s, big, { x, y, w, h: 0.7, fontSize: size, bold: true, color, objectName: 'Stat ' + label.slice(0, 12) });
  T(s, label, { x, y: y + 0.72, w, h: 0.6, fontSize: 13, color: MUTED });
};

// ============================================================ 1 title
{
  const s = pres.addSlide({ masterName: 'TITLE' });
  s.addShape(pres.shapes.OVAL, { x: 9.2, y: -1.6, w: 6.0, h: 6.0, fill: { color: ACCENT, transparency: 88 }, line: { color: ACCENT, transparency: 100 }, objectName: 'Glow' });
  s.addShape(pres.shapes.OVAL, { x: 10.6, y: 0.0, w: 3.2, h: 3.2, fill: { color: ACCENT, transparency: 80 }, line: { color: ACCENT, transparency: 100 }, objectName: 'Glow small' });
  T(s, 'OBJECT ORIENTED PROGRAMMING WITH JAVA  ·  25AIAEC37', { x: M + 0.2, y: 1.45, w: 10, h: 0.35, fontSize: 14, bold: true, color: ACCENT, charSpacing: 3, objectName: 'Kicker' });
  T(s, 'Dispatch Copilot', { x: M + 0.2, y: 1.9, w: 11, h: 1.2, fontSize: 66, bold: true, color: TEXT, objectName: 'Title' });
  T(s, 'A multilingual emergency dispatch assistant with optimal unit assignment', { x: M + 0.2, y: 3.15, w: 11.6, h: 0.5, fontSize: 22, color: MUTED });
  const team = [['Anshuman Vijayvargiya', '1MS25AI009'], ['Lava Hegde', '1MS25AI034'], ['Khushi KP', '1MS25AI031'], ['Aarnav Vohra', '1MS25AI001']];
  team.forEach(([n, u], i) => {
    const x = M + 0.2 + (i % 2) * 4.9, y = 4.3 + Math.floor(i / 2) * 0.48;
    T(s, [{ text: n, options: { color: TEXT, bold: true } }, { text: '   ' + u, options: { color: MUTED } }], { x, y, w: 4.7, h: 0.4, fontSize: 16 });
  });
  T(s, 'Guide: Shweta M, Assistant Professor  ·  Dept. of AIML, M S Ramaiah Institute of Technology', { x: M + 0.2, y: 5.55, w: 11, h: 0.35, fontSize: 14, color: MUTED });
  T(s, [{ text: LINK, options: { hyperlink: { url: 'https://' + LINK } } }], { x: M + 0.2, y: 6.3, w: 8, h: 0.35, fontSize: 14, bold: true, color: ACCENT, objectName: 'Link' });
  s.addNotes('Good morning. We are presenting Dispatch Copilot, our project for Object Oriented Programming with Java. It helps an emergency dispatcher turn a caller’s message, in English, Hindi, Kannada or a mix, into a located, prioritised incident and sends the best units. The link at the bottom is the live system.');
}

// ============================================================ 2 what we built
{
  const s = content('What we built', 'From a messy call to the right units',
    'The problem: callers mix languages and describe places by landmarks, and when several calls wait at once, sending the nearest unit to each is not best overall. Our system does five steps for every report, and the dashboard on the right shows all of it live: the ranked queue, units moving on real roads, and the reasons behind every decision.');
  const steps = [['Understand', 'type, severity, people, hazards from text or speech'], ['Locate', 'landmarks matched to 165 Bengaluru places'],
    ['Rank', 'a 0–100 priority score you can read'], ['Assign', 'Hungarian algorithm picks units for all waiting calls'], ['Move', 'units drive real roads; idle ambulances pre-position']];
  steps.forEach(([h, p], i) => {
    const y = 1.85 + i * 0.95;
    s.addShape(pres.shapes.OVAL, { x: M, y: y + 0.04, w: 0.5, h: 0.5, fill: { color: i === 3 ? ACCENT : CARD }, line: { color: i === 3 ? ACCENT : EDGE, width: 0.75 }, objectName: 'Step dot ' + (i + 1) });
    T(s, String(i + 1), { x: M, y: y + 0.04, w: 0.5, h: 0.5, fontSize: 16, bold: true, color: TEXT, align: 'center', valign: 'middle' });
    T(s, h, { x: M + 0.7, y: y, w: 4.1, h: 0.35, fontSize: 18, bold: true, color: TEXT });
    T(s, p, { x: M + 0.7, y: y + 0.36, w: 4.2, h: 0.45, fontSize: 13, color: MUTED });
  });
  img(s, 's_live.jpg', 5.65, 1.85, 7.08, 4.75, 'Live dashboard: priority queue, map of Bengaluru with 39 units and routes, unit list', 'Dashboard shot');
}

// ============================================================ 3 text understanding
{
  const s = content('Understanding text', 'It reads Hinglish, Kannada and typos',
    'Here is a real input in Hinglish. Before the dispatcher presses send, the live preview already shows the type, place, severity, hazards and priority, each linked to the words that produced it. A small model we trained in Python and exported to ONNX runs from Java: it gets the type right 91 percent of the time, and severity 82 percent against 22 percent for keyword rules.');
  T(s, '“bhai silk board ke paas aag lagi hai, building mein log phase hai”', { x: M, y: 1.8, w: W, h: 0.55, fontSize: 22, italic: true, color: TEXT });
  img(s, 'preview_crop.jpg', M, 2.65, 7.2, 3.95, 'Live extraction preview: type FIRE, location Near Silk Board Junction, severity 4 of 5, hazards fire and trapped, priority HIGH 57', 'Preview shot');
  const x = 8.4, w = 4.3;
  stat(s, x, 2.7, w, '91.4%', 'incident type correct on 500 unseen messages');
  stat(s, x, 4.05, w, '21.8% → 81.6%', 'severity correct: keyword rules vs our trained model', ACCENT, 32);
  T(s, 'TF-IDF + logistic regression, trained in Python, exported to ONNX, run in Java', { x, y: 5.6, w, h: 0.8, fontSize: 13, color: MUTED });
}

// ============================================================ 4 speech
{
  const s = content('Speech input', 'Speak in any browser, even offline',
    'Chrome and Edge have a speech service built in. Brave and Firefox do not, so we run OpenAI’s Whisper model inside the page, served by our own server, so audio never leaves the computer. On a real Hindi clip Whisper’s spelling was rough, but our extractor still got fire at Silk Board Junction.');
  const cw = (W - 0.4) / 2;
  card(s, M, 1.85, cw, 1.55);
  T(s, 'CHROME · EDGE', { x: M + 0.35, y: 2.1, w: cw - 0.7, h: 0.3, fontSize: 12, bold: true, color: BLUE, charSpacing: 2 });
  T(s, 'The browser’s own speech service, live as you talk.', { x: M + 0.35, y: 2.5, w: cw - 0.7, h: 0.7, fontSize: 16, color: TEXT });
  card(s, M, 3.6, cw, 2.0, { line: ACCENT, lw: 1.5 });
  T(s, 'BRAVE · FIREFOX · ANY BROWSER', { x: M + 0.35, y: 3.85, w: cw - 0.7, h: 0.3, fontSize: 12, bold: true, color: ACCENT, charSpacing: 2 });
  T(s, 'OpenAI’s Whisper model runs inside the page, served by our own server. Audio never leaves the laptop.', { x: M + 0.35, y: 4.25, w: cw - 0.7, h: 1.2, fontSize: 16, color: TEXT });
  const x = M + cw + 0.4;
  card(s, x, 1.85, cw, 3.75, { name: 'Example card' });
  T(s, 'Whisper heard (Hindi clip)', { x: x + 0.35, y: 2.1, w: cw - 0.7, h: 0.3, fontSize: 13, color: MUTED });
  T(s, '“Silph board ke pas ag lagi hai, lukh fah se hui hai”', { x: x + 0.35, y: 2.45, w: cw - 0.7, h: 0.9, fontSize: 20, italic: true, color: TEXT });
  s.addShape(pres.shapes.DOWN_ARROW, { x: x + 0.35, y: 3.45, w: 0.35, h: 0.45, fill: { color: ACCENT }, line: { color: ACCENT }, objectName: 'Arrow' });
  T(s, 'System understood', { x: x + 0.35, y: 4.05, w: cw - 0.7, h: 0.3, fontSize: 13, color: MUTED });
  T(s, 'FIRE  ·  Near Silk Board Junction', { x: x + 0.35, y: 4.4, w: cw - 0.7, h: 0.45, fontSize: 20, bold: true, color: ACCENT });
  T(s, 'About 5 seconds to transcribe a 5-second clip on a laptop CPU.', { x: M, y: 5.9, w: W, h: 0.35, fontSize: 13, color: MUTED });
}

// ============================================================ 5 Java / OOP
{
  const s = content('Java 21 and OOP', 'Where we used Java and object-oriented design',
    'This is how the course concepts map to our code. Every decision point is an interface, so the engine never knows which implementation it holds; that is what let us benchmark four assignment strategies on the same engine. Records keep values immutable, enums carry behaviour, and the engine is a synchronized state machine driven by a scheduled thread.');
  const rows = [
    ['Interfaces + polymorphism', 'Extractor, AssignmentStrategy, RoutingService, DispatchStore: swappable implementations'],
    ['Encapsulation', 'units change state only via SimulationEngine; SQL stays inside DAOs'],
    ['Records', 'GeoPoint, Route, Pick, Need, PriorityFactor: small immutable values'],
    ['Enums with behaviour', 'UnitType.travelFactor(rushHour), IncidentStatus, Hazard weights'],
    ['Generics + collections', 'Field<T>, Page<T>, maps of units, priority queues'],
    ['Exceptions', 'ClaimConflictException rolls a dispatch back; DataAccessException wraps SQL errors'],
    ['Multithreading', 'scheduled ticker, synchronized engine, sender thread for live updates'],
    ['Design patterns', 'Strategy, Observer, DAO, Composition Root'],
  ];
  const head = [{ text: 'Concept', options: { bold: true, color: ACCENT, fill: { color: CARD } } }, { text: 'Where it is in our code', options: { bold: true, color: ACCENT, fill: { color: CARD } } }];
  s.addTable([head, ...rows.map(([a, b]) => [{ text: a, options: { bold: true, color: TEXT, fill: { color: BG } } }, { text: b, options: { color: MUTED, fill: { color: BG } } }])],
    { x: M, y: 1.75, w: 9.0, colW: [2.7, 6.3], fontFace: 'Calibri', fontSize: 13, border: { type: 'solid', pt: 0.75, color: EDGE }, rowH: 0.52, margin: [0.03, 0.12, 0.03, 0.12], valign: 'middle', objectName: 'OOP table' });
  const x = 9.95, w = 2.78;
  card(s, x, 1.75, w, 4.7, { name: 'Facts card' });
  [['Java 21', 'language'], ['132', 'classes in 9 packages'], ['Plain Java', 'Spring only for HTTP'], ['JUnit 5', '355 automated tests']].forEach(([b, l], i) => {
    T(s, b, { x: x + 0.3, y: 2.0 + i * 1.08, w: w - 0.5, h: 0.5, fontSize: 22, bold: true, color: TEXT });
    T(s, l, { x: x + 0.3, y: 2.47 + i * 1.08, w: w - 0.5, h: 0.4, fontSize: 13, color: MUTED });
  });
}

// ============================================================ 6 JDBC
{
  const s = content('JDBC', 'How we used JDBC: plain SQL, no ORM',
    'We used plain JDBC so every transaction, lock and index is explicit. Twelve tables, one DAO interface and JDBC class per table, prepared statements everywhere. TransactionRunner turns autocommit off and commits or rolls back. When units are claimed we lock their rows with SELECT FOR UPDATE, so two requests can never send the same ambulance. Unit positions are written in batches, connections come from a HikariCP pool, and the same code runs on H2, PostgreSQL or MySQL. Reading the EXPLAIN plan led us to an index that made the main query six times faster.');
  const items = [
    ['Schema', '12 tables with foreign keys, a UNIQUE key against duplicate submissions and 9 indexes'],
    ['DAO pattern', 'one interface + one Jdbc… class per table; PreparedStatement for every query'],
    ['Transactions', 'TransactionRunner: autocommit off, commit on success, rollback on any exception'],
    ['Row locks', 'SELECT … FOR UPDATE when claiming units: no ambulance is ever dispatched twice'],
    ['Batching + pooling', 'addBatch/executeBatch for unit positions; HikariCP pool of 10 connections'],
    ['Tuning', 'EXPLAIN plan → index on (status, priority): 12.8 → 2.3 ms on 100,000 rows'],
  ];
  items.forEach(([h, p], i) => {
    const y = 1.75 + i * 0.8;
    T(s, h, { x: M, y, w: 2.25, h: 0.35, fontSize: 15, bold: true, color: i === 3 ? ACCENT : TEXT });
    T(s, p, { x: M + 2.3, y, w: 4.35, h: 0.75, fontSize: 13, color: MUTED });
  });
  const x = 7.45, w = W - (x - M);
  card(s, x, 1.75, w, 4.75, { name: 'Code card' });
  T(s, 'TransactionRunner.java', { x: x + 0.3, y: 1.95, w: w - 0.6, h: 0.3, fontSize: 12, bold: true, color: ACCENT });
  const code = [
    'try (Connection c = ds.getConnection()) {',
    '    c.setAutoCommit(false);',
    '    try {',
    '        T result = work.apply(c);',
    '        c.commit();',
    '        return result;',
    '    } catch (SQLException | RuntimeException e) {',
    '        c.rollback();',
    '        throw e;',
    '    }',
    '}',
    '',
    '// JdbcUnitDao: lock the row before dispatch',
    'SELECT ... FROM units WHERE id = ? FOR UPDATE',
  ];
  T(s, code.map((l, i) => ({ text: l || ' ', options: { breakLine: i < code.length - 1, color: l.startsWith('//') ? MUTED : (l.includes('FOR UPDATE') ? ACCENT : TEXT) } })),
    { x: x + 0.3, y: 2.35, w: w - 0.5, h: 4.0, fontFace: 'Consolas', fontSize: 12, objectName: 'Code' });
}

// ============================================================ 7 architecture
{
  const s = content('Architecture', 'Layered design with interfaces at every seam',
    'Four layers. The browser dashboard talks to thin Spring controllers over REST and receives live updates over server-sent events. The core is plain Java: the pipeline, extractors, geocoder, simulation engine, strategies and routing. The persistence layer is our JDBC DAOs over H2, PostgreSQL or MySQL. Because the core has no framework dependencies, the benchmark runs the same engine in memory.');
  s.addShape(pres.shapes.ROUNDED_RECTANGLE, { x: M, y: 1.75, w: 8.4, h: 4.75, rectRadius: 0.1, fill: { color: 'F7F8FA' }, line: { color: EDGE, width: 0.75 }, objectName: 'Diagram card' });
  const [iw, ih] = SIZES['architecture.jpg']; const r = Math.min(8.1 / iw, 4.45 / ih);
  s.addImage({ path: IMG + 'architecture.jpg', x: M + 0.15 + (8.1 - iw * r) / 2, y: 1.9 + (4.45 - ih * r) / 2, w: iw * r, h: ih * r, objectName: 'Architecture diagram',
    altText: 'Layered architecture: browser, Spring web tier (REST and SSE), plain-Java core (pipeline, extractors, geocoder, engine, strategies, routing), JDBC persistence' });
  const x = 9.35, w = W - (x - M);
  [['Presentation', 'HTML, CSS, JavaScript, Leaflet map, live updates over SSE'], ['Web', 'Spring Boot controllers: REST + Server-Sent Events'],
   ['Core (plain Java)', 'pipeline, extractors, geocoder, engine, Hungarian, routing'], ['Persistence', 'JDBC DAOs + TransactionRunner over H2 / PostgreSQL / MySQL']]
    .forEach(([h, p], i) => {
      T(s, h, { x, y: 1.8 + i * 1.18, w, h: 0.35, fontSize: 16, bold: true, color: i === 2 ? ACCENT : TEXT });
      T(s, p, { x, y: 2.17 + i * 1.18, w, h: 0.75, fontSize: 13, color: MUTED });
    });
}

// ============================================================ 8 assignment + results
{
  const s = content('Choosing units', 'Best for all waiting calls, not just one',
    'Sending each call its nearest unit can leave the next call with a distant one. In this small example, nearest-first totals 16 minutes and the Hungarian assignment 9. We ran every strategy on exactly the same 2,500 simulated calls: with Hungarian assignment plus pre-positioning of idle ambulances, the slowest critical responses improved by a third and half of critical calls are reached within target, up from 39 percent.');
  const cw = 3.9;
  card(s, M, 1.75, cw, 2.15);
  T(s, 'NEAREST FREE UNIT', { x: M + 0.3, y: 1.95, w: cw - 0.6, h: 0.3, fontSize: 12, bold: true, color: MUTED, charSpacing: 2 });
  T(s, [{ text: 'Call 1 ← Unit A   2 min', options: { breakLine: true } }, { text: 'Call 2 ← Unit B   14 min' }], { x: M + 0.3, y: 2.3, w: cw - 0.6, h: 0.75, fontSize: 15, color: TEXT });
  T(s, 'Total 16 min', { x: M + 0.3, y: 3.15, w: cw - 0.6, h: 0.5, fontSize: 24, bold: true, color: TEXT });
  card(s, M, 4.1, cw, 2.15, { line: ACCENT, lw: 1.5 });
  T(s, 'HUNGARIAN: ALL CALLS TOGETHER', { x: M + 0.3, y: 4.3, w: cw - 0.6, h: 0.3, fontSize: 12, bold: true, color: ACCENT });
  T(s, [{ text: 'Call 1 ← Unit B   5 min', options: { breakLine: true } }, { text: 'Call 2 ← Unit A   4 min' }], { x: M + 0.3, y: 4.65, w: cw - 0.6, h: 0.75, fontSize: 15, color: TEXT });
  T(s, 'Total 9 min', { x: M + 0.3, y: 5.5, w: cw - 0.6, h: 0.5, fontSize: 24, bold: true, color: ACCENT });
  const x = M + cw + 0.4, w = W - cw - 0.4;
  T(s, 'Same 2,500 simulated calls for each strategy · metro fleet of 39 units', { x, y: 1.75, w, h: 0.3, fontSize: 13, color: MUTED });
  const hdr = ['', 'Nearest free', 'Hungarian + pre-positioning'].map((t, i) => ({ text: t, options: { bold: true, fontSize: 13, color: i === 2 ? ACCENT : MUTED, align: i ? 'right' : 'left', fill: { color: CARD } } }));
  const rows = [['Mean response', '15.6 min', '14.1 min'], ['Slowest 5%, critical calls', '33.3 min', '22.0 min'], ['Critical calls within target', '38.6%', '51.4%'], ['All calls within target', '72.8%', '77.2%'], ['Calls delayed > 2× target', '225', '174']];
  s.addTable([hdr, ...rows.map(r => r.map((c, i) => ({ text: c, options: { color: i === 2 ? GOOD : TEXT, bold: i === 2, align: i ? 'right' : 'left', fill: { color: BG } } })))],
    { x, y: 2.15, w, colW: [3.2, 1.6, w - 4.8], fontFace: 'Calibri', fontSize: 15, border: { type: 'solid', pt: 0.75, color: EDGE }, rowH: 0.5, margin: [0, 0.15, 0, 0.15], valign: 'middle', objectName: 'Results table' });
  T(s, 'O(n³) per batch · checked against brute force in 301 tests', { x, y: 5.4, w, h: 0.3, fontSize: 13, color: MUTED });
}

// ============================================================ 9 testing + performance
{
  const s = content('Testing and performance', 'Tested, measured and correct under load',
    '355 JUnit tests cover the algorithms, the DAOs against a real database, concurrency and the full pipeline, and 46 end-to-end checks drive the dashboard in a real browser. Under a load of 3,000 messages a minute, 95 percent of reports finish in under 7 milliseconds with no failures. Concurrency tests fire parallel claims at the same unit and exactly one ever succeeds.');
  const stats = [['355', 'JUnit tests, all passing', TEXT], ['46', 'end-to-end checks in a real browser', TEXT], ['6.9 ms', 'p95 per report at 3,000 messages a minute', ACCENT], ['0', 'double dispatches under parallel claims', TEXT]];
  const cw = (W - 0.6) / 4;
  stats.forEach(([b, l, c], i) => {
    const x = M + i * (cw + 0.2);
    card(s, x, 1.8, cw, 1.85);
    T(s, b, { x: x + 0.3, y: 2.0, w: cw - 0.6, h: 0.8, fontSize: 40, bold: true, color: c });
    T(s, l, { x: x + 0.3, y: 2.85, w: cw - 0.6, h: 0.7, fontSize: 13, color: MUTED });
  });
  const tests = [['Algorithms', 'Hungarian vs brute force (301), priority, surge clustering, unit requirements'], ['Database', 'DAO tests on a real H2 database; idempotent submissions'],
    ['Concurrency', 'parallel claims on the same unit: exactly one succeeds'], ['End to end', 'pipeline, demo scenarios, reset, voice fallback, every dashboard view']];
  tests.forEach(([h, p], i) => {
    const x = M + (i % 2) * (W / 2), y = 4.05 + Math.floor(i / 2) * 1.15;
    T(s, h, { x, y, w: W / 2 - 0.3, h: 0.35, fontSize: 16, bold: true, color: TEXT });
    T(s, p, { x, y: y + 0.37, w: W / 2 - 0.3, h: 0.6, fontSize: 13, color: MUTED });
  });
}

// ============================================================ 10 team
{
  const s = pres.addSlide({ masterName: 'TITLE' });
  s.addShape(pres.shapes.OVAL, { x: 9.2, y: -1.6, w: 6.0, h: 6.0, fill: { color: ACCENT, transparency: 88 }, line: { color: ACCENT, transparency: 100 }, objectName: 'Glow' });
  s.addShape(pres.shapes.OVAL, { x: 10.6, y: 0.0, w: 3.2, h: 3.2, fill: { color: ACCENT, transparency: 80 }, line: { color: ACCENT, transparency: 100 }, objectName: 'Glow small' });
  T(s, 'TEAM', { x: M + 0.2, y: 0.7, w: 8, h: 0.35, fontSize: 14, bold: true, color: ACCENT, charSpacing: 3, objectName: 'Kicker' });
  T(s, 'Members and contributions', { x: M + 0.2, y: 1.1, w: 11, h: 0.8, fontSize: 40, bold: true, color: TEXT, objectName: 'Title' });
  const team = [
    ['Anshuman Vijayvargiya', '1MS25AI009', 'Team lead, core engine', 'Architecture, simulation engine, Hungarian assignment, benchmark harness'],
    ['Lava Hegde', '1MS25AI034', 'Data and persistence', 'Database schema, JDBC DAOs, transactions and row locks, EXPLAIN tuning'],
    ['Khushi KP', '1MS25AI031', 'Language and ML', 'Multilingual extraction, ML model and ONNX export, geocoder'],
    ['Aarnav Vohra', '1MS25AI001', 'Interface and testing', 'Dashboard UI, live updates, voice input, browser tests, docs'],
  ];
  const cw = (W - 0.4 - 0.3) / 2, ch = 1.6;
  team.forEach(([n, u, role, what], i) => {
    const x = M + 0.2 + (i % 2) * (cw + 0.3), y = 2.25 + Math.floor(i / 2) * (ch + 0.25);
    card(s, x, y, cw, ch, { name: 'Member card ' + (i + 1) });
    T(s, [{ text: n, options: { bold: true, color: TEXT } }, { text: '   ' + u, options: { color: MUTED, fontSize: 13 } }], { x: x + 0.3, y: y + 0.22, w: cw - 0.6, h: 0.4, fontSize: 18 });
    T(s, role, { x: x + 0.3, y: y + 0.65, w: cw - 0.6, h: 0.3, fontSize: 13, bold: true, color: ACCENT });
    T(s, what, { x: x + 0.3, y: y + 0.98, w: cw - 0.6, h: 0.5, fontSize: 13, color: MUTED });
  });
  T(s, [{ text: 'Live: ', options: { color: MUTED } }, { text: LINK, options: { hyperlink: { url: 'https://' + LINK }, color: ACCENT } }],
    { x: M + 0.2, y: 6.15, w: 9, h: 0.45, fontSize: 20, bold: true, objectName: 'Link' });
  T(s, 'Guide: Shweta M  ·  Dept. of AIML, MSRIT', { x: M + 0.2, y: 6.65, w: 9, h: 0.3, fontSize: 13, color: MUTED });
  s.addNotes('Our team: Anshuman led the project and built the core engine and the Hungarian assignment; Lava built the database layer with JDBC, transactions and row locks; Khushi built the multilingual extraction, the ML model and the geocoder; Aarnav built the dashboard, live updates, voice input and the browser tests. The system is live at the link on screen; we will now show a demo.');
}

pres.writeFile({ fileName: OUT }).then(async (f) => { await applyTheme(OUT, THEME); console.log('wrote', f); });
