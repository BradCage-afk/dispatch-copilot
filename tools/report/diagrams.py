#!/usr/bin/env python3
"""Renders the report's UML / design diagrams (Mermaid, offline) to PNG files with headless Chromium."""
import asyncio, json, pathlib
from playwright.async_api import async_playwright

OUT = pathlib.Path('/tmp/claude-1002/report/fig'); OUT.mkdir(parents=True, exist_ok=True)
MERMAID = pathlib.Path('/tmp/claude-1002/report/build/node_modules/mermaid/dist/mermaid.min.js').read_text()

D = {}
D['architecture'] = r'''flowchart LR
  subgraph B["Presentation tier (browser)"]
    UI["Dashboard UI<br/>HTML · CSS · JS modules"]
    MAP["Leaflet map"]
    MIC["Voice input<br/>Web Speech / Whisper"]
  end
  subgraph W["Web tier (Spring Boot)"]
    REST["REST controllers"]
    SSE["SseHub<br/>Server-Sent Events"]
  end
  subgraph C["Core (plain Java)"]
    PIPE["MessagePipeline"]
    EXT["Extractors<br/>ML · rules · LLM"]
    GEO["Geocoder<br/>gazetteer"]
    ENG["SimulationEngine"]
    STR["Assignment strategies<br/>Hungarian"]
    PRE["Pre-positioning<br/>& surge detection"]
    RT["Routing<br/>OSRM · A* graph"]
  end
  subgraph P["Persistence tier (JDBC)"]
    DAO["DAOs +<br/>TransactionRunner"]
    DB[("H2 / PostgreSQL<br/>/ MySQL")]
  end
  UI --> REST
  MIC --> UI
  SSE --> UI
  UI --- MAP
  REST --> PIPE
  PIPE --> EXT
  PIPE --> GEO
  PIPE --> ENG
  ENG --> STR
  ENG --> PRE
  ENG --> RT
  ENG --> DAO
  ENG --> SSE
  DAO --> DB'''

D['usecase'] = r'''flowchart LR
  D["&lt;&lt;actor&gt;&gt;<br/><b>Dispatcher</b>"]
  subgraph SYS["Dispatch Copilot"]
    direction TB
    U1(["Report an emergency by text or voice"])
    U2(["Lodge a quick report with the form"])
    U3(["View priority queue and details"])
    U4(["Correct location, type or severity"])
    U5(["Resolve an incident (undoable)"])
    U6(["Approve recommended units"])
    U7(["Run a demo scenario"])
    U11(["Assign and route units"])
    U12(["Detect surges, request mutual aid"])
    U8(["Run the strategy benchmark"])
    U9(["Compare extractor models"])
    U10(["Replay and search history"])
  end
  A["&lt;&lt;actor&gt;&gt;<br/><b>Analyst / Evaluator</b>"]
  S["&lt;&lt;actor&gt;&gt;<br/><b>Simulation clock</b>"]
  D --- U1
  D --- U2
  D --- U3
  D --- U4
  D --- U5
  D --- U6
  D --- U7
  U1 -. "&lt;&lt;include&gt;&gt;" .-> U11
  U2 -. "&lt;&lt;include&gt;&gt;" .-> U11
  U8 --- A
  U9 --- A
  U10 --- A
  U11 --- S
  U12 --- S'''

D['activity'] = r'''flowchart TB
  subgraph L1["Dispatcher"]
    a1([Start]) --> a2[Type or speak the caller's report]
    a9[Review incident, evidence and units] --> a10{Location correct?}
    a10 -- No --> a11[Drag the pin to correct it]
    a10 -- Yes --> a12([Monitor until resolved])
    a11 --> a12
  end
  subgraph L2["Browser"]
    a3[Show live extraction preview] --> a4[POST /api/messages]
    a8[Update queue, map and routes via SSE]
  end
  subgraph L3["Pipeline"]
    a5[Detect language and extract fields] --> a6[Geocode the place]
  end
  subgraph L4["Simulation engine"]
    a7{Duplicate of an open incident?}
    a7 -- Yes --> a7b[Merge report and raise priority]
    a7 -- No --> a7c[Score priority, create incident]
    a7c --> a7d[Choose units with the Hungarian algorithm]
    a7d --> a7e[Claim units in one transaction and route them]
  end
  a2 --> a3
  a4 --> a5
  a6 --> a7
  a7b --> a8
  a7e --> a8
  a8 --> a9'''

D['class'] = r'''classDiagram
  direction LR
  class DispatchSystem {
    +SimulationEngine engine
    +MessagePipeline pipeline
    +reset()
    +startTicker()
  }
  class MessagePipeline {
    +process(text, key) Result
    +preview(text) Preview
    +submitStructured(incident, text, key) Result
  }
  class Extractor {
    <<interface>>
    +name() String
    +available() boolean
    +extract(text) Extraction
  }
  class RuleBasedExtractor
  class MlExtractor {
    -MlModel model
  }
  class LlmExtractor
  class ExtractorSelector {
    +extract(text) Extraction
    +active() String
  }
  class Geocoder {
    +resolve(phrase, text) LocationResolution
  }
  class SimulationEngine {
    -Map units
    -Map open
    +submit(incident, text) SubmitResult
    +tick(dtMs)
    +resolve(id)
    +jumpTo(hour, minute)
  }
  class AssignmentStrategy {
    <<interface>>
    +assign(needs, free, eta) List~Pick~
  }
  class NearestFreeStrategy
  class PriorityGreedyStrategy
  class HungarianBatchStrategy
  class DispatchStore {
    <<interface>>
    +createIncident(i, text, now) long
    +claim(i, picks, routes, strategy, now) boolean
  }
  class JdbcDispatchStore
  class InMemoryDispatchStore
  class RoutingService {
    <<interface>>
    +route(from, to, time) Route
  }
  class FallbackRoutingService
  class GraphRoutingService
  class OsrmRoutingService
  class PriorityScorer {
    +score(incident, now) PriorityBreakdown
  }
  class SurgeDetector
  class CoveragePrepositioner
  class Incident
  class Unit
  DispatchSystem *-- SimulationEngine
  DispatchSystem *-- MessagePipeline
  MessagePipeline --> ExtractorSelector
  MessagePipeline --> Geocoder
  MessagePipeline --> SimulationEngine
  ExtractorSelector o-- Extractor
  Extractor <|.. RuleBasedExtractor
  Extractor <|.. MlExtractor
  Extractor <|.. LlmExtractor
  SimulationEngine --> AssignmentStrategy
  AssignmentStrategy <|.. NearestFreeStrategy
  AssignmentStrategy <|.. PriorityGreedyStrategy
  AssignmentStrategy <|.. HungarianBatchStrategy
  SimulationEngine --> DispatchStore
  DispatchStore <|.. JdbcDispatchStore
  DispatchStore <|.. InMemoryDispatchStore
  SimulationEngine --> RoutingService
  RoutingService <|.. FallbackRoutingService
  RoutingService <|.. GraphRoutingService
  RoutingService <|.. OsrmRoutingService
  SimulationEngine --> PriorityScorer
  SimulationEngine --> SurgeDetector
  SimulationEngine --> CoveragePrepositioner
  SimulationEngine "1" o-- "*" Incident
  SimulationEngine "1" o-- "*" Unit'''

D['sequence'] = r'''sequenceDiagram
  autonumber
  actor D as Dispatcher
  participant B as Browser
  participant A as ApiController
  participant P as MessagePipeline
  participant X as MlExtractor
  participant G as Geocoder
  participant E as SimulationEngine
  participant S as JdbcDispatchStore
  participant H as SseHub
  D->>B: type "silk board ke paas aag lagi hai"
  B->>A: POST /api/messages
  A->>P: process(text, messageId)
  P->>X: extract(text)
  X-->>P: Extraction (type, severity, hazards, evidence)
  P->>G: resolve(location phrase)
  G-->>P: LocationResolution (place, confidence, radius)
  P->>E: submit(incident)
  E->>E: dedup check, priority score
  E->>S: createIncident() [one transaction]
  E->>E: Hungarian assignment
  E->>S: claim(units) with SELECT ... FOR UPDATE
  S-->>E: committed
  E->>H: incident.created, assignment.created
  H-->>B: Server-Sent Events
  A-->>B: 200 incident JSON
  B-->>D: pin, ranked card, routes'''

D['state_unit'] = r'''stateDiagram-v2
  direction LR
  [*] --> AVAILABLE
  AVAILABLE --> EN_ROUTE: claimed for an incident
  RETURNING --> EN_ROUTE: recalled to a new incident
  EN_ROUTE --> EN_ROUTE: preempted by a higher priority incident
  EN_ROUTE --> ON_SCENE: arrives
  ON_SCENE --> RETURNING: work on scene complete
  RETURNING --> AVAILABLE: back at station or post
  AVAILABLE --> AVAILABLE: repositioned to a standby post'''

D['state_incident'] = r'''stateDiagram-v2
  direction LR
  [*] --> NEW: report processed
  NEW --> ASSIGNED: units claimed
  ASSIGNED --> UNITS_EN_ROUTE: units moving
  UNITS_EN_ROUTE --> ON_SCENE: first unit arrives
  UNITS_EN_ROUTE --> NEW: only unit preempted (re-queued)
  ON_SCENE --> RESOLVED: all units cleared
  NEW --> RESOLVED: operator resolves
  ASSIGNED --> RESOLVED: operator resolves
  UNITS_EN_ROUTE --> RESOLVED: operator resolves
  RESOLVED --> [*]'''

D['flow_pipeline'] = r'''flowchart TB
  s([Caller report text]) --> v{Valid?<br/>1-1000 chars}
  v -- No --> e1[[400 Bad Request]]
  v -- Yes --> k{Message id seen before?}
  k -- Yes --> r1[[Return existing incident]]
  k -- No --> l[Detect language and script]
  l --> x[Extract fields with evidence<br/>ML type and severity, rules for the rest]
  x --> g[Geocode: exact alias, then Jaro-Winkler fuzzy match]
  g --> d{Compatible open incident<br/>within 300 m and 20 min?}
  d -- Yes --> m[Merge report, raise confidence and priority]
  d -- No --> c[Score priority 0-100 and create incident]
  c --> a[Compute unit requirements and assign]
  m --> b[Broadcast over SSE]
  a --> b
  b --> z([Done])'''

D['flow_tick'] = r'''flowchart TB
  t([Every second of real time]) --> p{Paused?}
  p -- Yes --> t
  p -- No --> adv[Advance simulated clock by speed x 1 s]
  adv --> mv[Move units along their routes]
  mv --> arr[Arrivals: EN_ROUTE to ON_SCENE]
  arr --> done[Finished scene work: units return]
  done --> rs[Rescore open incidents every 30 s]
  rs --> needs[List unfilled unit slots]
  needs --> hung[Hungarian batch assignment<br/>per unit type]
  hung --> claim[Claim units in one JDBC transaction]
  claim --> pre{Critical incident still waiting?}
  pre -- Yes --> pe[Preempt a lower-priority unit]
  pre -- No --> rep
  pe --> rep[Re-position idle ambulances every 15 min]
  rep --> sse[Persist positions and broadcast]
  sse --> t'''

D['er'] = r'''erDiagram
  PLACES ||--o{ INCIDENTS : "resolved to"
  INCIDENTS ||--o{ INCIDENT_REPORTS : has
  INCIDENTS ||--o{ ASSIGNMENTS : "served by"
  UNITS ||--o{ ASSIGNMENTS : "assigned in"
  INCIDENTS ||--o{ INCIDENT_EVENTS : "audit trail"
  INCIDENTS ||--o{ PRIORITY_FACTORS : "explained by"
  INCIDENTS ||--o{ OPERATOR_CORRECTIONS : "corrected in"
  UNITS ||--o{ UNIT_SNAPSHOTS : "replay positions"
  PLACES {
    varchar id PK
    varchar name
    double lat
    double lon
  }
  INCIDENTS {
    bigint id PK
    varchar source_key UK
    varchar type
    int severity
    double priority_score
    varchar status
  }
  UNITS {
    varchar id PK
    varchar type
    varchar status
    bigint incident_id FK
  }
  ASSIGNMENTS {
    bigint id PK
    bigint incident_id FK
    varchar unit_id FK
    int eta_s
  }
  INCIDENT_EVENTS {
    bigint id PK
    bigint incident_id FK
    bigint at
    varchar kind
  }'''

D['gantt'] = r'''gantt
  dateFormat YYYY-MM-DD
  axisFormat %d %b
  title Project schedule (Aug - Dec 2026)
  section Analysis
  Problem study and literature survey   :a1, 2026-08-03, 21d
  Requirements (SRS)                     :a2, after a1, 14d
  section Design
  UI design (DESIGN.md) and architecture :d1, after a2, 10d
  Database schema and DAO design         :d2, after a2, 10d
  section Implementation
  Core JDBC, extraction, geocoding       :i1, after d1, 18d
  Engine, assignment, routing           :i2, after i1, 14d
  Dashboard UI and live updates          :i3, after i1, 18d
  ML model training and ONNX export      :i4, after i2, 10d
  Benchmark, surge, pre-positioning      :i5, after i4, 10d
  section Testing and delivery
  Unit, integration and UI tests         :t1, after i3, 20d
  Report and presentation                :t2, 2026-11-23, 16d'''


async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        pg = await b.new_page(device_scale_factor=2, viewport={'width': 1500, 'height': 1000})
        await pg.set_content('<html><body style="margin:0;background:#fff"><div id="c"></div></body></html>')
        await pg.add_script_tag(content=MERMAID)
        await pg.evaluate("mermaid.initialize({startOnLoad:false, theme:'neutral', fontFamily:'Arial', flowchart:{htmlLabels:true, curve:'basis'}, gantt:{barHeight:22, fontSize:13}})")
        for name, src in D.items():
            await pg.evaluate("""async ([id, src]) => {
                const { svg } = await mermaid.render('m' + id, src);
                const c = document.getElementById('c'); c.innerHTML = svg;
                const s = c.querySelector('svg'); s.style.maxWidth = 'none';
                s.setAttribute('width', s.viewBox.baseVal.width); s.setAttribute('height', s.viewBox.baseVal.height);
              }""", [name, src])
            el = await pg.query_selector('#c svg')
            await el.screenshot(path=str(OUT / f'{name}.png'), omit_background=False)
            box = await el.bounding_box()
            print(name, int(box['width']), 'x', int(box['height']))
        await b.close()

asyncio.run(main())
