// "How to use" guide with the safety disclaimer. Shown once on the first visit, then from "?" or the footer link.
import { el } from './util.js';
import { prefs } from './prefs.js';

const SHORTCUTS = [['n', 'report an emergency (quick form)'], ['right-click map', 'report an emergency at that spot'],
  ['/', 'focus the message box'], ['Enter', 'send the typed report'], ['j / k', 'next / previous incident'],
  ['r', 'resolve the selected incident (undoable)'], ['Esc', 'close the panel or dialog'], ['Space', 'pause or resume the simulation'],
  ['m', 'start or stop the microphone'], ['1-6', 'switch tabs'], ['?', 'this guide']];

export function showGuide() {
  document.querySelector('.modal.guide-modal')?.remove();
  const dontShow = el('input', { type: 'checkbox', checked: true });
  const close = () => { prefs.set('onboardingSeen', dontShow.checked); m.remove(); };
  const m = el('div', { class: 'modal guide-modal', onclick: (e) => { if (e.target === m) close(); },
    onkeydown: (e) => { if (e.key === 'Escape') { e.stopPropagation(); close(); } } },
    el('div', { class: 'guide', role: 'dialog', 'aria-modal': 'true', 'aria-label': 'How to use Dispatch Copilot' },
      el('h2', {}, 'How to use Dispatch Copilot'),
      el('div', { class: 'disclaimer' },
        el('b', {}, 'This is a prototype on simulated data. '),
        'It is not connected to any real emergency service, and nobody will be sent anywhere. ',
        el('b', {}, 'In a real emergency, call 112.'),
        ' It is built to show how software can support a human dispatcher; it never replaces one. ',
        'Locations, priorities and routes are best guesses and can be wrong.'),
      el('div', {}, el('h3', {}, 'Lodge an emergency'),
        el('ol', {},
          el('li', {}, el('b', {}, 'Report emergency'), ' (bottom-left of the map, or press N): tap the type, choose the place by searching, ',
            'clicking the map or using your location, set how bad it is, then ', el('b', {}, 'Dispatch'), '. Right-click the map to start a report right there.'),
          el('li', {}, 'Or type what a caller said into the box at the bottom, in English, Hindi, Kannada or a mix, and press Enter. ',
            'The mic button does the same by voice (Chrome or Edge).'),
          el('li', {}, 'The system places a pin, scores the priority, and sends the nearest suitable units. Watch them drive along the roads.'))),
      el('div', {}, el('h3', {}, 'Work the queue'),
        el('ol', {},
          el('li', {}, 'The left column lists open incidents, most urgent first. Filter it with ', el('b', {}, 'Critical only'), ', ',
            el('b', {}, 'Unassigned'), ' or a type. Cards show who is on the way and how long until they arrive.'),
          el('li', {}, 'Click a card to see why it ranks where it does: the words that were understood, and the score breakdown.'),
          el('li', {}, 'Wrong location? Drag the pin. Done? Press ', el('b', {}, 'Resolve'), '. Both can be undone for 5 seconds.'),
          el('li', {}, 'Click a unit in the units list to follow it on the map; drag the map to stop following.'))),
      el('div', {}, el('h3', {}, 'Try the demo'),
        el('p', { style: 'margin:0' }, 'The quickest way in is the ', el('b', {}, 'guided demo'), ' (button below, or Settings). Or pick a scenario next to Send and press ', el('b', {}, 'Run demo scenario'),
          '. "Monsoon flooding in Bellandur" shows surge detection. Use ', el('b', {}, 'Settings → Jump the clock'), ' to see rush-hour traffic, ',
          'and ', el('b', {}, 'Reset'), ' to clear everything. The Benchmark, Models, Replay and History tabs show how the system performs and what happened; About summarises the project.')),
      el('details', {}, el('summary', { class: 'label' }, 'Keyboard shortcuts'),
        el('table', {}, SHORTCUTS.map(([k, v]) => el('tr', {}, el('td', {}, el('kbd', {}, k)), el('td', {}, v))))),
      el('div', { class: 'guide-actions' },
        el('label', {}, dontShow, "Don't show this again on start"),
        el('button', { class: 'btn', onclick: () => { close(); document.dispatchEvent(new CustomEvent('start-tour')); } }, 'Start guided demo'),
        el('button', { class: 'btn primary', onclick: close }, 'Got it'))));
  document.body.append(m);
  m.querySelector('.btn.primary').focus();
}

export function maybeShowGuideOnStart() {
  // ?embed (the dashboard shown inside the presentation) skips the first-visit guide
  if (!prefs.get('onboardingSeen') && !new URLSearchParams(location.search).has('embed')) showGuide();
}
