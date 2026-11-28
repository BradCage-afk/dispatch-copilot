# DESIGN.md: Dispatch Copilot UI

This file is the UI source of truth. All colors, sizes and timings live as CSS variables in
`src/main/resources/static/css/tokens.css`. No other stylesheet may hard-code a color.

## 1. Mood

A dark, calm, high-contrast control room: air-traffic control meets a modern ops dashboard.
The screen is dense but uncluttered. Color is reserved for meaning (priority, unit status, the single
accent). Chrome stays neutral and quiet so that a pulsing critical pin is the loudest thing on screen.

## 2. Palette

| Token | Value | Use |
|---|---|---|
| `--bg` | `#0b0f14` | App background |
| `--surface` | `#121821` | Panels |
| `--surface-2` | `#18202b` | Elevated surfaces: cards, popovers, inputs |
| `--surface-3` | `#202a37` | Hover and selected state |
| `--border` | `#263241` | Hairlines between regions |
| `--border-strong` | `#34445a` | Focused input borders, dividers |
| `--text` | `#e6edf5` | Primary text |
| `--text-muted` | `#8b9bb0` | Labels, secondary text |
| `--text-faint` | `#5d6b7e` | Disabled text, placeholders |
| `--accent` | `#4cc2ff` | Single accent: focus ring, links, active tab, selection |

**Priority** (always paired with an icon and a label, never color alone):

| Token | Value | Icon | Label |
|---|---|---|---|
| `--prio-critical` | `#ff4d5e` | ◆ (diamond) | CRITICAL (score ≥ 70) |
| `--prio-high` | `#ff9f43` | ▲ (triangle) | HIGH (50 to 69) |
| `--prio-medium` | `#ffd166` | ● (circle) | MEDIUM (30 to 49) |
| `--prio-low` | `#7bd389` | ■ (square) | LOW (below 30) |

**Unit status:**

| Token | Value | Status |
|---|---|---|
| `--unit-available` | `#3ddc97` | AVAILABLE |
| `--unit-enroute` | `#4cc2ff` | EN_ROUTE |
| `--unit-onscene` | `#c792ea` | ON_SCENE |
| `--unit-returning` | `#8b9bb0` | RETURNING |
| `--unit-unavailable` | `#5d6b7e` | UNAVAILABLE |

**Contrast targets.** Body text on `--surface` is at least 7:1 (AAA): `#e6edf5` on `#121821` is about
14.8:1. Muted text is at least 4.5:1 (AA): `#8b9bb0` on `#121821` is about 6.3:1. Every priority and
status color is at least 3:1 against `--surface` for non-text marks, and the text badges use dark text
(`--on-color`, `#0b0f14`) on a filled chip, which is at least 4.5:1 for every semantic color.

## 3. Typography

- UI font: `Inter`, falling back to `system-ui, -apple-system, "Segoe UI", Roboto, "Noto Sans",
  "Noto Sans Devanagari", "Noto Sans Kannada", sans-serif`. The Noto fallbacks make Hindi and Kannada render.
- Monospace (IDs, timestamps, coordinates, metrics): `"JetBrains Mono", ui-monospace, "SFMono-Regular",
  Menlo, Consolas, monospace`, with `font-variant-numeric: tabular-nums`.
- No web fonts are downloaded (the app must run offline). If Inter or JetBrains Mono are installed locally
  they are used.

Type scale (1.2 ratio, 13 px base for density):

| Token | Size | Use |
|---|---|---|
| `--fs-xs` | 11px | Chips, axis labels |
| `--fs-sm` | 12px | Secondary text, table cells |
| `--fs-md` | 13px | Body |
| `--fs-lg` | 15px | Panel titles |
| `--fs-xl` | 18px | Detail title, stat values |
| `--fs-2xl` | 24px | Benchmark headline numbers |

Weights: 400 body, 500 labels, 600 titles. Labels in panels are uppercase with `0.06em` letter spacing.

## 4. Tokens

- Spacing (4 px grid): `--sp-1` 4, `--sp-2` 8, `--sp-3` 12, `--sp-4` 16, `--sp-5` 24, `--sp-6` 32.
- Radius: `--r-sm` 4 (chips), `--r-md` 8 (cards, inputs), `--r-lg` 12 (panels, toasts), `--r-pill` 999.
- Shadow: `--shadow-1` for cards, `--shadow-2` for popovers and toasts, `--glow-critical` for the
  critical pulse.
- Z-index: `--z-map` 0, `--z-panel` 10, `--z-overlay` 400 (above Leaflet panes), `--z-banner` 500,
  `--z-toast` 600, `--z-modal` 700.

## 5. Layout

```
┌──────────────────────────── top bar ────────────────────────────┐
│ ◉ LIVE  Dispatch Copilot   [Live|Benchmark|Models|Replay]  clock│
├──────────── stats strip: open · avg response · units · msgs ────┤
│ queue (left) │            map (center)            │ details +   │
│ priority-    │  pins, uncertainty circles,         │ units       │
│ sorted cards │  units, routes, coverage heatmap    │ (right)     │
├──────────────┴───────── input panel (bottom) ───────┴───────────┤
│ 🎤 waveform | text box | language | sample chips | Run demo      │
└─────────────────────────────────────────────────────────────────┘
```

Columns: 320 px queue, flexible map, 360 px detail. Below 1100 px the detail column becomes an overlay
drawer on the right. Below 760 px (mobile) the queue and the detail become tabs over the map and the input
panel collapses to a single line.

## 6. Components

- **Top bar:** product name, a LIVE indicator (green dot that breathes while SSE is connected, grey
  "OFFLINE" when it drops), view tabs, simulated clock in monospace with the time-of-day traffic label
  (Rush hour, Daytime, Night), sim speed slider (1x to 60x) and pause, resume and reset buttons.
- **Stats strip:** four stat tiles: open incidents, average response time (mm:ss), units available
  (n / total), messages processed. Numbers in monospace.
- **Incident card:** left border and icon in the priority color, priority label and score, type icon and
  type, one-line summary, location name with a confidence chip, age timer, status chip, a "+N reports" chip
  when deduplicated, a "SURGE" chip when part of a cluster, a "RE-QUEUED" chip when preempted.
  Selected card uses `--surface-3` and an accent outline.
- **Incident detail panel:** header (ID in mono, priority badge, status), the original message (with
  detected language) with evidence spans highlighted, extracted fields as rows (field, value, confidence
  chip, evidence quote), priority factor breakdown as horizontal bars that sum to the score, assigned units
  with ETA, and a status timeline (vertical list of events with mono timestamps). Buttons: Resolve, Edit
  type and severity, "Drag pin to correct location" hint.
- **Confidence chip:** `HIGH` (≥ 0.75), `MED` (0.45 to 0.74), `LOW` (< 0.45) with the numeric value on hover.
  The colors are neutral tints, not priority colors, so they never compete with priority.
- **Evidence span:** inline `<mark>` with an underline in the accent color; hovering a field highlights its
  span in the original message.
- **Unit marker:** a rounded square with a type glyph (ambulance ✚, fire engine 🔥 shown as `F`, police `P`,
  mutual aid gets a dashed ring), filled with the status color. Smoothly moves between positions.
- **Unit row:** call sign (mono), type, status chip, current assignment, ETA.
- **Map pins by priority:** shape follows the priority icon (diamond, triangle, circle, square) in the
  priority color. Critical pins have a pulsing ring.
- **Uncertainty circle:** dashed outline in the pin color at 0.5 opacity, faint fill, radius in meters
  from the geocoder.
- **Route line:** accent-colored polyline with a draw-on animation, dashed while the unit is returning.
- **Input panel:** mic button (red while recording) with a live waveform canvas and the interim transcript
  in italics, text box, language selector (Auto, English en-IN, Hindi hi-IN, Kannada kn-IN), sample chips
  (one per language and mix), Send, and "Run demo scenario" with a scenario selector.
- **Toast:** bottom-right stack, auto-dismiss after 5 s, with an icon, a title and one line.
- **Empty state:** a quiet illustration-free message ("No open incidents. Type a report or run the demo.").
- **Surge banner:** full-width bar under the top bar in `--prio-critical` with an icon and text
  ("SURGE: 6 reports within 900 m in Bellandur · mutual aid requested"), plus a cluster hull on the map.
- **Benchmark view:** two timelines side by side (baseline and optimized) that fill as the run progresses,
  running metric tiles under each, then a results table and a bar chart.
- **Model comparison view:** a metrics table (accuracy, macro-F1, severity within one level) for each
  extractor, confusion matrix heatmaps, and a per-message predictions table with confidence.
- **Replay scrubber:** a timeline bar with event ticks, play, pause, speed and jump buttons; the map shows
  the rebuilt state at the scrub position.
- **Coverage heatmap legend:** a gradient bar from transparent to accent labelled "expected demand" and a
  key for "covered within 8 min".

## 7. Motion

| Motion | Duration | Easing |
|---|---|---|
| Pin drop | 350 ms | `--ease-out` with an overshoot |
| Critical pulse | 1.6 s loop | ease-out ring scale 1 to 2.4, fade out |
| Card slide-in | 250 ms | `--ease-out` from 12 px left |
| Queue reorder | 300 ms | FLIP transform animation |
| Unit movement | equal to the tick interval | linear interpolation between positions |
| Route draw-on | 600 ms | stroke-dashoffset |
| Streaming field fill | 180 ms per field | fade and slide up, staggered |

Under `prefers-reduced-motion: reduce`, all durations become 0 ms, pulses stop (the ring stays static),
and units jump between positions.

## 8. Accessibility

- Keyboard shortcuts: `/` focuses the message box, `Enter` sends, `j`/`k` move through the queue, `r`
  resolves the selected incident, `Space` pauses or resumes the sim, `1`-`4` switch views, `m` toggles the
  mic, `?` shows the shortcut list.
- Every interactive element has a visible focus ring: `2px solid var(--accent)` with a 2 px offset.
- An ARIA live region (`aria-live="polite"`) announces new incidents ("New critical fire at Silk Board,
  score 82"); surges use `aria-live="assertive"`.
- Priority is never color-only: shape icon plus text label on cards, pins and badges.
- Minimum hit target 32 px; text never below 11 px.

## 9. Footer

A small permanent footer: "Prototype on simulated data. Supports a human dispatcher; never replaces one."
