# Emergency Dispatch Copilot: Final Build Prompt (Java, JDBC, Spring Boot, ML)

> This single prompt is complete. **Do not ask the user any questions.** Wherever something is ambiguous, make a sensible decision, record it in the README under "Decisions", and continue. Work phase by phase, commit after each meaningful step, and make sure the app runs after every phase.

## 1. What this is

A **multilingual triage and decision-support prototype for emergency dispatchers**. A caller's messy report (spoken or typed, in English, Hindi, Kannada, or code-mixed Hinglish/Kanglish) is turned into a structured, geocoded, prioritized incident on a live map. The system recommends which response units to send, tracks them as they move, and handles many simultaneous incidents.

Honest framing (put it in the README and a small UI footer): this is a **prototype on simulated data**. It supports a human dispatcher and never replaces one. Dispatch in the prototype means a simulated unit starts moving after the operator approves (or auto-approves in demo mode). Location is a best guess from landmarks with a confidence level and an uncertainty circle, and the operator can correct it.

**Audience and bar:** this should look and read like the work of a strong second-year or later CS/AI student: real engineering, a trained ML component, an optimization component, measured benchmarks, and a dramatic live demo.

## 2. Hard requirements

- **Java 21 (JDK) and plain JDBC are mandatory.** Use `java.sql` (`DataSource`/`Connection`, `PreparedStatement`, `ResultSet`) with hand-written DAOs and explicit transactions. **No** JPA, Hibernate, Spring Data, or `JdbcTemplate`. HikariCP is allowed for pooling only. Default DB is embedded **H2** (file mode, zero setup), switchable to **MySQL/PostgreSQL** via config only.
- Spring Boot 3.x (Maven) is used for HTTP, SSE, and configuration only. Keep the domain engine free of Spring dependencies where practical.
- Frontend: static HTML, CSS, and vanilla JS (ES modules) in `src/main/resources/static`, no build step. Map via Leaflet + OpenStreetMap, centered on Bengaluru.
- The whole app must run with **no API keys and no internet** (all external services have local fallbacks). With keys or internet it upgrades automatically.
- Prefer core JDK features: `java.time`, records, sealed types, streams, `java.util.concurrent`, `java.net.http.HttpClient`.
- JUnit 5 tests throughout.

## 3. Phase 0: DESIGN.md (before any code)

Write `DESIGN.md` at the repo root as the UI source of truth.

- **Mood:** dark, calm, high-contrast control room (air-traffic-control meets modern ops dashboard). Dense but uncluttered.
- **Palette** (CSS variables): background, surface, elevated surface, border, text, muted text; semantic colors for priority (critical/high/medium/low), unit status (available, en route, on scene, returning, unavailable), and one accent. State contrast targets.
- **Typography:** one UI font, one monospace font (IDs, timestamps, coordinates), a type scale.
- **Tokens:** spacing, radius, shadow, z-index.
- **Components:** top bar (clock, live indicator, sim speed), incident card, incident detail panel (extracted fields with confidence chips and evidence spans, original message, priority factor breakdown, status timeline), unit marker and unit row, map pins by priority (critical pulses), uncertainty circle, route line, input panel (mic with waveform, text box, language selector, sample chips, "Run demo scenario"), toast, empty state, surge banner, benchmark view, model-comparison view, replay scrubber, coverage heatmap legend.
- **Motion:** pin drop and pulse, card slide-in, animated queue reorder, smooth unit movement along routes, route draw-on, field-by-field fill-in for streaming extraction. Respect `prefers-reduced-motion`.
- **Accessibility:** keyboard shortcuts, focus states, ARIA live region for new incidents, never color-only priority (add icon and label).

Implement tokens in `static/css/tokens.css`. No hard-coded colors elsewhere.

## 4. Phase 1: Core system (must be fully demo-ready before Phase 2)

### 4.1 Packages (`com.example.dispatch`)

`domain`, `persistence`, `pipeline`, `extraction`, `geo`, `dispatch`, `sim`, `ml`, `web`.

### 4.2 Persistence with JDBC

Schema in `resources/db/schema.sql`, applied at startup by a `SchemaInitializer` (runs the script through JDBC; no Flyway/Liquibase).

Tables: `units`, `incidents`, `incident_reports` (deduplicated extra reports), `assignments`, `incident_events` (audit timeline), `priority_factors`, `places` (gazetteer), `operator_corrections`, `sim_runs`, `benchmark_results`. Use primary and foreign keys, `NOT NULL`, and indexes (`incidents(status, priority_score)`, `assignments(incident_id)`, `assignments(unit_id)`, `incident_events(incident_id, at)`).

- One DAO interface plus one JDBC implementation per aggregate, with try-with-resources and explicit row mappers. Every query uses bound parameters.
- A `TransactionRunner` helper (`setAutoCommit(false)`, commit/rollback). Multi-step actions (create incident + report + event; assign units + update unit status + events; preempt and re-queue) run in single transactions. Use `SELECT ... FOR UPDATE` row locking when claiming a unit so two concurrent assignments can never take the same unit.
- Batch inserts for seeding. SQL aggregates for stats and analytics. Filtered, paginated history queries.
- The app restores its state from the database after restart.

### 4.3 Pipeline (per incoming message)

1. **Normalize** and detect language/script (English, Hindi in Devanagari or transliterated, Kannada in Kannada script or transliterated, code-mixed).
2. **Extract** structured JSON: incident type (FIRE, MEDICAL, ACCIDENT, CRIME, RESCUE, OTHER), severity 1-5, people affected, hazards (fire, smoke, trapped, bleeding, unconscious, flooding, weapon), vulnerable groups (child, elderly, pregnant), location phrase, one-line English summary. Every field has a confidence and an **evidence span** (the text that justified it).
   - `Extractor` interface with three implementations behind a selector: `RuleBasedExtractor` (keyword/pattern fallback, multilingual, always available, default in tests), `MlExtractor` (the trained model from Phase 2), and `LlmExtractor` (HTTP call via `java.net.http.HttpClient`, key in `ANTHROPIC_API_KEY`, model name in config, strict JSON schema prompt with validation, timeouts, and fallback on failure).
3. **Geocode** the location phrase with a bundled gazetteer `resources/data/bengaluru_places.json` (about 150 landmarks, junctions, flyovers, metro stations, hospitals, fire and police stations, and neighbourhoods, each with coordinates and aliases including Hindi and Kannada names), loaded into the `places` table. Use fuzzy matching (Jaro-Winkler or normalized edit distance plus alias lookup). Handle "near / opposite / behind / next to" by returning the anchor with a confidence and an offset. Low confidence still places an approximate pin with an uncertainty radius, and the operator can drag it to correct it (stored in `operator_corrections`).
4. **Score priority** (0-100) with a transparent weighted formula (severity, people at risk, hazards, vulnerable groups, waiting time, extraction confidence). Persist and return the per-factor breakdown.
5. **Deduplicate:** a new report within about 300 m and a short window of a compatible open incident is linked as an extra report that raises confidence and priority.
6. **Assign** units (see 4.4), compute ETA and route.
7. **Broadcast** every change over SSE.

### 4.4 Assignment and routing

- Required unit types depend on incident type and severity (for example a critical fire needs a fire engine plus an ambulance).
- Strategies behind an `AssignmentStrategy` interface: `NearestFreeStrategy` (the naive baseline), `PriorityGreedyStrategy`, and `HungarianBatchStrategy` (optimal batch assignment weighted by priority and ETA). Config selects the active one; the default is the best performing. Preemption of a lower-priority unit is allowed by config, and the preempted incident is re-queued and flagged.
- `RoutingService`: `OsrmRoutingService` (configurable URL, public demo server) with fallback to `GraphRoutingService` (A*/Dijkstra over a bundled simplified road graph `resources/data/road_graph.json` covering the core demo area), then to a haversine estimate with an urban speed factor. Return a polyline and ETA. Apply a **time-of-day traffic multiplier** (rush hour vs. night) to ETAs.

### 4.5 Simulation engine

- Seed about 12 units (ambulances, fire engines, police) at real stations and hospitals.
- Scheduled tick (1 s) with a speed multiplier (default accelerated, UI slider, pause/resume/reset). Unit states: AVAILABLE -> EN_ROUTE -> ON_SCENE -> RETURNING -> AVAILABLE. Incident states: NEW -> ASSIGNED -> UNITS_EN_ROUTE -> ON_SCENE -> RESOLVED.
- Deterministic with a seed. Every state change is written through the DAOs.
- **Scenario runner:** scripted timed sequences of 5-6 mixed-language messages (including a surge scenario, "monsoon flooding in Bellandur") runnable with one click.

### 4.6 REST API and SSE

`POST /api/messages`, `GET /api/incidents`, `GET /api/incidents/{id}`, `PATCH /api/incidents/{id}` (operator correction), `POST /api/incidents/{id}/resolve`, `GET /api/units`, `GET /api/stream` (SSE: `incident.created`, `incident.updated`, `unit.updated`, `assignment.created`, `sim.state`, `surge.detected`, `extraction.partial`), `POST /api/sim/{pause|resume|reset}`, `POST /api/sim/speed`, `POST /api/scenarios/{name}/run`, `GET /api/history?type=&status=&from=&to=&page=`, `GET /api/analytics/summary`, `GET /api/health` (reports the active extractor, routing backend, assignment strategy, and DB).

Validate input, cap message length, return clear errors via a global handler, and never log full messages at INFO.

### 4.7 Frontend

Follow `DESIGN.md` strictly. Layout: map in the center, live priority-sorted incident queue on the left, details and units on the right, input panel docked at the bottom, and a stats strip (open incidents, average response time, units available, messages processed).

- Input: mic (Web Speech API with `en-IN`, `hi-IN`, `kn-IN`) with waveform and interim transcript, text box fallback, language selector, sample chips, "Run demo scenario".
- Map: priority pins with pulse, uncertainty circles, draggable pins to correct, smoothly moving unit markers, animated routes, click-to-focus linking incidents and units.
- Responsive down to tablet; graceful on mobile.

**Phase 1 done when:** `mvn test` passes, `mvn spring-boot:run` serves the dashboard at `http://localhost:8080`, and with zero configuration the demo scenario shows pins appearing, the queue reordering, units dispatching and moving, and incidents resolving. Data persists across restarts.

## 5. Phase 2: The upgrades that make it stand out

Build these in this order. If time runs short, finish items 5.1 to 5.4 completely rather than doing all of them halfway.

### 5.1 Baseline vs. optimized, side by side (benchmark)

- A **benchmark harness** that runs the same seeded set of N simulated incidents (default 500, with realistic time-of-day and spatial distributions, and a surge period) against two strategies in separate simulation instances: `NearestFreeStrategy` vs. the optimized strategy.
- Metrics: mean and p95 response time overall and for critical incidents, percentage of incidents served within target, unit utilization, and unserved or delayed count. Persist to `benchmark_results`.
- UI "Benchmark" view: two live maps or timelines running the same seed side by side with a running metrics comparison, then a final results table and chart. Also expose it as `POST /api/benchmarks/run` and a CLI main class that prints the table.
- Report the real numbers in the README. Do not hard-code or fake results.

### 5.2 Trained ML model for code-mixed incident text

- `ml/` folder with Python scripts (scikit-learn, optionally Hugging Face) that:
  1. **Generate a synthetic labeled dataset** (about 5,000 messages) from templates across English, Hindi, Kannada, and code-mixed variants with transliteration noise, typos, vague locations, and filler. Use separate seeds for train, validation, and a held-out test set. Document clearly that the data is synthetic and its limits.
  2. Train and compare: (a) TF-IDF char n-grams + logistic regression, (b) a small neural baseline, and (c) optionally a fine-tuned multilingual transformer (MuRIL or IndicBERT) only if a GPU or enough resources are available (skip gracefully otherwise). Predict incident type and severity.
  3. Report accuracy, macro-F1, confusion matrices, and severity within-one-level accuracy on the held-out set, saved as JSON for the UI.
  4. Export the best deployable model to **ONNX** (`resources/models/`).
- Java `MlExtractor` runs inference with ONNX Runtime for Java. If the ONNX model or runtime is missing, fall back to a **pure-Java TF-IDF + logistic regression** implementation whose weights are exported by the Python script to JSON, so the app still runs without Python or native libraries.
- UI "Models" view: a table comparing rule-based, ML, and LLM extractors on the same held-out set with the metrics above, plus per-message predictions with confidence.
- Include a `make` or shell script and README steps to retrain, and commit pretrained artifacts so the app works out of the box.

### 5.3 Optimization beyond "nearest unit"

- **Hungarian batch assignment** (implement the algorithm yourself in Java and unit test it against brute force on small instances).
- **Ambulance pre-positioning:** estimate incident demand by time of day and area (kernel density over historical simulated incidents stored in the DB), then solve a maximal-coverage / p-median style placement for idle units (greedy plus local-search improvement). Show a **coverage heatmap** and unit repositioning moves on the map, shifting as simulated time of day changes. Include the benchmark effect of pre-positioning on vs. off.

### 5.4 Surge and mass-casualty detection

- Sliding-window spatiotemporal clustering (DBSCAN-style implemented in Java) over incoming reports. When a cluster exceeds thresholds, emit `surge.detected`, merge duplicates, escalate priority, show a surge banner with a cluster outline on the map, and switch assignment to surge mode (prioritize by lives at risk, and request "mutual aid" units that appear on the map after a delay). Use the flooding scenario to demo it. Test with synthetic bursts.

### 5.5 Live streaming extraction

- While speech is interim, send partial text to `POST /api/messages/partial` (debounced). The server returns progressive extraction, and the UI fills fields in order (type, then location pin moving as the phrase develops, then severity and priority updating) with the confidence chips changing. The final transcript commits the incident. Make sure partial updates never create duplicate incidents.

### 5.6 Time-machine replay

- A replay scrubber that rebuilds any past period of the simulation from `incident_events` and unit position snapshots (store position snapshots at a coarse interval in a `unit_snapshots` table). Play, pause, speed, and jump controls on the map.

### 5.7 Engineering rigor (do all of these)

- **Concurrency tests:** many threads submitting messages at once must never double-book a unit, and a failed assignment must roll back fully (tests with H2).
- **Load test:** a Java-based load generator (no external tools) sending 500+ messages per minute, reporting throughput and p50/p95/p99 latency for the pipeline stages. Show pool settings and an `EXPLAIN` of a key query **before and after** adding its index, with the findings in the README.
- **Human-in-the-loop feedback:** operator corrections (location, type, severity) are logged; add an offline evaluation that measures how a simple correction-aware re-ranker (for example boosting gazetteer aliases learned from corrections) improves location resolution on a held-out set, and report the numbers.
- **Explainability:** every priority score shows its factor breakdown and every extracted field shows confidence and evidence.

## 6. Testing summary

Unit tests for extractors (at least 40 labeled messages across languages), gazetteer matching, priority scorer (monotonicity), dedup, all assignment strategies (no double booking, preemption), Hungarian vs. brute force, routing fallbacks, simulation transitions, clustering, DAOs against H2 (CRUD, rollback, constraints, pagination), pipeline integration, and a test that the app boots and the demo scenario completes with no API keys and no network. Print an evaluation summary for the extractors.

## 7. Deliverables

- `mvn test` passes. `mvn spring-boot:run` serves the app. A single command runs the benchmark and prints results. Pretrained model artifacts are committed.
- `README.md` with: overview and honest limitations, setup and configuration (including switching H2 to MySQL/PostgreSQL and enabling the LLM extractor), a Mermaid architecture diagram, a Mermaid ER diagram, a "How JDBC is used" section (DAO pattern, prepared statements, transactions, row locking), the API summary, **the real benchmark, model, load-test, and EXPLAIN results**, a "Decisions" section, and a 3-minute **demo script** (which messages to play, what to point out, and the benchmark view as the closer).
- `DESIGN.md` as written in Phase 0.

## 8. Working agreements

- Order: Phase 0, then schema and DAOs, then pipeline with the rule-based extractor, then gazetteer and geocoding, then priority and assignment, then simulation, then API and SSE, then frontend (Phase 1 complete), then Phase 2 items 5.1 to 5.7 in order, then polish.
- Keep code simple and readable, with small classes. Do not add features outside this spec.
- Never fabricate results; every number in the README must come from actually running the code.
- Finish with a summary of what was built, how to run the demo, and what could come next.
