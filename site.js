(() => {
'use strict';

// Theme: one button cycles Auto, Light, Dark. Auto follows the device; a choice is kept in localStorage.
const themeButton = document.querySelector('.theme');
const themeName = themeButton.querySelector('.theme-name');
const themes = { auto: 'Auto', light: 'Light', dark: 'Dark' };
const order = Object.keys(themes);
const showTheme = () => { themeName.textContent = themes[document.documentElement.dataset.theme || 'auto']; };
showTheme();
themeButton.addEventListener('click', () => {
  const root = document.documentElement;
  const next = order[(order.indexOf(root.dataset.theme || 'auto') + 1) % order.length];
  if (next === 'auto') delete root.dataset.theme; else root.dataset.theme = next;
  // The browser bar follows the page: a fixed colour for a choice, the device setting for Auto.
  for (const meta of document.querySelectorAll('meta[name=theme-color]')) {
    const dark = next === 'auto' ? meta.media.includes('dark') : next === 'dark';
    meta.content = dark ? '#12161c' : '#eef0f3';
  }
  try {
    if (next === 'auto') localStorage.removeItem('sprig-theme'); else localStorage.setItem('sprig-theme', next);
  } catch (e) {}
  showTheme();
});

// Toolbar demo: the two screenshots share one scroll position; only the toolbar differs.
const demo = document.querySelector('.tap-demo');
const tap = document.querySelector('.ts-button-tap');
const state = document.querySelector('#reading .state');
if (demo && tap) {
  const toggle = () => {
    const shown = demo.dataset.state !== 'shown';
    demo.dataset.state = shown ? 'shown' : 'hidden';
    tap.setAttribute('aria-pressed', String(shown));
    tap.textContent = shown ? 'Scroll the page' : 'Tap the page';
    state.textContent = shown ? 'Toolbar showing. Same scroll position.' : 'Toolbar hidden.';
  };
  tap.addEventListener('click', toggle);
  demo.addEventListener('click', toggle);
}

// Same rules as AddressInput.stripTracking in the app.
const TRACKING = new Set(['fbclid', 'gclid', 'dclid', 'gbraid', 'wbraid', 'msclkid', 'mc_cid', 'mc_eid', 'igshid', 'yclid',
  '_hsenc', '_hsmi', 'mkt_tok', 'oly_anon_id', 'oly_enc_id', 'vero_id', 'si']);
function strip(url) {
  const q = url.indexOf('?');
  if (q < 0) return { url, removed: [] };
  let hash = url.indexOf('#', q);
  if (hash < 0) hash = url.length;
  const removed = [];
  const kept = url.substring(q + 1, hash).split('&').filter(part => {
    const name = part.split('=')[0].toLowerCase();
    const keep = part !== '' && !name.startsWith('utm_') && !TRACKING.has(name);
    if (!keep && part !== '') removed.push(part.split('=')[0]);
    return keep;
  });
  const base = url.substring(0, q) + (kept.length ? '?' + kept.join('&') : '');
  return { url: base + url.substring(hash), removed };
}
const input = document.getElementById('link-in');
const output = document.getElementById('link-out');
const removed = document.getElementById('link-removed');
if (input && output) {
  const run = () => {
    const r = strip(input.value.trim());
    output.textContent = r.url || ' ';
    removed.textContent = r.removed.length ? 'Removed: ' + r.removed.join(', ') : 'Nothing to remove.';
  };
  input.addEventListener('input', run);
  run();
}
})();
