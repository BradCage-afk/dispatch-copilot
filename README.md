# Emergency Dispatch Copilot (Bengaluru)

A multilingual triage and decision-support prototype for emergency dispatchers. A caller's messy report (typed or
spoken, in English, Hindi, Kannada, or code-mixed Hinglish / Kanglish) becomes a structured, geocoded, prioritized
incident on a live map. The system recommends which units to send, routes them along real roads, tracks them as they
move, and handles many simultaneous incidents, including surges.

> **Prototype on simulated data.** It supports a human dispatcher and never replaces one. "Dispatch" means a
> simulated unit starts moving after the operator approves (or immediately, in demo mode). Locations are best guesses
> from landmarks, with a confidence and an uncertainty circle, and the operator can drag a pin to correct it.

Built with **Java 21, plain JDBC** (hand-written DAOs, explicit transactions, row locks), Spring Boot 3.5 for HTTP,
SSE and configuration only, vanilla JS + Leaflet, and a scikit-learn model exported to **ONNX**.

---

## Contents

1. [Quick start](#quick-start)
2. [Configuration](#configuration)
3. [Architecture](#architecture)
4. [Data model (ER)](#data-model)
5. [How JDBC is used](#how-jdbc-is-used)
6. [API](#api)
7. [Results (all measured)](#results)
8. [Honest limitations](#honest-limitations)
9. [Decisions](#decisions)
10. [3-minute demo script](#3-minute-demo-script)
11. [What could come next](#what-could-come-next)

---

## Quick start

Requirements: JDK 21 and Maven 3.9 (or the bundled `./mvnw`). No API keys, no database server and no internet needed.

```bash
mvn test                 # 355 tests: unit, DAO (H2), concurrency, pipeline, boot-and-demo, reset
mvn spring-boot:run      # dashboard at http://localhost:8080
```

Open the dashboard, pick **City-wide evening** and press **Run demo scenario**: pins drop, the queue reorders, units
are dispatched along roads and incidents resolve. Data lives in `./data/dispatch.mv.db` and survives restarts.

| Command | What it does |
|---|---|
| `./benchmark.sh [incidents] [hours] [seed] [replications]` | Strategy benchmark, prints the table, stores it in `benchmark_results` |
| `./loadtest.sh [msg/min] [seconds] [threads] [url]` | Load generator: throughput and p50/p95/p99 per pipeline stage |
| `./explain.sh [rows]` | `EXPLAIN` and timing of the queue query before and after its index |
| `./correction-eval.sh` | Offline evaluation of the correction-aware geocoder re-ranker |
| `ml/train.sh` | Regenerate the synthetic dataset and retrain the models (Python) |

**Presenting it.** The **About** tab is a one-page project overview (problem, how it works, architecture, results
read live from your own benchmark and model evaluation). **Settings → Start guided demo** (or the button on About or in
the guide) runs a 9-step tour that drives the app itself: a code-mixed call, the explanation, a flood surge, then the
benchmark and model results.

**Using the dashboard.** A "How to use" guide with the safety disclaimer opens on the first visit (later from **?**
or the footer). Lodge an emergency with **Report emergency** (or **N**, or right-click the map), or type or speak a
call. Other conveniences: queue filters (critical, unassigned, type), live ETA countdowns, a recently-resolved list,
Undo for 5 seconds after dragging a pin or resolving, click-to-follow units with a unit filter, Fit all / Routes /
Circles map toggles, optional sound alerts for critical calls (the tab title also counts them), a **Jump the clock** control (in Settings)
that skips the clock to rush hour or night without counting the skipped time as waiting, a light theme, a **History**
tab with filters and CSV export, and settings remembered in the browser.

**Voice input in every browser.** Chrome and Edge use their built-in speech service. Brave, Firefox and Chromium have
none, so the dashboard falls back to Whisper running inside the page (choose it any time in **Settings → Voice input**).
Download the model once with `tools/get-speech-model.sh` (about 145 MB into `data/asr`, served by the app itself, so
audio never leaves the computer). The microphone only works on `https://` or `http://localhost`: use the SSH tunnel,
not the server's IP address. In Brave, also allow the microphone from the icon on the left of the address bar.

**Deploying.** See [docs/DEPLOY.md](docs/DEPLOY.md): a Cloudflare quick tunnel for demo day, Fly.io (`fly.toml`
and a `Dockerfile` are included) for an always-on link, and why Vercel can't run it. Set `DISPATCH_PASSWORD` on any
public deployment.

**Report and slides.** The project report is `docs/Dispatch_Copilot_Report.docx` (regenerate its figures and text
with the scripts in `tools/report/`).

The scripts run against the packaged jar (`mvn -DskipTests package` builds it).

To keep it running in the background after you log out: `./start.sh` (port 8085 by default, `PORT=8080 ./start.sh`
to change it) and `./stop.sh`. Logs go to `server.log`. From another computer, tunnel the port over SSH
(`ssh -L 8085:localhost:8085 user@host`, or in PuTTY: Connection > SSH > Tunnels, source port 8085, destination
`localhost:8085`) and open http://localhost:8085.

## Configuration

Everything is in `src/main/resources/application.properties` and can be overridden on the command line
(`--dispatch.sim.speed=40`) or with environment variables (`DISPATCH_SIM_SPEED=40`).

**Database.** Embedded H2 file mode by default. To switch, change only the connection properties; the schema
(`db/schema.sql`) is applied through JDBC at startup, with MySQL's dialect differences handled in `Dialect`.

```properties
# PostgreSQL
dispatch.db.url=jdbc:postgresql://localhost:5432/dispatch
dispatch.db.user=dispatch
dispatch.db.password=secret
# MySQL 8
dispatch.db.url=jdbc:mysql://localhost:3306/dispatch
```

**LLM extractor (optional).** Set `ANTHROPIC_API_KEY` and the extractor chain becomes LLM, then trained model, then
rules. The call is a plain `java.net.http.HttpClient` POST to the Messages API with a strict JSON schema
(`output_config.format`), low effort, an 8 s timeout and server-side refusal fallback (`fallbacks: "default"`). Every
answer is validated again in Java, and evidence quotes must be found in the original text or their confidence drops.
Any failure falls back to the next extractor. Model: `dispatch.llm.model=claude-opus-5-5`.

| Property | Default | Meaning |
|---|---|---|
| `dispatch.extractor` | `auto` | `auto`, `llm`, `ml` or `rules` |
| `dispatch.strategy` | `hungarian-batch` | `nearest-free`, `priority-greedy` or `hungarian-batch` |
| `dispatch.routing` | `auto` | `auto` = OSRM, then bundled road graph, then haversine; `offline` skips OSRM |
| `dispatch.auto-approve` | `true` | demo mode; `false` makes the operator approve each recommendation |
| `dispatch.preemption` | `true` | a high-priority call may divert a unit from a much lower-priority one |
| `dispatch.prepositioning` | `true` | move idle ambulances to coverage-optimal standby posts |
| `dispatch.surge-detection` | `true` | DBSCAN surge detection with escalation and mutual aid |
| `dispatch.sim.speed` | `20` | simulated seconds per real second (UI slider 1-60x) |

## Architecture

```mermaid
flowchart LR
  subgraph Browser["Browser: vanilla JS + Leaflet"]
    UI[Live / Benchmark / Models / Replay]
    MIC[Web Speech API mic]
  end
  subgraph Spring["Spring Boot (HTTP, SSE, config only)"]
    API[REST controllers]
    SSE[SseHub: queued sender thread]
  end
  subgraph Core["Plain Java core (no Spring)"]
    PIPE[MessagePipeline]
    LANG[LanguageDetector]
    EXT{ExtractorSelector}
    LLM[LlmExtractor: HttpClient to Claude]
    ML[MlExtractor: ONNX Runtime or pure-Java LR]
    RULES[RuleBasedExtractor]
    GEO[Geocoder: gazetteer + Jaro-Winkler + learned aliases]
    ENG[SimulationEngine: 1 s ticks]
    STRAT[AssignmentStrategy: nearest / greedy / Hungarian]
    PRI[PriorityScorer]
    DED[Deduplicator]
    SURGE[SurgeDetector: DBSCAN]
    PRE[CoveragePrepositioner: KDE + max coverage]
    ROUTE[Routing: OSRM, A* road graph, haversine]
  end
  subgraph Store["Persistence: plain JDBC"]
    DAO[DAOs + TransactionRunner]
    DB[(H2 / PostgreSQL / MySQL)]
  end
  MIC --> UI
  UI -- POST /api/messages --> API
  UI -- EventSource /api/stream --> SSE
  API --> PIPE --> LANG
  PIPE --> EXT --> LLM & ML & RULES
  PIPE --> GEO
  PIPE --> ENG
  ENG --> PRI & DED & STRAT & SURGE & PRE & ROUTE
  ENG -- every state change --> DAO --> DB
  ENG -- events --> SSE
```

Packages under `com.example.dispatch`: `domain`, `persistence`, `pipeline`, `extraction`, `geo`, `dispatch`, `sim`,
`ml`, `web`. `DispatchSystem` assembles everything from plain Java objects, so the CLI tools and tests run the same
code as the server without Spring.

## Data model

```mermaid
erDiagram
  places ||--o{ incidents : "resolved to"
  incidents ||--o{ incident_reports : "has (dedup)"
  incidents ||--o{ assignments : "served by"
  units ||--o{ assignments : "assigned in"
  incidents ||--o{ incident_events : "audit timeline"
  incidents ||--o{ priority_factors : "explained by"
  incidents ||--o{ operator_corrections : "corrected in"
  units ||--o{ unit_snapshots : "replay positions"
  incidents |o--o{ units : "current incident"
  places { varchar id PK; varchar name; varchar kind; double lat; double lon; varchar aliases }
  incidents { bigint id PK; varchar source_key UK; varchar type; int severity; double priority_score; varchar status; bigint created_at }
  units { varchar id PK; varchar type; varchar status; double lat; double lon; bigint incident_id FK }
  assignments { bigint id PK; bigint incident_id FK; varchar unit_id FK; varchar status; int eta_s }
  incident_events { bigint id PK; bigint incident_id FK; bigint at; varchar kind; varchar detail }
  priority_factors { bigint incident_id PK; varchar factor PK; double contribution }
  incident_reports { bigint id PK; bigint incident_id FK; varchar text; bigint received_at }
  operator_corrections { bigint id PK; bigint incident_id FK; varchar field; varchar new_value }
  unit_snapshots { bigint id PK; bigint at; varchar unit_id FK; double lat; double lon }
  sim_runs { bigint id PK; bigint seed; varchar strategy }
  sim_state { varchar k PK; varchar v }
  benchmark_results { bigint id PK; varchar run_label; varchar strategy; varchar metric; double metric_value }
```

Indexes: `incidents(status, priority_score)`, `incidents(created_at)`, `assignments(incident_id)`,
`assignments(unit_id)`, `incident_events(incident_id, at)`, `incident_events(at)`, `unit_snapshots(at)`. Constraints:
primary and foreign keys, `NOT NULL`, `UNIQUE(source_key)` (idempotent messages), `CHECK(severity BETWEEN 1 AND 5)`.

## How JDBC is used

- **No ORM, no Spring JDBC.** `java.sql` only: `DataSource` → `Connection` → `PreparedStatement` → `ResultSet`, with
  try-with-resources everywhere. HikariCP provides the pool and nothing else.
- **DAO pattern.** One interface and one JDBC implementation per aggregate (`IncidentDao`/`JdbcIncidentDao`,
  `UnitDao`, `AssignmentDao`, `EventDao`, `PlaceDao`, `CorrectionDao`, `SimDao`, `BenchmarkDao`, `SnapshotDao`). DAO
  methods take the `Connection`, so a service composes several of them inside one transaction. Rows are mapped by
  explicit row-mapper methods; nullable columns go through small helpers (`Rows`).
- **Bound parameters only.** Every value is a `?` parameter, including the dynamic `WHERE` clause of the paginated
  history query (built from fixed fragments, values bound in order).
- **Explicit transactions.** `TransactionRunner.inTransaction` sets `autoCommit(false)`, commits on success and rolls
  back on any exception. Multi-step actions run as one transaction: creating an incident (incident + factors + first
  report + `CREATED` event), linking a duplicate report, claiming units, preemption, and resolution.
- **Row locking.** Claiming units runs `SELECT ... FROM units WHERE id = ? FOR UPDATE` for each unit, checks that it is
  still dispatchable and holds no open assignment, then writes the unit, the assignment and the event. If any unit is
  taken, the whole claim rolls back. `ConcurrencyIT` races 16 threads for the same two ambulances (exactly one wins),
  injects a crash after the second of three units (nothing survives the rollback), and fires 120 concurrent messages
  through the pipeline (no unit ever holds two open assignments; engine and database agree).
- **Batching and aggregates.** Seeding uses JDBC batches (gazetteer, units, 1,500 history incidents, benchmark rows,
  position snapshots). Statistics are SQL aggregates (`COUNT`, `AVG(first_arrival_at - created_at)`, `GROUP BY`).
  Timestamps are epoch milliseconds so that arithmetic is portable across H2, PostgreSQL and MySQL.
- **Restart safety.** On boot, `DispatchSystem` reloads units, open incidents and their assignments, and restores the
  simulated clock from `sim_state`; units en route get new routes and carry on (`DemoScenarioIT.stateSurvivesRestart`).

## API

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/messages` | `{text, messageId?}`; full pipeline; `messageId` makes it idempotent |
| POST | `/api/messages/partial` | progressive extraction for streaming speech (nothing persisted) |
| GET | `/api/incidents` | open incidents by priority |
| GET | `/api/incidents/{id}` | detail: fields with evidence, factors, reports, assignments, timeline |
| PATCH | `/api/incidents/{id}` | operator correction of `type`, `severity`, `lat`/`lon` (logged) |
| POST | `/api/incidents/{id}/resolve` · `/approve` | resolve; approve recommended units (manual mode) |
| GET | `/api/units` · `/api/places` | units with current routes; gazetteer |
| GET | `/api/stream` | SSE: `incident.created`, `incident.updated`, `unit.updated`, `assignment.created`, `sim.state`, `surge.detected`, `extraction.partial`, `benchmark.progress`, ... |
| POST | `/api/sim/{pause\|resume\|reset}` · `/api/sim/speed` | simulation control |
| GET/POST | `/api/scenarios` · `/api/scenarios/{name}/run` | `demo`, `monsoon`, `preemption` |
| GET | `/api/history?type=&status=&from=&to=&page=&size=` | filtered, paginated history |
| GET | `/api/analytics/summary` | SQL aggregates plus pipeline latency percentiles |
| GET | `/api/health` | active extractor, routing backends, strategy, database |
| POST/GET | `/api/benchmarks/run` · `/api/benchmarks/latest` | run (progress over SSE) and stored results |
| GET/POST | `/api/models` · `/api/models/evaluate-llm` | extractor comparison on the held-out set |
| GET | `/api/coverage` · `/api/basemap` · `/api/replay` | heatmap, offline basemap, time-machine data |

Errors are JSON (`{status, error, message}`) from one `@RestControllerAdvice`. Messages are capped at 1,000
characters, validated with Bean Validation, and never logged.

## Results

Every number below was produced by running the code in this repository (November 2026, 4-core Linux VM, JDK 21).
Re-run the listed command to reproduce it.

### Dispatch strategies (`./benchmark.sh`)

The same seeded stream (500 calls over 120 simulated hours, rush-hour and night patterns, plus a 30-call flood surge in
Bellandur), the same 12 units and the same offline road-graph routing, for each variant. Pooled over 5 seeds
(2,500 calls per variant). Targets: critical 8 min, high 12, medium 15, low 20.

| Metric | Nearest free (baseline) | Priority greedy | **Hungarian batch** | Hungarian + pre-positioning |
|---|---:|---:|---:|---:|
| Mean response (min) | 40.00 | 42.88 | **34.55** | 34.89 |
| p95 response (min) | 143.67 | 170.50 | **120.33** | 123.33 |
| Critical mean (min) | **17.75** | 19.01 | 20.03 | 19.87 |
| Critical p95 (min) | **43.83** | 48.33 | **43.83** | 51.50 |
| Within target (%) | 39.12 | 38.68 | 40.72 | **42.28** |
| Critical within target (%) | **28.57** | 27.14 | 22.86 | 27.14 |
| Delayed (> 2× target) | 959 | 926 | **836** | 864 |
| Unit utilization (%) | 44.40 | 44.39 | 42.58 | 42.07 |
| Preemptions | 207 | 103 | 78 | 74 |
| Unserved | 0 | 0 | 0 | 0 |

What this shows, honestly:
- **Hungarian batch is the best overall strategy**: mean response −13.6%, p95 −16.2% and delayed calls −12.8% compared
  with the nearest-free baseline, while using units slightly less. It is the default.
- **Pre-positioning** gives the best within-target rate (+3.2 points over the baseline, +1.6 over Hungarian alone) at
  a small cost in mean response.
- **Critical calls are not better served by the optimized strategies.** There are only about 65 critical calls across
  the five seeds, and the baseline does best mainly through preemption: first-come-first-served leaves more units
  driving to low-priority calls, which a critical call can then take (207 preemptions against 78). A reserve rule
  (keep the last free unit for serious calls) was tried during development: in that measurement (an earlier engine
  build) it moved the Hungarian critical mean only from 17.4 to 17.0 minutes while worsening overall mean response,
  so it was removed.
- Absolute response times are long because 12 units cover roughly 700 km² of road network at rush-hour speeds. That is
  a property of the scenario, not of the strategies.

### Extraction models (`ml/train.sh`, `mvn test -Dtest=ExtractorEvaluationTest`)

500 held-out synthetic calls across 7 language variants. The test set uses **phrasings held out from training**
(each phrase bank is split 80/20), so it measures generalization to unseen wording. Validation macro-F1 on seen
phrasings was 0.997, held-out test 0.708 for the same model: that gap is the honest number.

| Extractor (Java, same held-out set) | Type acc | Type macro-F1 | Severity acc | Severity ±1 | Location top-1 | ms/msg |
|---|---:|---:|---:|---:|---:|---:|
| Rule-based | 85.0% | **81.8%** | 21.8% | 60.2% | **98.4%** | 0.6 |
| Trained ML, no safety floor | **91.4%** | 81.1% | **81.6%** | **99.4%** | **98.4%** | 2.1 |
| **Trained ML + safety floor (deployed)** | **91.4%** | 81.1% | 61.4% | 85.4% | **98.4%** | 1.9 |
| LLM (Claude) | not run: needs `ANTHROPIC_API_KEY` (one click in the Models view) | | | | | |

| Training run (Python) | Type acc | Type macro-F1 | Severity acc | Severity ±1 |
|---|---:|---:|---:|---:|
| TF-IDF char n-grams + logistic regression (deployed) | 83.2% | 70.8% | 81.6% | 99.4% |
| Neural char-bag (fastText-style EmbeddingBag) | 82.0% | 70.6% | 80.2% | 96.4% |
| MuRIL fine-tune | skipped: no GPU on the build machine | | | |

- The deployed extractor is a **hybrid**: the model predicts type and severity; when its type confidence is below 0.6
  and the rules found an explicit keyword, the keyword wins (the 0.6 threshold was chosen on the validation split,
  never on the test split). Hazards, people, vulnerable groups and the location phrase come from the rules.
- **Safety floor**: a reported life threat (trapped, unconscious, weapon) sets severity to at least 4. On the synthetic
  labels this costs severity accuracy (81.6% → 61.4%), because the generator allows a severity-2 call that mentions
  "unconscious". On the 48 hand-written cases it raises severity agreement from 68.8% to 85.4%. In dispatch,
  under-triage is the costlier error, so the floor stays.
- On the 48 hand-written multilingual test cases, the rules score 100% on type, location, severity range, people and
  hazards (they were written alongside those cases, so treat that as a regression test), and the hybrid scores 97.9%
  on type.
- **Java ↔ Python parity**: Java's TF-IDF featurizer reproduces scikit-learn's `char_wb` analyzer exactly; maximum
  probability difference over 30 parity cases is **8.4 × 10⁻⁶**, through both ONNX Runtime and the pure-Java fallback.

### Load test (`./loadtest.sh`)

In-process, H2 file database, offline routing, ML extractor, 1-second simulation ticks running throughout.
HikariCP pool: max 10 connections, min idle 2, 10 s connection timeout.

| Rate | Completed / failed | Achieved | p50 total | p95 total | p99 total | p99 extract | p99 engine (DB + dispatch) |
|---|---|---:|---:|---:|---:|---:|---:|
| 600 msg/min, 60 s, 16 threads | 600 / 0 | 600 msg/min | 4.41 ms | 8.04 ms | 17.79 ms | 5.65 ms | 11.57 ms |
| 3,000 msg/min, 30 s, 32 threads | 1,500 / 0 | 2,998 msg/min | 3.21 ms | 6.95 ms | 17.32 ms | 5.93 ms | 14.25 ms |

The load set cycles 500 held-out calls about roughly 160 places, so most later calls are merged into existing
incidents by dedup (192 distinct live incidents). The engine stage holds the engine lock, so it is the serialization
point; its p99 is where the time goes.

### Database index (`./explain.sh`)

The open-queue query on 100,000 incidents (1% open), with H2 result reuse disabled so that timings are real:

| | Plan | Mean time |
|---|---|---:|
| Before | `/* PUBLIC.INCIDENTS.tableScan */ WHERE STATUS IN(?1, ?2, ?3, ?4) ORDER BY ...` | 14.48 ms |
| After | `/* PUBLIC.IDX_INCIDENTS_STATUS_PRIORITY: STATUS IN(?1, ?2, ?3, ?4) */` | **2.14 ms** |
| `status <> 'RESOLVED'` with the index | `/* PUBLIC.INCIDENTS.tableScan */` (cannot use it) | 10.97 ms |

Finding: the original query was written as `status <> 'RESOLVED'`, which no B-tree index can serve. Rewriting it as
`status IN (open statuses)` lets the planner use the `(status, priority_score)` index: 6.8× faster.

### Human-in-the-loop corrections (`./correction-eval.sh`)

Operators correct only the pins the base geocoder gets wrong; each correction becomes a learned alias with a small
boost. Synthetic caller spellings (transliteration shifts, extra words, typos), mean of 5 seeds:

| Later calls | Before | After |
|---|---:|---:|
| Repeated phrasings (seen in the correction log) | 90.0% | **97.0%** |
| New phrasings | 89.0% | **91.0%** |

## Honest limitations

- **All data is simulated.** Incidents, the call text and the training set are generated; real calls are longer,
  noisier and less structured. Model accuracy here is an upper bound for real use.
- The rule lexicon and the dataset templates were written by the same author, so vocabulary overlap flatters the
  rules; the held-out phrasings reduce, but do not remove, that bias.
- The road graph is OpenStreetMap primary and secondary roads only, treated as undirected; one-way streets and live
  traffic are not modelled (a time-of-day multiplier stands in for traffic).
- Location is a landmark-level guess. The uncertainty circle is a heuristic, not a calibrated probability.
- The LLM extractor was not evaluated here because no API key was available on the build machine.
- The trained model rates severity more conservatively than the rules (it learned the synthetic labelling
  convention), so live priorities with the default `ml` extractor are lower than with `rules`; for example a fire with
  people trapped scores HIGH (about 60) rather than CRITICAL. The safety floor stops it going below severity 4.
- Speech recognition uses the browser's Web Speech API (Chrome-family browsers); quality for Kannada varies.

## Decisions

The build prompt said to decide rather than ask; these are the choices made.

1. **Repository root** is the folder that held the prompt; the H2 database lives in `./data` (git-ignored). It uses
   `AUTO_SERVER=TRUE`, so the CLI benchmark can save results while the app is running.
2. **Timestamps are `BIGINT` epoch milliseconds of simulated time**, so SQL arithmetic (`AVG(first_arrival_at -
   created_at)`) is portable across H2, PostgreSQL and MySQL. MySQL's identity and index syntax is rewritten at
   startup by `Dialect` instead of keeping a second schema file.
3. **One engine for live and benchmark.** `SimulationEngine` writes through a `DispatchStore` interface: JDBC in live
   mode, in-memory for the benchmark, so thousands of simulated hours run in seconds through the same dispatch code.
4. **The engine is a single serialized state machine** (synchronized methods). The JDBC row locks are a second,
   independent guard and are tested on their own.
5. **Strategies plan on a cached all-destinations Dijkstra** (`TravelTimeOracle`) over the bundled graph; the chosen
   unit's actual route comes from OSRM when reachable. OSRM backs off for 60 s after a failure.
6. **Road graph and gazetteer come from OpenStreetMap** (Overpass export, scripts in `tools/`): 7,194 junctions and
   8,607 road segments, and 165 places with English, romanized, Devanagari and Kannada aliases.
7. **Priority formula**: severity 0.45, people 0.15, hazards 0.15, vulnerable 0.10, waiting 0.05, extraction
   confidence 0.05, corroboration 0.05, plus +10 inside a surge. Labels: critical ≥ 70, high ≥ 50, medium ≥ 30.
8. **Unit requirements** by type and severity (for example a severity-5 fire needs two fire engines and an ambulance).
   A unit is dispatchable when available or returning to base.
9. **Preemption** triggers for incidents scoring ≥ 60 that are 25 points above the incident losing the unit (a
   cardiac arrest scores in the 60s, so a "critical only" rule was too strict). The robbed incident is re-queued and
   flagged.
10. **Benchmark load**: 500 calls over 120 simulated hours with a fixed 12-unit fleet (72 hours drove the fleet past
    capacity at rush hour). Results are pooled over 5 seeds because single-seed critical metrics are noise. Dedup is
    off in the benchmark so each generated call stays distinct.
11. **Mutual aid**: 3 units, requested once per surge, arriving 5 simulated minutes later from 12 km out, released
    when idle after the surge ends.
12. **The ML model predicts type and severity only**; the other fields are rule-extracted. The deployable model is
    TF-IDF + logistic regression (it beat the neural baseline and exports cleanly). The ONNX model takes the TF-IDF row
    as input; Java computes the features. MuRIL is skipped automatically without a GPU.
13. **Severity safety floor** for life threats (see Results): favours over-triage.
14. **Approval**: demo mode auto-approves; `dispatch.auto-approve=false` shows recommendations with an Approve button.
15. **Offline map**: Leaflet is bundled; when tiles cannot load, the road graph is drawn as the basemap. No web fonts.
16. **Port 8080** stays the default as specified (on the build machine another app held 8080, so testing used 8085).

## 3-minute demo script

1. **(0:00) Live tab, empty queue.** "A dispatcher's console for Bengaluru. Everything runs offline on simulated data;
   the footer says so." Point at the health line: extractor `ml` (ONNX), routing chain, Hungarian strategy, H2.
2. **(0:20) Type a Hinglish call** with a sample chip: *"bhai accident ho gaya opp Phoenix mall, 2 log injured hai"*.
   While typing, the preview card fills in field by field and a dashed pin moves as the location phrase develops.
   Send: a pin drops opposite Phoenix Marketcity and the nearest ambulance gets a route drawn along real roads.
3. **(0:45) Click the incident.** Show the evidence highlighting in the original message, the confidence chips, and
   the priority factor bars that sum to the score. Drag the pin 200 m: "corrections are logged and teach the
   geocoder; that raised repeated-phrasing accuracy from 90% to 97% offline."
4. **(1:10) Run demo scenario: City-wide evening.** Six calls in English, Hindi, Kannada script and Kanglish. The queue
   reorders as scores arrive; the second Silk Board fire call (Hinglish) is merged into the first ("+1 reports") and
   its score rises from corroboration. Raise the speed slider to 40x and watch units drive, arrive (purple) and
   return (grey dashed).
5. **(1:40) Run Monsoon flooding in Bellandur.** The red surge banner appears, a cluster outline is drawn, priorities
   jump by the surge bonus, and dashed-ring mutual-aid units appear after five simulated minutes.
6. **(2:00) Toggle Coverage heatmap.** Expected demand for this hour of day with the ambulance standby posts.
7. **(2:10) Models tab.** "Rules versus the trained model on 500 held-out calls with unseen phrasings: the hybrid gets
   91% of types right and 99% of severities within one level, without the safety floor. ONNX and Java agree to 10⁻⁵."
8. **(2:30) Benchmark tab, the closer.** Press Run: two maps replay the same calls with the baseline and the Hungarian
   strategy side by side, with running mean response lines. Finish on the pooled table: "13.6% lower mean response,
   16% lower p95, 13% fewer badly delayed calls. And where it doesn't win, critical calls, the table says so."

## What could come next

- Critical-call service: a learned, lookahead-aware reserve policy, or an assignment objective that prices the
  expected value of keeping a unit free.
- Real data: anonymized call transcripts to retrain and recalibrate; a fine-tuned MuRIL on a GPU.
- Directed road graph with turn restrictions and live speed data; ambulance transport to hospitals.
- Multi-operator support (authentication, per-operator audit) and a PostgreSQL deployment with read replicas for
  analytics.

## Project layout

```
DESIGN.md                      UI source of truth (tokens, components, motion, accessibility)
src/main/java/com/example/dispatch
  domain/ persistence/ pipeline/ extraction/ geo/ dispatch/ sim/ ml/ web/
src/main/resources
  db/schema.sql  data/{bengaluru_places,road_graph}.json  models/  static/ (HTML, CSS tokens, JS modules, Leaflet)
ml/                            dataset generator, training, ONNX export (train.sh)
tools/                         OSM import scripts for the road graph and gazetteer, dev helpers
```

Map data © OpenStreetMap contributors (ODbL).
