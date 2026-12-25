// Sanity-check the injected store script against a fake page + bridge.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import assert from 'node:assert';

const src = readFileSync('android/app/src/main/assets/mv3/webstore.js', 'utf8');
const calls = [];
let clicked = null;

const mkEl = (tag) => ({
  tagName: tag.toUpperCase(), style: { cssText: '' }, attrs: {}, children: [],
  setAttribute(k, v) { this.attrs[k] = v; }, getAttribute(k) { return this.attrs[k] ?? null; },
  appendChild(c) { this.children.push(c); }, addEventListener(t, fn) { if (t === 'click') clicked = fn; },
  textContent: '', id: '', disabled: false, click() { if (this.onclick) this.onclick(); },
});

const doc = {
  documentElement: mkEl('html'),
  createElement: mkEl,
  querySelector: (sel) => (sel === '[data-item-id]' ? { getAttribute: () => 'cjpalhdlnbpafiamejdnhcphjbkeiagm' } : null),
  querySelectorAll: () => [],
};

const win = {
  location: { pathname: '/detail/ublock-origin/cjpalhdlnbpafiamejdnhcphjbkeiagm', href: 'https://chromewebstore.google.com/detail/x/cjpalhdlnbpafiamejdnhcphjbkeiagm' },
  document: doc,
  FerrisBridge: { call: (m, p) => { calls.push([m, JSON.parse(p)]); return m === 'webstore.status' ? '{"installed":false}' : '{}'; } },
  setInterval: () => 0,
  setTimeout: (fn) => fn(),
  console, JSON, Promise, RegExp, Object, Error, Math,
};
win.window = win;
vm.createContext(win);
vm.runInContext(src, win);

const btn = doc.documentElement.children.find((c) => c.id === '__rrf_store_btn');
assert.ok(btn, 'button injected');
assert.match(btn.textContent, /Add to RRF/, 'button label');
assert.ok(calls.some(([m]) => m === 'webstore.status'), 'status queried on load');
assert.equal(win.__rrfStore.id(), 'cjpalhdlnbpafiamejdnhcphjbkeiagm', 'id parsed from path');

clicked && clicked();
const install = calls.find(([m]) => m === 'webstore.install');
assert.ok(install, 'install bridge call fired');
assert.equal(install[1].id, 'cjpalhdlnbpafiamejdnhcphjbkeiagm');

win.__rrfStoreResult(false, 'HTTP 204');
assert.match(btn.textContent, /HTTP 204/, 'error surfaces on the button');
win.__rrfStoreResult(true, 'Added uBlock Origin');
assert.match(btn.textContent, /Added uBlock Origin/, 'success surfaces');
assert.equal(btn.disabled, true, 'button locks after success');

console.log('webstore.js: 8 assertions passed');
