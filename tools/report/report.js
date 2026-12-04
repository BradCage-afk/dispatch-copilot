// Generates the project report (.docx) in the MSRIT AIML OOP-with-Java report format.
const fs = require('fs');
const path = require('path');
const d = require('docx');
const {
  Document, Packer, Paragraph, TextRun, ImageRun, Table, TableRow, TableCell, AlignmentType, WidthType, BorderStyle,
  ShadingType, PageNumber, Footer, Bookmark, PageReference, PositionalTab, PositionalTabAlignment,
  PositionalTabRelativeTo, PositionalTabLeader, LevelFormat, NumberFormat, PageBreak, TabStopType, VerticalAlign,
  ExternalHyperlink,
} = d;

const FIG = '/tmp/claude-1002/report/fig/';
const FONT = 'Times New Roman';
const BODY = 24;                 // 12 pt
const LINE = 360;                // 1.5 line spacing
const CONTENT_W = 8669;          // A4 11906 - 1.25" (1800) - 1" (1440), DXA
const MAX_W_PX = 575, MAX_H_PX = 800;

// ------------------------------------------------------------------ helpers
const figs = [], tabs = [], heads = [];
let chap = 0, sec = 0, sub = 0, figN = 0, tabN = 0, eqN = 0, bm = 0;
const nextBm = (p) => `${p}_${++bm}`;

function runs(text, base = {}) {
  // **bold**, *italic*, `code`
  const out = [];
  const re = /(\*\*[^*]+\*\*|\*[^*]+\*|`[^`]+`)/g;
  let last = 0, m;
  while ((m = re.exec(text))) {
    if (m.index > last) out.push(new TextRun({ text: text.slice(last, m.index), ...base }));
    const t = m[0];
    if (t.startsWith('**')) out.push(new TextRun({ text: t.slice(2, -2), bold: true, ...base }));
    else if (t.startsWith('`')) out.push(new TextRun({ text: t.slice(1, -1), font: 'Consolas', size: 21, ...base }));
    else out.push(new TextRun({ text: t.slice(1, -1), italics: true, ...base }));
    last = m.index + t.length;
  }
  if (last < text.length) out.push(new TextRun({ text: text.slice(last), ...base }));
  return out;
}
const P = (text, o = {}) => new Paragraph({ alignment: AlignmentType.JUSTIFIED, spacing: { after: 120, line: LINE }, children: runs(text), ...o });
const Bul = (text, level = 0) => new Paragraph({ numbering: { reference: 'bul', level }, alignment: AlignmentType.JUSTIFIED, spacing: { after: 60, line: LINE }, children: runs(text) });
const Num = (text, ref = 'num') => new Paragraph({ numbering: { reference: ref, level: 0 }, alignment: AlignmentType.JUSTIFIED, spacing: { after: 60, line: LINE }, children: runs(text) });
const blank = () => new Paragraph({ children: [] });
const pb = () => new Paragraph({ children: [new PageBreak()] });

function chapter(title) {
  chap++; sec = 0; figN = 0; tabN = 0; eqN = 0;
  const id = nextBm('ch');
  heads.push({ level: 0, label: `${chap}`, title: title.toUpperCase(), id });
  return [
    new Paragraph({ pageBreakBefore: true, alignment: AlignmentType.LEFT, spacing: { after: 120 },
      children: [new TextRun({ text: `Chapter ${chap}`, bold: true, size: 32, font: FONT })] }),
    new Paragraph({ heading: d.HeadingLevel.HEADING_1, alignment: AlignmentType.CENTER, spacing: { after: 360 },
      children: [new Bookmark({ id, children: [new TextRun({ text: title.toUpperCase() })] })] }),
  ];
}
function H2(title) {
  sec++; sub = 0;
  const id = nextBm('s'); const label = `${chap}.${sec}`;
  heads.push({ level: 1, label, title, id });
  return new Paragraph({ heading: d.HeadingLevel.HEADING_2, children: [new Bookmark({ id, children: [new TextRun({ text: `${label}  ${title}` })] })] });
}
function H3(title) {
  sub++;
  const id = nextBm('ss'); const label = `${chap}.${sec}.${sub}`;
  heads.push({ level: 2, label, title, id });
  return new Paragraph({ heading: d.HeadingLevel.HEADING_3, children: [new Bookmark({ id, children: [new TextRun({ text: `${label}  ${title}` })] })] });
}
function pngSize(file) {
  const b = fs.readFileSync(file);
  return { w: b.readUInt32BE(16), h: b.readUInt32BE(20) };
}
function figure(file, caption, maxW = MAX_W_PX, maxH = MAX_H_PX) {
  figN++;
  const f = FIG + file, { w, h } = pngSize(f);
  const s = Math.min(maxW / w, maxH / h);
  const id = nextBm('fig'); const label = `Fig. ${chap}.${figN}`;
  figs.push({ label, caption, id });
  return [
    new Paragraph({ alignment: AlignmentType.CENTER, keepNext: true, spacing: { before: 120, after: 60 },
      children: [new ImageRun({ type: 'png', data: fs.readFileSync(f), transformation: { width: Math.round(w * s), height: Math.round(h * s) },
        altText: { title: caption, description: caption, name: file } })] }),
    new Paragraph({ alignment: AlignmentType.CENTER, spacing: { after: 240 },
      children: [new Bookmark({ id, children: [new TextRun({ text: `${label}  `, bold: true, size: 22 }), new TextRun({ text: caption, size: 22 })] })] }),
  ];
}
// two figures side by side in a borderless table (each keeps its own number and caption)
function figurePair(a, b, maxH) {
  const none = { style: BorderStyle.NONE, size: 0, color: 'FFFFFF' };
  const nb = { top: none, bottom: none, left: none, right: none, insideHorizontal: none, insideVertical: none };
  const half = Math.floor(CONTENT_W / 2);
  const mk = ([file, cap]) => new TableCell({ borders: nb, width: { size: half, type: WidthType.DXA }, verticalAlign: VerticalAlign.BOTTOM, children: figure(file, cap, 280, maxH) });
  return [new Table({ width: { size: half * 2, type: WidthType.DXA }, columnWidths: [half, half], borders: nb, rows: [new TableRow({ cantSplit: true, children: [mk(a), mk(b)] })] }),
    new Paragraph({ spacing: { after: 120 }, children: [] })];
}
const border = { style: BorderStyle.SINGLE, size: 4, color: '808080' };
const borders = { top: border, bottom: border, left: border, right: border };
function cell(text, w, head = false, align = AlignmentType.LEFT) {
  return new TableCell({
    borders, width: { size: w, type: WidthType.DXA }, verticalAlign: VerticalAlign.CENTER,
    shading: head ? { fill: 'D9E2F3', type: ShadingType.CLEAR, color: 'auto' } : undefined,
    margins: { top: 50, bottom: 50, left: 90, right: 90 },
    children: String(text).split('\n').map(line => new Paragraph({ alignment: align, children: runs(line, { size: 20, bold: head || undefined }) })),
  });
}
function table(caption, headers, rows, rel) {
  tabN++;
  const total = rel.reduce((a, b) => a + b, 0);
  const widths = rel.map(r => Math.floor(CONTENT_W * r / total));
  widths[widths.length - 1] += CONTENT_W - widths.reduce((a, b) => a + b, 0);
  const id = nextBm('tab'); const label = `Table ${chap}.${tabN}`;
  tabs.push({ label, caption, id });
  return [
    new Paragraph({ alignment: AlignmentType.CENTER, keepNext: true, spacing: { before: 200, after: 80 },
      children: [new Bookmark({ id, children: [new TextRun({ text: `${label}  `, bold: true, size: 22 }), new TextRun({ text: caption, size: 22 })] })] }),
    new Table({
      width: { size: CONTENT_W, type: WidthType.DXA }, columnWidths: widths,
      rows: [
        new TableRow({ tableHeader: true, children: headers.map((h, i) => cell(h, widths[i], true)) }),
        ...rows.map(r => new TableRow({ cantSplit: true, children: r.map((c, i) => cell(c, widths[i], false, i > 0 && /^[\d.,%+\-−±×~ ]+(ms|min|%|s)?$/.test(String(c)) ? AlignmentType.CENTER : AlignmentType.LEFT)) })),
      ],
    }),
    new Paragraph({ spacing: { after: 160 }, children: [] }),
  ];
}
function equation(text) {
  eqN++;
  return new Paragraph({
    tabStops: [{ type: TabStopType.CENTER, position: Math.round(CONTENT_W / 2) }, { type: TabStopType.RIGHT, position: CONTENT_W }],
    spacing: { before: 120, after: 120 },
    children: [new TextRun({ text: '\t' }), ...runs(text, { italics: false }), new TextRun({ text: `\t(${chap}.${eqN})` })],
  });
}
function code(lines) {
  return lines.split('\n').map((l, i, a) => new Paragraph({
    spacing: { after: 0, line: 240 }, indent: { left: 360 },
    shading: { fill: 'F2F2F2', type: ShadingType.CLEAR, color: 'auto' },
    border: i === 0 ? { top: { style: BorderStyle.SINGLE, size: 4, color: 'BFBFBF', space: 4 } } : i === a.length - 1 ? { bottom: { style: BorderStyle.SINGLE, size: 4, color: 'BFBFBF', space: 4 } } : undefined,
    children: [new TextRun({ text: l || ' ', font: 'Consolas', size: 18 })],
  })).concat([new Paragraph({ spacing: { after: 120 }, children: [] })]);
}
function leaderLine(left, id, indent = 0, bold = false, firstTab = 1300) {
  return new Paragraph({
    indent: { left: indent, hanging: indent ? 0 : 0 }, spacing: { after: 40, line: 300 },
    tabStops: [...(left.includes('\t') ? [{ type: TabStopType.LEFT, position: indent + firstTab }] : []), { type: TabStopType.RIGHT, position: CONTENT_W, leader: 'dot' }],
    children: [new TextRun({ text: left + '\t', bold }), id ? new PageReference(id) : new TextRun('')],
  });
}
const centered = (text, size, o = {}) => new Paragraph({ alignment: AlignmentType.CENTER, spacing: { after: 80 }, children: [new TextRun({ text, size, ...o })] });

// ------------------------------------------------------------------ content
const TITLE = 'Dispatch Copilot: A Multilingual Emergency Dispatch Assistant with Optimal Unit Assignment';
const STUDENTS = [['Anshuman Vijayvargiya', '1MS25AI009'], ['Lava Hegde', '1MS25AI034'], ['Khushi KP', '1MS25AI031'], ['Aarnav Vohra', '1MS25AI001']];

const body = [];
const add = (...xs) => xs.flat().forEach(x => body.push(x));

// ---------------- Chapter 1
add(chapter('Introduction'));
add(H2('General Introduction'));
add(P('When a person calls the emergency number 112 in Bengaluru, a dispatcher must understand what happened, where it happened and how serious it is, and then decide which ambulance, fire engine or police vehicle to send. Callers are often frightened, they mix English with Hindi or Kannada, and they describe places by landmarks ("near Silk Board signal") rather than by address. All of this is typed and decided by hand while the next call is already waiting.'));
add(P('**Dispatch Copilot** is a Java application that assists the dispatcher at each of these steps. It reads a free-text or spoken report in English, Hindi, Kannada or a code-mixed form, extracts the incident type, severity, number of people, hazards and vulnerable persons with the evidence for each field, finds the place on a map of Bengaluru, computes an explainable priority score, and assigns units using the Hungarian algorithm. A live dashboard shows the ranked queue, the units moving along real roads, surges of related calls, and the reasons behind every decision.'));
add(P('The project is built as an exercise in object-oriented design with Java 21. Each concern sits behind an interface (`Extractor`, `AssignmentStrategy`, `RoutingService`, `DispatchStore`), so implementations can be swapped and compared. Data is stored with plain JDBC so that transactions, row locks and indexes are written and understood explicitly rather than hidden behind a framework. Spring Boot is used only to serve HTTP and live updates.'));
add(H2('Problem Statement'));
add(P('Design and implement an object-oriented system that converts unstructured, multilingual emergency reports into structured, geolocated and prioritised incidents, assigns the most suitable available units so that total response time is minimised, and presents every decision with its supporting evidence, while remaining correct when many reports arrive concurrently.'));
add(H2('Objectives of the Project'));
['Extract incident type, severity, people count, hazards and vulnerable persons from English, Hindi, Kannada and code-mixed text, with the matching words shown as evidence.',
  'Resolve landmark descriptions to coordinates using a gazetteer of 165 Bengaluru places with fuzzy matching and a confidence radius.',
  'Rank incidents with a transparent weighted priority score whose every term is visible to the dispatcher.',
  'Assign units optimally with the Hungarian algorithm and compare it against nearest-free and priority-greedy strategies on identical workloads.',
  'Keep the database consistent under concurrent requests using JDBC transactions and `SELECT … FOR UPDATE` row locks.',
  'Detect surges of related calls (DBSCAN) and pre-position idle ambulances where demand is expected.',
  'Provide a usable live dashboard, including voice input that works in any browser.'].forEach(t => add(Num(t)));
add(H2('Project Deliverables'));
['A runnable Java 21 application (Maven project, `./start.sh`) with a live web dashboard on port 8085, also published at the permanent link https://dispatch-copilot.anshuman140307.workers.dev.',
  'Source code in a version-controlled Git repository with 132 Java classes.',
  'An automated test suite of 355 JUnit tests and a 46-check end-to-end browser audit.',
  'A reproducible benchmark harness, a load-test tool and an EXPLAIN-plan analysis tool.',
  'A trained machine-learning extractor exported to ONNX, with a Python training notebook and evaluation.',
  'This report and the presentation deck.'].forEach(t => add(Bul(t)));
add(H2('Current Scope'));
add(P('The system covers the Bengaluru metropolitan area with a simulated fleet of 39 units of five types: ambulances, bike ambulances (first responders), fire engines, police vehicles and SDRF rescue teams. Calls are typed, spoken or generated by demo scenarios; units move on a simulated clock along routes from an OpenStreetMap road graph. The system is a decision-support prototype operating on simulated data and is not connected to a real emergency network.'));
add(H2('Future Scope'));
['Integration with a telephony gateway so that live calls are transcribed automatically.',
  'Live traffic feeds instead of the time-of-day traffic model.',
  'Fine-tuned multilingual transformer models (for example MuRIL) for higher severity accuracy.',
  'Coverage of other cities by loading their gazetteers, stations and road graphs.',
  'Role-based access and an audited deployment on a managed PostgreSQL database.'].forEach(t => add(Bul(t)));

// ---------------- Chapter 2
add(chapter('Project Organization'));
add(H2('Software Process Model'));
add(P('The project followed the **incremental model**. The requirements were fixed early in a written specification, but the system was delivered in working increments, each of which was tested before the next began. This suited a semester project: a usable core existed after the first increment, and later increments (machine learning, surge detection, voice input) could be added without disturbing what already worked.'));
add(table('Increments delivered', ['Increment', 'Content', 'Verified by'], [
  ['1. Core', 'Domain classes, JDBC schema and DAOs, rule-based extraction, gazetteer geocoding', 'DAO tests, 48 labelled extraction cases'],
  ['2. Engine', 'Priority scoring, Hungarian assignment, simulation clock, routing', 'Hungarian property tests (301), engine transition tests'],
  ['3. Dashboard', 'REST API, Server-Sent Events, map, queue, details panel', 'Pipeline integration test, browser audit'],
  ['4. Intelligence', 'ML extractor (ONNX), surge detection, pre-positioning, correction learning', 'Held-out evaluation, ONNX parity test'],
  ['5. Evaluation', 'Benchmark harness, load test, EXPLAIN analysis, replay', 'Benchmark runs over 5 seeds'],
  ['6. Usability', 'Quick-report form, guided tour, undo, voice input in every browser', '46-check browser audit'],
], [1.2, 3.2, 2.2]));
add(H2('Roles and Responsibilities'));
add(P('The work was divided by layer so that each member owned one part of the architecture end to end, while design reviews and testing were shared.'));
add(table('Roles and responsibilities', ['Member', 'Role', 'Responsibilities'], [
  [STUDENTS[0][0], 'Team lead, core engine', 'Architecture, simulation engine, assignment strategies, benchmark harness'],
  [STUDENTS[1][0], 'Data and persistence', 'Database schema, JDBC DAOs, transactions and locking, EXPLAIN analysis'],
  [STUDENTS[2][0], 'Language and ML', 'Extraction rules, multilingual lexicon, ML model training and ONNX export, geocoder'],
  [STUDENTS[3][0], 'Interface and testing', 'Dashboard UI, live updates, voice input, browser tests, documentation'],
], [1.6, 1.6, 3.4]));

// ---------------- Chapter 3
add(chapter('Literature Survey'));
add(H2('Introduction'));
add(P('The project draws on four bodies of work: optimal assignment, the location and relocation of emergency vehicles, routing and spatial analysis, and the processing of multilingual text and speech. This chapter summarises the work used and the gap the project addresses.'));
add(H2('Related Works'));
add(P('**Optimal assignment.** Kuhn introduced the Hungarian method for the assignment problem [1], and Munkres showed that it runs in polynomial time [2]. Given a cost matrix of units against incidents, it finds the assignment of minimum total cost. Most dispatch software instead sends the nearest free unit, which is optimal for one incident at a time but not for several incidents competing for the same units. This project applies the Hungarian method to batches of waiting incidents and measures the difference.'));
add(P('**Ambulance location and relocation.** Church and ReVelle formulated the maximal covering location problem, which places facilities so that as much demand as possible lies within a target distance [3]. Brotcorne, Laporte and Semet reviewed ambulance location and relocation models and distinguished static placement from dynamic relocation during the day [4]. Gendreau, Laporte and Semet showed that relocating idle ambulances in real time improves coverage [5]. The pre-positioning module here combines a kernel density estimate of demand [6] with a greedy maximal-coverage choice of standby posts.'));
add(P('**Clustering and routing.** DBSCAN groups points that are dense in space without needing the number of clusters in advance [7]; it is used here to detect surges of related calls. The A* algorithm finds shortest paths with an admissible heuristic [8], and OSRM provides fast routing over OpenStreetMap data [9]. The system uses OSRM when it is reachable and falls back to its own A* search over a 7,194-node road graph.'));
add(P('**Language and speech.** Winkler\'s extension of the Jaro string comparator rewards matching prefixes and is widely used for name matching [10]; it is used here to match misspelt landmarks. Logistic regression over character n-gram TF-IDF features is a strong baseline for short, noisy text [11]. MuRIL is a multilingual model trained on Indian languages and transliterated text [12]. Whisper is a speech recognition model trained on 680,000 hours of multilingual audio and handles Hindi and code-mixed speech [13]. ONNX provides a portable format for running trained models from Java [14].'));
add(P('**Object-oriented design.** The design follows the interface-based patterns described by Gamma et al. [15], in particular Strategy (assignment and routing), Observer (engine listeners and live updates) and Data Access Object, and the guidance of Bloch on immutability, records and enums [16].'));
add(H2('Conclusion of Survey'));
add(P('Each technique exists separately, but published dispatch tools rarely combine multilingual extraction with explainable priority, optimal batch assignment and coverage-aware relocation in a single system that can be measured end to end. The survey also shows that the comparison between strategies must be made on identical workloads, which is why the project includes its own benchmark harness.'));

// ---------------- Chapter 4
add(chapter('Project Management Plan'));
add(H2('Schedule of the Project'));
add(P('The project ran from August to December 2026. Fig. 4.1 shows the schedule; design work overlapped with the end of requirements, and testing ran alongside the later implementation increments.'));
add(figure('gantt.png', 'Project schedule (Gantt chart)'));
add(H2('Risk Identification'));
add(table('Risks and mitigations', ['Risk', 'Impact', 'Mitigation'], [
  ['Code-mixed text defeats keyword rules', 'Wrong type or severity', 'Hybrid extractor: trained ML model with a rule-based safety floor; evidence shown for review'],
  ['External routing service unavailable', 'No routes or ETAs', 'Fallback chain: OSRM, then A* over a local road graph, then straight-line estimate'],
  ['Two requests claim the same unit', 'Double dispatch', 'One JDBC transaction per claim with SELECT … FOR UPDATE; tested with 3 concurrency tests'],
  ['Browser has no speech service (Brave, Firefox)', 'Voice input fails', 'Built-in Whisper model runs inside the browser; automatic fallback'],
  ['No GPU for large models', 'Cannot fine-tune MuRIL', 'Lightweight TF-IDF model exported to ONNX; MuRIL left as future work'],
  ['Schedule slip', 'Features incomplete', 'Incremental model: every increment was usable on its own'],
], [2.2, 1.6, 3.4]));

// ---------------- Chapter 5
add(chapter('Software Requirement Specifications'));
add(H2('Purpose'));
add(P('This chapter specifies the functional and non-functional requirements of Dispatch Copilot. It is intended for the developers, the evaluators of the course and any future maintainer.'));
add(H2('Project Scope'));
add(P('The system accepts emergency reports, turns them into structured incidents, ranks them, assigns and routes units, and visualises the city in real time. It also provides tools to evaluate its own decisions: a strategy benchmark, an extractor comparison, a replay of past events and a searchable history.'));
add(H2('Overall Description'));
add(H3('Product Perspective'));
add(P('Dispatch Copilot is a self-contained client-server application. The server is a single Java process that embeds the simulation engine and serves a browser dashboard. It uses an embedded H2 database by default and can use PostgreSQL or MySQL instead without code changes, because all SQL is written against JDBC with a small dialect layer.'));
add(H3('Product Features'));
['Multilingual text and voice reporting with a live preview of the extracted fields.',
  'A quick-report form for the common case (type, place, flags) without typing a sentence.',
  'Gazetteer geocoding with confidence, alternatives and drag-to-correct; corrections improve later matches.',
  'An explainable priority queue with filters, duplicate detection and merging of repeated reports.',
  'Optimal assignment, routing on real roads, preemption for critical incidents and mutual aid during surges.',
  'Pre-positioning of idle ambulances and a coverage heat map.',
  'Benchmark, model comparison, replay and history views; demo scenarios and a guided tour.'].forEach(t => add(Bul(t)));
add(H3('Operating Environment'));
add(P('The server runs on any operating system with Java 21 (tested on Linux, 2 GB RAM). The dashboard runs in a current version of Chrome, Edge, Brave, Firefox or Safari on a desktop or mobile screen.'));
add(H2('External Interface Requirements'));
add(H3('User Interfaces'));
add(P('A single-page dashboard with a top bar (clock, speed, pause, reset), a priority queue on the left, a map in the centre, incident details and units on the right, and a report bar at the bottom. Secondary views (Benchmark, Models, Replay, History, About) are reached from tabs. The interface uses a simple dark theme, keyboard shortcuts and accessible labels.'));
add(H3('Hardware Interfaces'));
add(P('A standard computer with a keyboard and mouse; a microphone is optional for voice input. No special hardware is required.'));
add(H3('Software Interfaces'));
add(table('Software interfaces', ['Interface', 'Purpose'], [
  ['JDBC (H2, PostgreSQL, MySQL)', 'Persistent storage of incidents, units, assignments, events and benchmark results'],
  ['ONNX Runtime for Java', 'Runs the trained extraction model; a pure-Java fallback gives identical results'],
  ['OSRM HTTP API (optional)', 'Road routes and travel times; local A* search is used when it is unreachable'],
  ['OpenStreetMap tiles via Leaflet', 'Base map in the dashboard'],
  ['Web Speech API / Whisper (transformers.js)', 'Speech-to-text in the browser'],
], [2.4, 4.2]));
add(H3('Communication Interfaces'));
add(P('The browser talks to the server over HTTP: JSON REST endpoints for commands and queries, and one Server-Sent Events stream for live updates. A shared worker keeps a single live connection for all open dashboard tabs, which keeps the browser within its limit of six connections per server.'));
add(H2('System Features'));
add(H3('Functional Requirements'));
add(table('Functional requirements', ['ID', 'Requirement'], [
  ['FR1', 'The system shall accept a report of 1 to 1000 characters by text, form or voice.'],
  ['FR2', 'The system shall extract type, severity (1–5), people count, hazards and vulnerable persons with evidence.'],
  ['FR3', 'The system shall resolve the location to a place with a confidence and an uncertainty radius.'],
  ['FR4', 'The system shall merge a report into an open incident of a compatible type within 300 m and 20 minutes.'],
  ['FR5', 'The system shall compute a priority score from 0 to 100 and show the contribution of each factor.'],
  ['FR6', 'The system shall assign units by type using the selected strategy and claim them atomically.'],
  ['FR7', 'The system shall preempt a lower-priority unit for a critical incident that has no free unit.'],
  ['FR8', 'The system shall detect surges and request mutual-aid units.'],
  ['FR9', 'The operator shall be able to correct location, type and severity, and resolve incidents with undo.'],
  ['FR10', 'The system shall benchmark the strategies on identical generated workloads and store the results.'],
  ['FR11', 'The system shall replay recorded unit positions and events, and search incident history.'],
  ['FR12', 'A repeated submission with the same message id shall not create a second incident.'],
], [0.8, 5.8]));
add(H3('Non-Functional Requirements'));
add(table('Non-functional requirements', ['Category', 'Requirement', 'Measured'], [
  ['Performance', 'p95 processing time below 50 ms at 1,000 messages per minute', '6.92 ms at 3,000 msg/min'],
  ['Correctness', 'No unit is assigned to two incidents at once', 'Concurrency tests pass'],
  ['Reliability', 'Routing keeps working without network access', 'Offline fallback chain'],
  ['Explainability', 'Every extracted field and priority factor shows its evidence', 'Shown in the details panel'],
  ['Usability', 'A first-time user can lodge a report in under 30 s', 'Quick-report form, guided tour'],
  ['Portability', 'Runs on H2, PostgreSQL or MySQL without code changes', 'Dialect layer'],
  ['Privacy', 'Voice audio is not sent to third parties when using the built-in model', 'Whisper runs in the browser'],
], [1.4, 3.4, 1.8]));
add(H3('Use Case Description'));
add(table('Use case: Report an emergency', ['Field', 'Description'], [
  ['Actor', 'Dispatcher'],
  ['Pre-condition', 'The dashboard is open and the server is running.'],
  ['Main flow', '1. Dispatcher types or speaks the caller\'s report.\n2. System shows the extracted fields as a live preview.\n3. Dispatcher presses Send.\n4. System geocodes, deduplicates, scores and stores the incident.\n5. System assigns units and shows them moving on the map.'],
  ['Alternate flow', '4a. A compatible open incident exists: the report is merged and the priority rises.\n5a. No unit of a required type is free: the incident waits, or a lower-priority unit is preempted if it is critical.'],
  ['Post-condition', 'The incident is in the queue with assigned units and an audit trail.'],
], [1.6, 5.0]));
add(H3('Use Case Diagram'));
add(figure('usecase.png', 'Use case diagram', 520, 600));

// ---------------- Chapter 6
add(chapter('Design'));
add(H2('Introduction'));
add(P('The design separates what the system decides from how it is stored and how it is shown. The core is plain Java with no framework dependencies, so it can be run in a benchmark with an in-memory store, in tests, or in the live server with JDBC.'));
add(H2('Architecture Design'));
add(P('The system uses a layered architecture (Fig. 6.1). The presentation tier is a browser dashboard; the web tier contains thin Spring controllers and the live-update hub; the core contains the pipeline, extractors, geocoder, simulation engine, strategies and routing; the persistence tier contains DAOs and a transaction runner over JDBC.'));
add(figure('architecture.png', 'Layered architecture of Dispatch Copilot'));
add(P('Fig. 6.2 shows the main classes. `DispatchSystem` assembles the objects by hand (composition root). The engine depends only on the interfaces `AssignmentStrategy`, `DispatchStore` and `RoutingService`; concrete classes are chosen at start-up. This is the Strategy pattern, and it is what makes the benchmark possible: the same engine runs four times with different strategies on the same calls.'));
add(figure('class.png', 'Class diagram of the core'));
add(P('Fig. 6.3 shows the main tables. Every state change of an incident is written to `incident_events`, which gives a complete audit trail and drives the replay view. `operator_corrections` stores location corrections so that the geocoder can learn from them.'));
add(figure('er.png', 'Entity-relationship diagram (main tables)'));
add(H2('User Interface Design'));
add(P('The interface follows a short written design guide: one dark theme, one accent colour per priority level, monospace for numbers and times, and no decoration that does not carry information. The most important element, the queue of open incidents ranked by priority, is always on the left; the map, which needs the most space, is in the centre (Fig. 6.4).'));
add(figure('s_live.png', 'Live dashboard during the city-wide demo scenario'));
add(H2('Low Level Design'));
add(P('Fig. 6.5 traces one report through the system. The controller hands the text to the pipeline, which extracts and geocodes it; the engine scores it, stores it, chooses units and claims them in one transaction; the SSE hub then pushes the changes to every open dashboard.'));
add(figure('sequence.png', 'Sequence diagram: processing one report'));
add(figure('activity.png', 'Activity diagram: from call to dispatch', 575, 600));
add(P('Units and incidents are state machines (Fig. 6.7 and Fig. 6.8). All transitions happen inside the engine under one lock, and each is persisted with an event, so the database always reflects a valid state.'));
add(figure('state_unit.png', 'State diagram of a unit'));
add(figure('state_incident.png', 'State diagram of an incident'));
add(figurePair(['flow_pipeline.png', 'Flowchart of the message pipeline'], ['flow_tick.png', 'Flowchart of one simulation tick'], 620));
add(H2('Conclusion'));
add(P('The design keeps decisions, storage and presentation independent. Interfaces at each boundary allow alternative implementations to be compared fairly, and the event table makes every decision traceable after the fact.'));

// ---------------- Chapter 7
add(chapter('Implementation'));
add(H2('Tools Introduction'));
add(table('Development tools', ['Tool', 'Use'], [
  ['JDK 21, Maven 3.9', 'Compiler and build; Maven manages dependencies and runs tests'],
  ['Git and GitHub', 'Version control (private repository)'],
  ['JUnit 5', 'Unit and integration tests'],
  ['Playwright (headless Chromium)', 'End-to-end browser audit and screenshots'],
  ['Python 3, scikit-learn', 'Training the extraction model and exporting it to ONNX'],
  ['VS Code, PuTTY SSH tunnel', 'Editing and remote testing'],
], [2.4, 4.2]));
add(H2('Technology Introduction'));
add(P('**Java 21** provides records for immutable value types (`GeoPoint`, `Route`, `Pick`), enums with behaviour (`UnitType` carries its travel-speed factor), switch expressions and pattern matching. **JDBC** with the **HikariCP** pool is used for all database access. **Spring Boot 3.5** is used only for the embedded web server, JSON and Server-Sent Events. **ONNX Runtime** runs the trained model. The front end uses plain JavaScript modules, **Leaflet** for the map and **transformers.js** to run Whisper in the browser.'));
add(H2('Overall View of the Project'));
add(table('Packages and their responsibilities', ['Package', 'Main classes', 'Responsibility'], [
  ['domain', 'Incident, Unit, Extraction, UnitType, Hazard', 'Entities, value objects and enums'],
  ['extraction', 'RuleBasedExtractor, LanguageDetector, Lexicon', 'Language detection and rule-based field extraction'],
  ['ml', 'MlExtractor, OnnxClassifier, TfidfFeaturizer', 'Trained model and evaluation'],
  ['geo', 'Geocoder, JaroWinkler, GraphRoutingService', 'Place matching and routing'],
  ['dispatch', 'Hungarian, PriorityScorer, SurgeDetector', 'Decision algorithms'],
  ['sim', 'SimulationEngine, JdbcDispatchStore, Fleet', 'Clock, state machines, scenarios, benchmark'],
  ['persistence', 'TransactionRunner, Jdbc*Dao', 'SQL, transactions, locking'],
  ['pipeline', 'MessagePipeline, LoadTestMain', 'End-to-end processing of a report'],
  ['web', 'ApiController, SseHub, SpeechConfig', 'HTTP endpoints and live updates'],
], [1.2, 2.8, 2.6]));
add(H2('Explanation of Algorithms'));
add(H3('Priority Score'));
add(P('Each incident receives a score between 0 and 100 from seven normalised factors r_i in [0, 1] with fixed weights w_i. A surge bonus of 10 points is added when the incident belongs to a detected surge.'));
add(equation('S = 100 × Σ w_i · r_i  (+10 if in a surge)'));
add(P('The weights are severity 0.45, people 0.15, hazards 0.15, vulnerable persons 0.10, waiting time 0.05, extraction confidence 0.05 and corroborating reports 0.05. Because the score is a sum of visible terms, the details panel can show exactly why one incident ranks above another.'));
add(H3('Hungarian Assignment'));
add(P('For each unit type, the engine builds a cost matrix C where c_ij is the travel time of free unit i to waiting incident j, divided by a priority weight so that urgent incidents are preferred. The Hungarian method finds the permutation σ that minimises the total cost in O(n³) time:'));
add(equation('min_σ Σ_i c_{i,σ(i)}'));
add(P('Unlike the nearest-free rule, this can send the second-nearest unit to one incident so that the nearest unit remains for another, lowering the total. The implementation pads rectangular matrices with dummy rows or columns and is checked by 301 property tests against brute force on small matrices.'));
add(code(`public interface AssignmentStrategy {
    String name();
    List<Pick> assign(List<Need> needs, List<Unit> free, EtaFunction eta);
}
// Implementations: NearestFreeStrategy, PriorityGreedyStrategy, HungarianBatchStrategy`));
add(H3('Atomic Claim with Row Locks'));
add(P('A claim must take every picked unit or none. The store opens one transaction, locks each unit row with `SELECT … FOR UPDATE`, checks that it is still dispatchable, and writes the assignment and an event. Any conflict throws an exception and the whole transaction is rolled back.'));
add(code(`for (Pick p : picks) {
    Unit u = d.units().lockById(c, p.unitId())          // SELECT ... FOR UPDATE
            .orElseThrow(() -> new ClaimConflictException("unknown unit"));
    if (!u.status.dispatchable() || d.assignments().countOpenForUnit(c, u.id) > 0)
        throw new ClaimConflictException("unit " + u.id + " is " + u.status);
    u.status = UnitStatus.EN_ROUTE;
    d.units().update(c, u);
    d.assignments().insert(c, i.id, u.id, strategy, etaS, distanceM, source, now);
}`));
add(H3('Geocoding with Jaro-Winkler'));
add(P('The geocoder first looks for an exact alias of a place (for example "silk board", "silkboard", "ಸಿಲ್ಕ್ ಬೋರ್ಡ್"). If none matches, it compares the location phrase with every alias using the Jaro-Winkler similarity [10], which favours strings that share a prefix:'));
add(equation('sim_w = sim_j + ℓ · p · (1 − sim_j)'));
add(P('where sim_j is the Jaro similarity, ℓ the length of the common prefix (up to 4) and p = 0.1. Relations such as "near" or "opposite" widen the uncertainty radius. Operator corrections are stored and used to re-rank candidates: on repeated phrasings, top-1 accuracy rose from 90.0% to 97.0%.'));
add(H3('Surge Detection and Pre-positioning'));
add(P('DBSCAN [7] groups recent incidents that lie within 1.2 km of each other in a 30-minute window; a group of four or more is a surge. Incidents in a surge receive the priority bonus and the engine requests mutual-aid units. Every 15 simulated minutes, a kernel density estimate of demand for the current hour is computed, and idle ambulances are moved to standby posts chosen greedily to maximise the demand covered within the target time [3], [5].'));
add(H3('Machine-Learning Extractor'));
add(P('Incident type and severity are predicted by logistic regression over character n-gram TF-IDF features [11], trained in Python on 6,000 synthetic multilingual messages and exported to ONNX [14]. The Java side runs the ONNX model, or an equivalent pure-Java implementation whose outputs match to within 8.4 × 10⁻⁶. A safety floor raises the predicted severity when strong danger words are present, so that the model can never under-rate an obvious emergency.'));
add(H2('Implementation of Modules'));
add(P('**Extraction module.** `LanguageDetector` identifies the script and language; `RuleBasedExtractor` applies the multilingual lexicon and returns each field with its evidence span; `MlExtractor` replaces type and severity with the model\'s prediction. `ExtractorSelector` chooses the extractor at run time.'));
add(P('**Geocoding and routing module.** `Gazetteer` holds 165 places and their aliases; `Geocoder` returns a `LocationResolution` with alternatives. `FallbackRoutingService` tries OSRM, then `GraphRoutingService` (A* on the OSM graph), then a straight-line estimate, so a route is always available.'));
add(P('**Simulation engine.** `SimulationEngine` advances a simulated clock, moves units along their routes, applies state transitions, rescoring, assignment, preemption and pre-positioning, and notifies listeners. It is used unchanged by the live server and the benchmark harness.'));
add(P('**Persistence module.** Each table has a DAO interface and a JDBC implementation. `TransactionRunner` begins a transaction, runs a lambda with the connection, and commits or rolls back. `SchemaInitializer` creates the schema and indexes; an index on (status, priority) reduced the open-queue query on 100,000 rows from 12.80 ms to 2.26 ms.'));
add(P('**Web and live-update module.** `ApiController` exposes REST endpoints; `SseHub` broadcasts engine events to all clients. The dashboard shares one connection across tabs through a `SharedWorker`.'));
add(P('**Voice module.** In Chrome and Edge the browser\'s speech service is used. Brave and Firefox do not provide one, so the dashboard records the microphone, resamples to 16 kHz and transcribes it with the Whisper base model [13] running in a Web Worker. The model files are served by the application itself, so the audio never leaves the computer.'));
add(H2('Object-Oriented Concepts Applied'));
add(table('OOP concepts and where they are used', ['Concept', 'Where it is used'], [
  ['Abstraction and interfaces', 'Extractor, AssignmentStrategy, RoutingService, DispatchStore, each DAO'],
  ['Polymorphism', 'The engine calls strategy.assign() without knowing which strategy it holds'],
  ['Encapsulation', 'Units change state only through engine methods; DAOs hide SQL'],
  ['Inheritance', 'FallbackRoutingService composes and delegates to other RoutingService implementations'],
  ['Enums with behaviour', 'UnitType.travelFactor(), IncidentStatus, Hazard weights'],
  ['Records (immutable values)', 'GeoPoint, Route, Pick, Need, PriorityFactor'],
  ['Generics and collections', 'Field<T>, Page<T>, maps of units, priority queues'],
  ['Exception handling', 'ClaimConflictException triggers rollback; DataAccessException wraps SQLException'],
  ['Multithreading', 'Scheduled ticker, synchronized engine, concurrent request threads, thread pools in the load test'],
  ['Design patterns', 'Strategy, Observer (EngineListener), DAO, Composition Root, Template (transaction runner)'],
], [2.0, 4.6]));
add(H2('Conclusion'));
add(P('The implementation consists of 132 Java classes organised in nine packages and about 2,800 lines of front-end JavaScript. Core logic is independent of the web framework, which allowed it to be tested and benchmarked in isolation.'));
add(P('**Deployment.** The server runs on a Linux machine and is published over HTTPS through a Cloudflare tunnel. A small Cloudflare Worker gives it a permanent address, **https://dispatch-copilot.anshuman140307.workers.dev**, and forwards each request to the current tunnel. Where a network buffers the live event stream, the dashboard detects this within six seconds and polls `/api/events` once a second instead. Setting the `DISPATCH_PASSWORD` environment variable protects every page and API call with a shared password (HTTP Basic authentication), while `/api/health` stays open for monitoring. A Dockerfile and a Fly.io configuration are also provided for hosting the application as a container.'));

// ---------------- Chapter 8
add(chapter('Testing'));
add(H2('Introduction'));
add(P('Testing was carried out at four levels: unit tests of individual algorithms, integration tests against a real database, end-to-end tests in a real browser, and performance tests under load. All 355 automated tests pass.'));
add(H2('Testing Tools and Environment'));
add(P('JUnit 5 runs the unit and integration tests through Maven (`mvn test`). Integration tests use an isolated in-memory H2 database per test. The browser audit (`tools/ui_audit.py`) drives headless Chromium with Playwright and checks 46 behaviours of the dashboard. Tests were run on Linux with Java 21.'));
add(table('Automated test suites', ['Test class', 'Tests', 'What it checks'], [
  ['HungarianTest', '301', 'Optimality against brute force on random matrices, rectangular padding'],
  ['GeocoderTest', '9', 'Aliases, fuzzy matches, scripts, relations, ambiguity'],
  ['EngineTransitionsTest', '6', 'Unit and incident state transitions, preemption, requeue'],
  ['DaoTest', '5', 'CRUD, paging and history filters'],
  ['DemoScenarioIT', '5', 'Each demo scenario runs to completion with consistent state'],
  ['StrategiesTest / RoutingTest', '4 / 4', 'Strategy behaviour; routing fallback chain'],
  ['ConcurrencyIT', '3', 'Parallel claims never double-assign a unit'],
  ['PriorityScorerTest / SurgeDetectorTest', '3 / 3', 'Score bounds and ordering; DBSCAN clusters'],
  ['UnitRequirementsTest', '3', 'Unit types requested for each incident and fleet'],
  ['ExtractionCasesTest', '2', '48 labelled multilingual messages: type, location, severity range'],
  ['Others (6 classes)', '7', 'Dedup, pre-positioning, ML parity, correction re-rank, pipeline, evaluation'],
], [2.6, 0.8, 3.2]));
add(H2('Test Cases'));
add(table('Selected test cases', ['ID', 'Input / action', 'Expected result', 'Status'], [
  ['TC1', '"silk board ke paas aag lagi hai, log phase hai"', 'FIRE, severity ≥ 4, Silk Board Junction, Hindi (romanized)', 'Pass'],
  ['TC2', '"ಮೆಜೆಸ್ಟಿಕ್ ಹತ್ತಿರ ಅಪಘಾತ" (Kannada)', 'ACCIDENT at Majestic', 'Pass'],
  ['TC3', 'Same message id sent twice', 'One incident only (idempotent)', 'Pass'],
  ['TC4', 'Second report 150 m away, 5 min later', 'Merged; report count 2; priority raised', 'Pass'],
  ['TC5', '8 threads claim the same unit', 'Exactly one claim succeeds', 'Pass'],
  ['TC6', 'Empty text / 1,001 characters', 'HTTP 400 with a clear message', 'Pass'],
  ['TC7', 'Critical incident, no free ambulance', 'A lower-priority ambulance is preempted', 'Pass'],
  ['TC8', '4 floods within 1 km in 20 min', 'Surge detected; mutual aid requested', 'Pass'],
  ['TC9', 'OSRM unreachable', 'Route from local A* graph', 'Pass'],
  ['TC10', 'Reset after the monsoon scenario', 'All units back at stations; queue empty', 'Pass'],
  ['TC11', 'Hard refresh with 8 tabs open', 'Units and queue reload; one live connection', 'Pass'],
  ['TC12', 'Voice input in a browser without a speech service', 'Falls back to built-in Whisper and creates the incident', 'Pass'],
  ['TC13', 'Dashboard opened through the public link (network buffers the live stream)', 'Switches to polling within 6 s; clock, reports and Reset all update', 'Pass'],
  ['TC14', 'DISPATCH_PASSWORD set; request with no or wrong password', 'HTTP 401; correct password gives 200; /api/health stays open', 'Pass'],
], [0.6, 2.4, 2.8, 0.8]));

// ---------------- Chapter 9
add(chapter('Results & Performance Analysis'));
add(H2('Result Snapshots'));
add(P('**Live preview while typing.** As the dispatcher types a code-mixed report, the extracted fields appear below the input with the words that support them, before anything is submitted (Fig. 9.1).'));
add(figure('s_preview.png', 'Live extraction preview for a Hinglish report'));
add(P('**Incident details.** Selecting an incident shows the original message with evidence highlighted, every extracted field with its confidence, the priority breakdown and the assigned units with their ETAs (Fig. 9.2).'));
add(figure('s_detail.png', 'Incident details with evidence and priority breakdown', 300, 470));
add(P('**Quick report.** The form lets a dispatcher lodge a report with three clicks: choose a type, search a place and tick the flags (Fig. 9.3).'));
add(figure('s_quick.png', 'Quick-report form', 420, 430));
add(P('**Surge detection.** In the monsoon scenario, flood and rescue calls cluster around Bellandur. The system draws the surge area, raises the priorities and requests mutual aid; the banner at the top announces it (Fig. 9.4).'));
add(figure('s_surge.png', 'Surge detected around Bellandur in the monsoon scenario'));
add(P('**Coverage heat map.** The heat map shows expected demand for the current hour and the standby posts chosen for idle ambulances (Fig. 9.5).'));
add(figure('s_heat.png', 'Demand heat map and pre-positioned units'));
add(P('**Replay.** Every unit position and event is recorded, so any past period can be replayed with the event log alongside (Fig. 9.6).'));
add(figure('s_replay.png', 'Replay view with the event log'));
add(P('**Mobile layout.** The dashboard adapts to a phone screen (Fig. 9.7).'));
add(figure('s_mobile.png', 'Dashboard on a mobile screen', 220, 440));
add(H2('Comparison Results'));
add(P('The benchmark generates 500 incidents over 120 simulated hours, including a surge of 30 related calls, and runs every strategy on exactly the same calls. This is repeated with five random seeds (2,500 incidents per strategy).'));
add(table('Strategy comparison, metro fleet (39 units)', ['Metric', 'Nearest free', 'Priority greedy', 'Hungarian', 'Hungarian + pre-positioning'], [
  ['Mean response (min)', '15.58', '15.72', '15.67', '**14.10**'],
  ['p95 response (min)', '44.50', '41.50', '39.50', '**37.17**'],
  ['Critical mean (min)', '11.48', '11.88', '11.72', '**9.43**'],
  ['Critical p95 (min)', '33.33', '28.17', '27.17', '**22.00**'],
  ['Within target (%)', '72.80', '73.92', '74.00', '**77.24**'],
  ['Critical within target (%)', '38.57', '38.57', '37.14', '**51.43**'],
  ['Delayed > 2× target', '225', '203', '196', '**174**'],
  ['Preemptions', '70', '37', '37', '37'],
], [2.2, 1.1, 1.2, 1.1, 1.6]));
add(table('Effect of fleet size (mean response, minutes)', ['Fleet', 'Units', 'Nearest free', 'Hungarian + pre-positioning', 'Improvement'], [
  ['Compact', '12', '39.39', '34.11', '13.4%'],
  ['City', '26', '18.13', '15.72', '13.3%'],
  ['Metro (default)', '39', '15.58', '14.10', '9.5%'],
], [1.6, 0.8, 1.4, 2.0, 1.2]));
add(table('Extractor comparison on 500 held-out messages', ['Extractor', 'Type acc.', 'Severity acc.', 'Severity ±1', 'Location top-1'], [
  ['Rule-based', '85.0%', '21.8%', '60.2%', '98.4%'],
  ['ML without safety floor', '91.4%', '81.6%', '99.4%', '98.4%'],
  ['ML with safety floor (deployed)', '91.4%', '61.4%', '85.4%', '98.4%'],
], [2.6, 1.0, 1.1, 1.0, 1.1]));
add(P('The deployed model gives up some exact severity accuracy because the safety floor deliberately rounds up when danger words are present: over-rating a call costs a unit, while under-rating it can cost a life.'));
add(H2('Performance Analysis'));
add(figure('c_metro.png', 'Response times by strategy (metro fleet)'));
add(P('Batch assignment alone mainly improves the tail (p95 falls from 44.5 to 39.5 minutes), because it avoids leaving one incident with a distant unit. Adding pre-positioning moves idle ambulances towards expected demand and improves every metric, including the mean.'));
add(figure('c_target.png', 'Share of incidents reached within the target time'));
add(P('The largest gain is for critical incidents: the share reached within target rises from 38.6% to 51.4%, and the critical p95 falls by a third, from 33.3 to 22.0 minutes.'));
add(figure('c_fleet.png', 'Mean response time for three fleet sizes'));
add(figure('c_models.png', 'Extractor comparison'));
add(P('**Throughput and latency.** An in-process load test sent 1,500 messages at 3,000 messages per minute with 32 threads. All were processed with no failures; the median end-to-end time was 3.07 ms, p95 6.92 ms and p99 33.78 ms (Fig. 9.12), well within the 50 ms requirement.'));
add(figure('c_latency.png', 'Per-stage latency at 3,000 messages per minute'));
add(table('Other measurements', ['Measurement', 'Before', 'After'], [
  ['Open-queue query, 100,000 rows (EXPLAIN)', '12.80 ms (table scan)', '2.26 ms (index)'],
  ['Geocoder top-1, repeated phrasings', '90.0%', '97.0% with corrections'],
  ['Geocoder top-1, new phrasings', '89.0%', '91.0% with corrections'],
  ['ONNX vs Java model output difference', '—', '8.4 × 10⁻⁶ (max)'],
  ['Whisper (base) transcription, 5 s clip, CPU', '—', '≈ 5 s in the browser'],
], [3.2, 1.6, 1.8]));

// ---------------- Chapter 10
add(chapter('Conclusion & Scope for Future Work'));
add(H2('Findings and Suggestions'));
['Optimal batch assignment with pre-positioning reduced mean response time by 9.5% and critical p95 by 34% over the nearest-free rule on the same calls.',
  'A small trained model nearly quadrupled exact severity accuracy over keyword rules (21.8% to 81.6%) while keeping type accuracy above 91%.',
  'Learning from operator corrections improved geocoding of repeated phrasings from 90% to 97%.',
  'Explicit transactions and row locks kept the system correct under concurrent claims, and an index cut the main query time by 82%.',
  'More units help most when the fleet is small; beyond about 26 units, better placement matters more than more vehicles.'].forEach(t => add(Bul(t)));
add(H2('Significance of the Work'));
add(P('The project shows that a dispatcher\'s main decisions can be supported by transparent, measurable methods instead of opaque automation: every field shows its evidence, every score shows its terms, and every strategy is compared on identical workloads. It also demonstrates the value of object-oriented design for research: because each decision sits behind an interface, alternatives could be swapped and measured without changing the engine.'));
add(H2('Limitations'));
['All calls, units and travel times are simulated; results indicate relative, not absolute, performance.',
  'The training data is synthetic, so the reported accuracies are upper bounds for real calls.',
  'The gazetteer covers 165 places; unknown places fall back to a low-confidence estimate.',
  'Traffic is modelled by time of day rather than measured live.'].forEach(t => add(Bul(t)));
add(H2('Directions for Future Work'));
['Evaluate on anonymised real call transcripts in collaboration with an emergency service.',
  'Fine-tune MuRIL or a similar model on GPU for higher severity accuracy.',
  'Use live traffic and hospital bed availability in routing and destination choice.',
  'Learn the priority weights from outcome data while keeping them interpretable.'].forEach(t => add(Bul(t)));

// ---------------- Chapter 11 references
const REFS = [
  'H. W. Kuhn, "The Hungarian method for the assignment problem," Naval Research Logistics Quarterly, Vol. 2, No. 1–2, 1955, pp. 83–97.',
  'J. Munkres, "Algorithms for the assignment and transportation problems," Journal of the Society for Industrial and Applied Mathematics, Vol. 5, No. 1, 1957, pp. 32–38.',
  'R. Church and C. ReVelle, "The maximal covering location problem," Papers of the Regional Science Association, Vol. 32, 1974, pp. 101–118.',
  'L. Brotcorne, G. Laporte and F. Semet, "Ambulance location and relocation models," European Journal of Operational Research, Vol. 147, No. 3, 2003, pp. 451–463.',
  'M. Gendreau, G. Laporte and F. Semet, "A dynamic model and parallel tabu search heuristic for real-time ambulance relocation," Parallel Computing, Vol. 27, No. 12, 2001, pp. 1641–1653.',
  'B. W. Silverman, Density Estimation for Statistics and Data Analysis, London, Chapman and Hall, 1986.',
  'M. Ester, H.-P. Kriegel, J. Sander and X. Xu, "A density-based algorithm for discovering clusters in large spatial databases with noise," Proc. of the 2nd International Conference on Knowledge Discovery and Data Mining (KDD-96), 1996, pp. 226–231.',
  'P. E. Hart, N. J. Nilsson and B. Raphael, "A formal basis for the heuristic determination of minimum cost paths," IEEE Transactions on Systems Science and Cybernetics, Vol. 4, No. 2, 1968, pp. 100–107.',
  'D. Luxen and C. Vetter, "Real-time routing with OpenStreetMap data," Proc. of the 19th ACM SIGSPATIAL International Conference on Advances in Geographic Information Systems, 2011, pp. 513–516.',
  'W. E. Winkler, "String comparator metrics and enhanced decision rules in the Fellegi-Sunter model of record linkage," Proc. of the Section on Survey Research Methods, American Statistical Association, 1990, pp. 354–359.',
  'F. Pedregosa et al., "Scikit-learn: Machine learning in Python," Journal of Machine Learning Research, Vol. 12, 2011, pp. 2825–2830.',
  'S. Khanuja et al., "MuRIL: Multilingual representations for Indian languages," arXiv preprint arXiv:2103.10730, 2021.',
  'A. Radford, J. W. Kim, T. Xu, G. Brockman, C. McLeavey and I. Sutskever, "Robust speech recognition via large-scale weak supervision," Proc. of the 40th International Conference on Machine Learning (ICML), 2023.',
  'ONNX Project, "Open Neural Network Exchange," https://onnx.ai, accessed Nov. 2026.',
  'E. Gamma, R. Helm, R. Johnson and J. Vlissides, Design Patterns: Elements of Reusable Object-Oriented Software, Reading, MA, Addison-Wesley, 1994.',
  'J. Bloch, Effective Java, Boston, Addison-Wesley, 3rd Edition, 2018.',
];
add(chapter('References'));
REFS.forEach((r, i) => add(new Paragraph({ indent: { left: 540, hanging: 540 }, spacing: { after: 100, line: 300 }, alignment: AlignmentType.JUSTIFIED,
  children: [new TextRun({ text: `[${i + 1}]\t` }), new TextRun({ text: r })], tabStops: [{ type: TabStopType.LEFT, position: 540 }] })));

// ---------------- Chapter 12 appendix: paper draft
add(chapter('Appendix'));
add(new Paragraph({ heading: d.HeadingLevel.HEADING_2, children: [new TextRun('a.  Paper Draft (IEEE format)')] }));
add(centered('Explainable Multilingual Emergency Dispatch with Optimal Batch Assignment and Coverage-Aware Relocation', 28, { bold: true }));
add(centered(STUDENTS.map(s => s[0]).join(', '), 22));
add(centered('Dept. of AIML, M S Ramaiah Institute of Technology, Bengaluru, India', 22, { italics: true }));
add(blank());
add(P('**Abstract**—Emergency dispatchers in Indian cities receive reports in several languages and decide unit assignments by hand. We present Dispatch Copilot, a Java system that extracts structured, evidence-backed incidents from English, Hindi, Kannada and code-mixed text or speech, geocodes landmark descriptions, ranks incidents with an interpretable score, and assigns units with the Hungarian method combined with demand-driven relocation. On 2,500 simulated Bengaluru incidents per strategy, the approach reduced mean response time by 9.5% and 95th-percentile critical response time by 34% compared with nearest-unit dispatch, and raised the share of critical incidents reached within target from 38.6% to 51.4%.'));
add(P('**Index Terms**—emergency dispatch, assignment problem, Hungarian algorithm, ambulance relocation, code-mixed text, explainable AI.'));
add(P('**I. Introduction.** Nearest-unit dispatch is simple but myopic: when several incidents wait at once, it can leave a later incident with a distant unit. Callers also mix languages and describe places by landmarks, so the information needed for dispatch must first be extracted. We address both problems in a single system whose every decision is explained.'));
add(P('**II. Method.** Reports are processed by a hybrid extractor: a TF-IDF logistic-regression model predicts type and severity and a multilingual lexicon supplies the remaining fields with evidence spans; a safety floor prevents under-rating. Places are resolved with exact aliases and Jaro-Winkler similarity, re-ranked by past operator corrections. Priority is a weighted sum of seven normalised factors. Waiting incidents are assigned per unit type with the Hungarian method on a priority-weighted travel-time matrix; units are claimed atomically with row locks. Every 15 minutes idle ambulances are relocated to posts that maximise kernel-density demand covered within the target time; DBSCAN detects surges.'));
add(P('**III. Results.** On a 39-unit fleet, batch assignment lowered p95 response from 44.5 to 39.5 minutes; with relocation, mean response fell from 15.58 to 14.10 minutes and critical p95 from 33.3 to 22.0 minutes. The trained extractor raised exact severity accuracy from 21.8% to 81.6% on 500 held-out messages. The pipeline processed 3,000 messages per minute with a p95 latency of 6.92 ms.'));
add(P('**IV. Conclusion.** Optimal batch assignment and relocation give measurable gains over nearest-unit dispatch, especially for critical incidents, and interpretable extraction and scoring keep the dispatcher in control. Evaluation on real call data is the main next step.'));

// ------------------------------------------------------------------ front matter
const front = [];
// Cover
front.push(
  new Paragraph({ alignment: AlignmentType.RIGHT, spacing: { after: 600 }, children: [new TextRun({ text: 'Department of Artificial Intelligence and Machine Learning', bold: true, size: 24 })] }),
  new Paragraph({ alignment: AlignmentType.CENTER, spacing: { before: 900, after: 80 }, children: [new TextRun({ text: 'A Project Report on', size: 28, italics: true })] }),
  new Paragraph({ alignment: AlignmentType.CENTER, spacing: { before: 120, after: 360 }, children: [new TextRun({ text: TITLE, bold: true, size: 36, color: '1F3864' })] }),
  centered('Submitted in partial fulfillment of the requirements for the award of the degree of', 24),
  new Paragraph({ alignment: AlignmentType.CENTER, spacing: { before: 200, after: 360 }, children: [new TextRun({ text: 'Bachelor of Engineering in Artificial Intelligence and Machine Learning', bold: true, size: 26 })] }),
  new Paragraph({ alignment: AlignmentType.CENTER, spacing: { before: 700, after: 80 }, children: [new TextRun({ text: 'By', size: 24, italics: true })] }),
  ...STUDENTS.map(([n, u]) => new Paragraph({ tabStops: [{ type: TabStopType.LEFT, position: 2200 }, { type: TabStopType.RIGHT, position: 6600 }], spacing: { after: 60 },
    children: [new TextRun({ text: `\t${n}\t${u}`, bold: true, size: 24 })] })),
  new Paragraph({ spacing: { before: 1100 }, alignment: AlignmentType.CENTER, children: [new TextRun({ text: 'As part of the Course', size: 24 })] }),
  centered('Object Oriented Programming with Java – 25AIAEC37', 26, { bold: true }),
  new Paragraph({ spacing: { before: 240 }, alignment: AlignmentType.CENTER, children: [new TextRun({ text: 'Supervised By', size: 24, italics: true })] }),
  centered('Shweta M', 26, { bold: true }),
  centered('Aug 2026 – Dec 2026', 24),
  new Paragraph({ spacing: { before: 1900 }, alignment: AlignmentType.CENTER, children: [new TextRun({ text: 'M S RAMAIAH INSTITUTE OF TECHNOLOGY', bold: true, size: 30, color: '1F3864' })] }),
  centered('(Autonomous Institute, Affiliated to VTU)', 22),
  centered('BANGALORE-560054', 22, { bold: true }),
  new Paragraph({ alignment: AlignmentType.CENTER, children: [new ExternalHyperlink({ link: 'http://www.msrit.edu', children: [new TextRun({ text: 'www.msrit.edu', style: 'Hyperlink', size: 22 })] })] }),
  centered('2026', 24, { bold: true }),
);
const coverPart = front.splice(0);
// Evaluation sheet
const ew = [700, 1500, 2069, 1500, 1500, 1400];
front.push(
  new Paragraph({ alignment: AlignmentType.RIGHT, spacing: { after: 480 }, children: [new TextRun({ text: 'Department of Artificial Intelligence and Machine Learning', bold: true, size: 24 })] }),
  centered('Evaluation Sheet', 32, { bold: true }),
  blank(),
  new Table({ width: { size: CONTENT_W, type: WidthType.DXA }, columnWidths: ew, rows: [
    new TableRow({ children: ['Sl. No', 'USN', 'Name', 'Demonstration of Project (10M)', 'Presentation & Report (10M)', 'Total Marks (20)'].map((h, i) => cell(h, ew[i], true, AlignmentType.CENTER)) }),
    ...STUDENTS.map(([n, u], k) => new TableRow({ height: { value: 600, rule: d.HeightRule.ATLEAST }, children: [String(k + 1), u, n, '', '', ''].map((t, i) => cell(t, ew[i], false, AlignmentType.CENTER)) })),
  ] }),
  new Paragraph({ spacing: { before: 600, after: 120 }, children: [new TextRun({ text: 'Evaluated By', bold: true })] }),
  new Paragraph({ spacing: { after: 120 }, children: [new TextRun({ text: 'Name: Shweta M' })] }),
  new Paragraph({ spacing: { after: 120 }, children: [new TextRun({ text: 'Designation: Assistant Professor Designate' })] }),
  new Paragraph({ spacing: { after: 120 }, children: [new TextRun({ text: 'Signature:' })] }),
);
// Abstract (≤100 words, centred on the page)
const ABSTRACT = 'Dispatch Copilot is a Java 21 decision-support system for emergency dispatch in Bengaluru. It converts free-text or spoken reports in English, Hindi, Kannada and code-mixed language into structured incidents with evidence, geocodes landmark descriptions, ranks incidents with an explainable priority score, and assigns ambulances, fire engines, police, bike ambulances and rescue teams using the Hungarian algorithm with demand-driven pre-positioning. Data is stored through plain JDBC with row-level locking. On 2,500 simulated incidents, the method cut mean response time by 9.5% and critical 95th-percentile response by 34% compared with nearest-unit dispatch, while processing 3,000 messages per minute.';
if (ABSTRACT.split(/\s+/).length > 100) throw new Error('abstract over 100 words: ' + ABSTRACT.split(/\s+/).length);
const evalPart = front.splice(0);
const abstractPart = [
  new Paragraph({ alignment: AlignmentType.CENTER, spacing: { before: 4600 }, children: [new TextRun({ text: 'Abstract', bold: true, size: 32 })] }),
  new Paragraph({ alignment: AlignmentType.JUSTIFIED, indent: { left: 360, right: 360 }, spacing: { before: 360, line: LINE }, children: [new TextRun({ text: ABSTRACT, size: 26 })] }),
];
// Lists and TOC
front.push(new Paragraph({ alignment: AlignmentType.CENTER, spacing: { after: 360 }, children: [new TextRun({ text: 'List of Figures', bold: true, size: 32 })] }));
figs.forEach(f => front.push(leaderLine(`${f.label}\t${f.caption}`, f.id)));
front.push(new Paragraph({ pageBreakBefore: true, alignment: AlignmentType.CENTER, spacing: { after: 360 }, children: [new TextRun({ text: 'List of Tables', bold: true, size: 32 })] }));
tabs.forEach(t => front.push(leaderLine(`${t.label}\t${t.caption}`, t.id)));
front.push(new Paragraph({ pageBreakBefore: true, alignment: AlignmentType.CENTER, spacing: { after: 240 }, children: [new TextRun({ text: 'TABLE OF CONTENTS', bold: true, size: 32 })] }));
front.push(new Paragraph({ spacing: { after: 200 }, tabStops: [{ type: TabStopType.LEFT, position: 1300 }, { type: TabStopType.RIGHT, position: CONTENT_W }],
  children: [new TextRun({ text: 'Chapter No.\tTitle\tPage No.', bold: true })] }));
front.push(new Paragraph({ tabStops: [{ type: TabStopType.RIGHT, position: CONTENT_W }], children: [new TextRun({ text: 'Abstract\tiii', bold: true })] }));
front.push(new Paragraph({ tabStops: [{ type: TabStopType.RIGHT, position: CONTENT_W }], children: [new TextRun({ text: 'List of Figures\tiv', bold: true })] }));
front.push(new Paragraph({ tabStops: [{ type: TabStopType.RIGHT, position: CONTENT_W }], spacing: { after: 160 }, children: [new TextRun({ text: 'List of Tables\tv', bold: true })] }));
heads.filter(h => h.level < 2).forEach(h => front.push(h.level === 0
  ? new Paragraph({ spacing: { before: 140, after: 40 }, children: [new TextRun({ text: `${h.label}\t${h.title}\t`, bold: true }), new PageReference(h.id)],
      tabStops: [{ type: TabStopType.LEFT, position: 700 }, { type: TabStopType.RIGHT, position: CONTENT_W, leader: 'dot' }] })
  : leaderLine(`${h.label}  ${h.title}`, h.id, 700)));

// ------------------------------------------------------------------ document
const footer = new Footer({ children: [new Paragraph({ alignment: AlignmentType.CENTER, children: [new TextRun({ children: [PageNumber.CURRENT], size: 22 })] })] });
const page = { size: { width: 11906, height: 16838 }, margin: { top: 1080, bottom: 1080, left: 1800, right: 1440, footer: 500 } };
const doc = new Document({
  creator: 'Dispatch Copilot team', title: TITLE, description: 'Project report, OOP with Java (25AIAEC37)',
  
  styles: {
    default: { document: { run: { font: FONT, size: BODY } } },
    paragraphStyles: [
      { id: 'Heading1', name: 'Heading 1', basedOn: 'Normal', next: 'Normal', quickFormat: true,
        run: { font: FONT, size: 36, bold: true, color: '000000' }, paragraph: { spacing: { before: 0, after: 360 }, keepNext: true, outlineLevel: 0, alignment: AlignmentType.CENTER } },
      { id: 'Heading2', name: 'Heading 2', basedOn: 'Normal', next: 'Normal', quickFormat: true,
        run: { font: FONT, size: 32, bold: true, color: '000000' }, paragraph: { spacing: { before: 300, after: 140 }, keepNext: true, outlineLevel: 1 } },
      { id: 'Heading3', name: 'Heading 3', basedOn: 'Normal', next: 'Normal', quickFormat: true,
        run: { font: FONT, size: 28, bold: true, color: '000000' }, paragraph: { spacing: { before: 220, after: 100 }, keepNext: true, outlineLevel: 2 } },
    ],
  },
  numbering: { config: [
    { reference: 'bul', levels: [{ level: 0, format: LevelFormat.BULLET, text: '•', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 720, hanging: 360 } } } },
      { level: 1, format: LevelFormat.BULLET, text: '–', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 1080, hanging: 360 } } } }] },
    { reference: 'num', levels: [{ level: 0, format: LevelFormat.DECIMAL, text: '%1.', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 720, hanging: 360 } } } }] },
  ] },
  sections: [
    { properties: { page: { ...page, pageNumbers: { start: 1, formatType: NumberFormat.LOWER_ROMAN } }, },
      footers: { default: new Footer({ children: [] }) }, children: coverPart },
    { properties: { page: { ...page, pageNumbers: { formatType: NumberFormat.LOWER_ROMAN } } }, footers: { default: footer }, children: evalPart },
    { properties: { page: { ...page, pageNumbers: { formatType: NumberFormat.LOWER_ROMAN } } }, footers: { default: footer }, children: abstractPart },
    { properties: { page: { ...page, pageNumbers: { formatType: NumberFormat.LOWER_ROMAN } } }, footers: { default: footer }, children: front.filter(Boolean) },
    { properties: { page: { ...page, pageNumbers: { start: 1, formatType: NumberFormat.DECIMAL } } }, footers: { default: footer }, children: body },
  ],
});
const out = process.argv[2] || '/tmp/claude-1002/report/Dispatch_Copilot_Report.docx';
fs.writeFileSync(out + '.marks.json', JSON.stringify({ figs, tabs, heads }));
Packer.toBuffer(doc).then(b => { fs.writeFileSync(out, b); console.log('wrote', out, b.length, 'bytes;', figs.length, 'figures,', tabs.length, 'tables,', heads.length, 'headings'); });
