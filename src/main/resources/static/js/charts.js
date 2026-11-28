// Minimal SVG charts following the dataviz rules: one axis, 2px lines, rounded bar ends,
// recessive grid, legend + direct labels, hover tooltips. Colors come from tokens.
import { el } from './util.js';

const NS = 'http://www.w3.org/2000/svg';
const svgEl = (tag, attrs = {}) => { const e = document.createElementNS(NS, tag); for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v); return e; };
const nice = (max) => { const p = 10 ** Math.floor(Math.log10(max || 1)); const m = max / p; return (m <= 1 ? 1 : m <= 2 ? 2 : m <= 5 ? 5 : 10) * p; };

/** series: [{name, color, points:[[x,y]...]}]. One y-axis. Crosshair tooltip on hover. */
export function lineChart(root, series, { xLabel = '', yLabel = '', xMax, height = 200, fmtX = (x) => x, fmtY = (y) => y } = {}) {
  root.replaceChildren();
  root.classList.add('chart');
  const W = Math.max(320, root.clientWidth || 600), H = height, m = { l: 44, r: 90, t: 10, b: 28 };
  const all = series.flatMap(s => s.points);
  const xm = xMax || Math.max(1, ...all.map(p => p[0]));
  const ym = nice(Math.max(1, ...all.map(p => p[1])) * 1.1);
  const X = (x) => m.l + (x / xm) * (W - m.l - m.r), Y = (y) => H - m.b - (y / ym) * (H - m.t - m.b);
  const svg = svgEl('svg', { viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': yLabel });
  const grid = svgEl('g', { class: 'grid' }), axis = svgEl('g', { class: 'axis' });
  for (let k = 0; k <= 4; k++) {
    const v = ym * k / 4, y = Y(v);
    grid.append(svgEl('line', { x1: m.l, x2: W - m.r, y1: y, y2: y }));
    const t = svgEl('text', { x: m.l - 6, y: y + 4, 'text-anchor': 'end' }); t.textContent = fmtY(v); axis.append(t);
  }
  for (let k = 0; k <= 6; k++) {
    const v = xm * k / 6, t = svgEl('text', { x: X(v), y: H - 8, 'text-anchor': 'middle' }); t.textContent = fmtX(v); axis.append(t);
  }
  const yl = svgEl('text', { x: m.l, y: m.t - 0, class: 'lbl' }); yl.textContent = yLabel;
  svg.append(grid, axis);
  for (const s of series) {
    if (!s.points.length) continue;
    const d = s.points.map((p, k) => `${k ? 'L' : 'M'}${X(p[0]).toFixed(1)},${Y(p[1]).toFixed(1)}`).join('');
    svg.append(svgEl('path', { d, fill: 'none', stroke: s.color, 'stroke-width': 2, 'stroke-linejoin': 'round', 'stroke-linecap': 'round' }));
    const last = s.points[s.points.length - 1];
    svg.append(svgEl('circle', { cx: X(last[0]), cy: Y(last[1]), r: 4, fill: s.color, stroke: 'var(--surface)', 'stroke-width': 2 }));
    const lbl = svgEl('text', { x: X(last[0]) + 8, y: Y(last[1]) + 4, class: 'lbl' });
    lbl.textContent = `${s.name} ${fmtY(last[1])}`;
    svg.append(lbl);
  }
  const xl = svgEl('text', { x: W - m.r, y: H - 8, 'text-anchor': 'start', class: 'lbl', dx: 6 }); xl.textContent = xLabel;
  svg.append(xl);
  const cross = svgEl('line', { y1: m.t, y2: H - m.b, stroke: 'var(--border-strong)', visibility: 'hidden' });
  svg.append(cross);
  const tip = el('div', { class: 'tip hidden' });
  svg.addEventListener('pointermove', (e) => {
    const r = svg.getBoundingClientRect(), x = ((e.clientX - r.left) / r.width) * W;
    const xv = Math.max(0, Math.min(xm, ((x - m.l) / (W - m.l - m.r)) * xm));
    cross.setAttribute('x1', X(xv)); cross.setAttribute('x2', X(xv)); cross.setAttribute('visibility', 'visible');
    const rows = series.map(s => {
      const p = s.points.reduce((b, q) => Math.abs(q[0] - xv) < Math.abs(b[0] - xv) ? q : b, s.points[0] || [0, 0]);
      return el('div', {}, el('span', { class: 'swatch', style: `--c:${s.color}` }), `${s.name}: ${fmtY(p[1])}`);
    });
    tip.replaceChildren(el('div', { class: 'label' }, `${xLabel} ${fmtX(xv)}`), ...rows);
    tip.classList.remove('hidden');
    tip.style.left = `${Math.min(r.width - 180, (e.clientX - r.left) + 12)}px`;
    tip.style.top = `${e.clientY - r.top}px`;
  });
  svg.addEventListener('pointerleave', () => { cross.setAttribute('visibility', 'hidden'); tip.classList.add('hidden'); });
  root.append(svg, tip);
}

/** Horizontal bars, one per item: [{name, color, value}]. Each bar is direct-labeled with its value. */
export function barRows(root, items, { title = '', fmt = (v) => v, better = 'lower' } = {}) {
  root.replaceChildren();
  root.classList.add('chart');
  const W = Math.max(260, root.clientWidth || 320), rowH = 22, gap = 6, m = { l: 178, r: 70, t: 4 };
  const H = m.t + items.length * (rowH + gap);
  const max = Math.max(1e-9, ...items.map(i => i.value));
  const svg = svgEl('svg', { viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': title });
  const best = better === 'lower' ? Math.min(...items.map(i => i.value)) : Math.max(...items.map(i => i.value));
  const tip = el('div', { class: 'tip hidden' });
  items.forEach((it, k) => {
    const y = m.t + k * (rowH + gap), w = Math.max(4, (it.value / max) * (W - m.l - m.r));
    const name = svgEl('text', { x: m.l - 8, y: y + rowH / 2 + 4, 'text-anchor': 'end', class: 'lbl' });
    name.textContent = it.name;
    const bar = svgEl('rect', { x: m.l, y: y + 3, width: w, height: rowH - 6, rx: 4, fill: it.color });
    const val = svgEl('text', { x: m.l + w + 6, y: y + rowH / 2 + 4, class: 'lbl' });
    val.textContent = fmt(it.value) + (it.value === best ? ' ✓' : '');
    const hit = svgEl('rect', { x: 0, y, width: W, height: rowH, fill: 'transparent' });
    hit.addEventListener('pointermove', (e) => {
      const r = svg.getBoundingClientRect();
      tip.replaceChildren(el('span', { class: 'swatch', style: `--c:${it.color}` }), `${it.name}: ${fmt(it.value)}${it.value === best ? ' (best)' : ''}`);
      tip.classList.remove('hidden');
      tip.style.left = `${Math.min(r.width - 200, e.clientX - r.left + 12)}px`;
      tip.style.top = `${e.clientY - r.top + 8}px`;
    });
    hit.addEventListener('pointerleave', () => tip.classList.add('hidden'));
    svg.append(name, bar, val, hit);
  });
  root.append(el('div', { class: 'label', style: 'margin-bottom:var(--sp-2)' }, title), svg, tip);
}
