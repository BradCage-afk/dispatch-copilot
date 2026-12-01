// Formatting and small DOM helpers shared by the views.
export const PRIO = {
  CRITICAL: { icon: '◆', label: 'CRITICAL' },
  HIGH: { icon: '▲', label: 'HIGH' },
  MEDIUM: { icon: '●', label: 'MEDIUM' },
  LOW: { icon: '■', label: 'LOW' },
};
export const TYPE_ICON = { FIRE: '', MEDICAL: '', ACCIDENT: '', CRIME: '', RESCUE: '', OTHER: '' };
export const UNIT_GLYPH = { AMBULANCE: '✚', FIRE_ENGINE: 'F', POLICE: 'P', BIKE_AMBULANCE: 'B', RESCUE_TEAM: 'R' };
export const UNIT_NAME = { AMBULANCE: 'Ambulance', FIRE_ENGINE: 'Fire engine', POLICE: 'Police', BIKE_AMBULANCE: 'Bike ambulance', RESCUE_TEAM: 'SDRF rescue team' };

export function el(tag, attrs = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v == null || v === false) continue;
    if (k === 'class') e.className = v;
    else if (k === 'text') e.textContent = v;
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
    else e.setAttribute(k, v === true ? '' : v);
  }
  for (const k of kids.flat()) if (k != null) e.append(k.nodeType ? k : document.createTextNode(k));
  return e;
}

export const IST = 'Asia/Kolkata';
export function clock(ms) {
  return new Date(ms).toLocaleTimeString('en-GB', { timeZone: IST, hour12: false });
}
export function hhmm(ms) {
  return new Date(ms).toLocaleTimeString('en-GB', { timeZone: IST, hour: '2-digit', minute: '2-digit' });
}
export function dur(ms) {
  if (ms == null || ms < 0 || !isFinite(ms)) return '--:--';
  const s = Math.round(ms / 1000), m = Math.floor(s / 60);
  return m >= 60 ? `${Math.floor(m / 60)}h${String(m % 60).padStart(2, '0')}` : `${String(m).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
}
export function confLevel(c) { return c >= 0.75 ? 'HIGH' : c >= 0.45 ? 'MED' : 'LOW'; }
export function confChip(c) {
  return el('span', { class: `conf ${confLevel(c)}`, title: `confidence ${(+c).toFixed(2)}` }, confLevel(c));
}
export function prioBadge(i) {
  const p = PRIO[i.priorityLabel];
  return el('span', { class: `badge prio-${i.priorityLabel}` }, `${p.icon} ${p.label} ${(+i.priorityScore).toFixed(0)}`);
}
export function cssVar(name) { return getComputedStyle(document.documentElement).getPropertyValue(name).trim(); }
export const reducedMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

let toastBox;
/**
 * Shows a toast. Options: {action: {label, onClick}, duration}. Returns {close()}.
 * With an action the toast stays for the whole duration and the button runs once.
 */
export function toast(title, text = '', level = 'info', opts = {}) {
  toastBox ||= document.getElementById('toasts');
  const c = level === 'error' ? 'var(--prio-critical)' : level === 'warn' ? 'var(--prio-high)' : 'var(--accent)';
  const t = el('div', { class: 'toast', style: `--c:${c}`, role: 'status' }, el('b', { text: title }), text);
  const close = () => t.remove();
  if (opts.action) {
    t.append(el('div', { class: 'toast-actions' }, el('button', { class: 'btn small', onclick: () => { close(); opts.action.onClick(); } }, opts.action.label)));
  }
  toastBox.append(t);
  setTimeout(close, opts.duration || 5000);
  return { close };
}
export function announce(text, urgent = false) {
  const a = document.getElementById(urgent ? 'announcer-urgent' : 'announcer');
  a.textContent = '';
  setTimeout(() => { a.textContent = text; }, 30);
}

/**
 * In-page confirmation (resolves true or false). Unlike window.confirm it cannot be silenced by the browser's
 * "prevent this page from creating additional dialogs" option. Enter confirms, Esc or a click outside cancels.
 */
export function confirmDialog(title, text, okLabel = 'OK') {
  return new Promise((resolve) => {
    const done = (v) => { m.remove(); resolve(v); };
    const ok = el('button', { class: 'btn primary', onclick: () => done(true) }, okLabel);
    const m = el('div', { class: 'modal', onclick: (e) => { if (e.target === m) done(false); },
      onkeydown: (e) => { e.stopPropagation(); if (e.key === 'Escape') done(false); if (e.key === 'Enter') { e.preventDefault(); done(true); } } },
      el('div', { role: 'alertdialog', 'aria-modal': 'true', 'aria-label': title, style: 'max-width:440px;display:grid;gap:var(--sp-3)' },
        el('h2', { style: 'margin:0;font-size:var(--fs-xl)' }, title),
        el('div', { class: 'muted' }, text),
        el('div', { style: 'display:flex;justify-content:flex-end;gap:var(--sp-2)' },
          el('button', { class: 'btn', onclick: () => done(false) }, 'Cancel'), ok)));
    document.body.append(m);
    ok.focus();
  });
}
