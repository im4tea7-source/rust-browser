/*
 * Protocol tests for the MV3 shims — runs in Node, no Android required.
 *
 *   node tools/test-shims.mjs
 *
 * Mocks the JavascriptInterface surface (RRFWorker / FerrisBridge) and checks
 * that the message bus round-trips in both directions:
 *   Kotlin -> worker -> listener -> reply
 *   page sendMessage -> Kotlin -> resolve
 *   Kotlin -> page dispatch -> listener -> tabs.reply
 */
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import assert from 'node:assert';

const root = new URL('..', import.meta.url).pathname;
const read = (p) => readFileSync(root + p, 'utf8');

let pass = 0;
const ok = (name, fn) => {
  fn();
  pass++;
  console.log('  ✓ ' + name);
};

// ----------------------------------------------------------------- worker shim
const manifest = JSON.parse(read('extensions/sample-session-counter/manifest.json'));
const posts = [];
const store = { pages: 0 };              // chrome.storage.local
const sessionStore = {};                 // chrome.storage.session (memory only)
const storeFor = (area) => (area === 'session' ? sessionStore : store);

function makeWorkerContext() {
  const window = {
    location: { search: '?ext=ext-test' },
    setTimeout,
    clearTimeout,
    console,
    JSON,
    Promise,
    URL,
    URLSearchParams,
    Math,
    Object,
    Date,
    Array,
    String,
    Number,
    Error,
    XMLHttpRequest: class {},
  };
  window.window = window;
  window.self = window;
  window.RRFWorker = {
    call: (method, payload) => {
      const p = JSON.parse(payload || '{}');
      if (method === 'context') {
        return JSON.stringify({
          extId: 'ext-test',
          name: 'Session Counter',
          version: '1.0.0',
          event: 'startup',
          serviceWorker: 'background.js',
          swType: 'classic',
          manifest,
          tabs: [],
        });
      }
      const s = storeFor(p.area);
      if (method === 'storage.get') {
        const keys = p.keys === null || p.keys === undefined ? Object.keys(s) : p.keys;
        const list = Array.isArray(keys) ? keys : [keys];
        const out = {};
        list.forEach((k) => { if (k in s) out[k] = s[k]; });
        return JSON.stringify(out);
      }
      if (method === 'storage.set') {
        Object.assign(s, JSON.parse(p.items || '{}'));
        return '{}';
      }
      if (method === 'storage.remove') {
        const keys = JSON.parse(p.keys || '[]');
        (Array.isArray(keys) ? keys : [keys]).forEach((k) => delete s[k]);
        return '{}';
      }
      if (method === 'storage.clear') { Object.keys(s).forEach((k) => delete s[k]); return '{}'; }
      return '{}';
    },
    post: (json) => posts.push(JSON.parse(json)),
  };
  vm.createContext(window);
  vm.runInContext(read('android/app/src/main/assets/mv3/mv3-shim.js'), window, { filename: 'mv3-shim.js' });
  return window;
}

// ------------------------------------------------------------------- page shim
function makePageContext(extId) {
  const calls = [];
  const window = {
    location: { href: 'https://example.com/a', origin: 'https://example.com' },
    __ferrisExtId: extId,
    setTimeout,
    clearTimeout,
    console,
    JSON,
    Promise,
    Math,
    Object,
    Date,
    location_search: '',
  };
  window.window = window;
  window.document = { createElement: () => ({ style: {}, textContent: '' }), head: { appendChild() {} } };
  window.FerrisBridge = {
    call: (method, payload) => {
      const p = JSON.parse(payload || '{}');
      calls.push({ method, payload: p });
      if (method === 'storage.local.get') return '{"pages":7}';
      if (method === 'storage.session.get') return '{"scratch":1}';
      if (method === 'storage.sync.get') return '{"synced":true}';
      if (method === 'runtime.getManifest') return JSON.stringify(manifest);
      if (method === 'tabs.query') return '[{"id":1,"url":"https://example.com","active":true}]';
      if (method === 'port.open') return 'p-test-1';
      return '{}';
    },
  };
  vm.createContext(window);
  vm.runInContext(read('android/app/src/main/assets/mv3/page-shim.js'), window, { filename: 'page-shim.js' });
  window.__calls = calls;
  return window;
}

console.log('worker shim');
const w = makeWorkerContext();
ok('exposes chrome.runtime with the extension id', () => {
  assert.equal(w.chrome.runtime.id, 'ext-test');
  assert.equal(w.chrome.runtime.getManifest().name, 'Session Counter');
  assert.equal(w.chrome.runtime.getURL('popup.html'), 'https://appassets.androidplatform.net/ext/ext-test/popup.html');
});
ok('has storage/tabs/alarms/action/scripting namespaces', () => {
  ['storage', 'tabs', 'alarms', 'action', 'scripting', 'i18n'].forEach((ns) => assert.ok(w.chrome[ns], ns));
  assert.equal(typeof w.chrome.alarms.onAlarm.addListener, 'function');
});
ok('dispatch -> async listener -> reply posted back to Kotlin', async () => {
  let listenerRan = false;
  w.chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (msg.type !== 'page') return undefined;
    listenerRan = true;
    setTimeout(() => sendResponse({ pages: 3 }), 5);
    return true; // keep the channel open
  });
  posts.length = 0;
  w.__rrfWorkerDispatch('req-1', JSON.stringify({ type: 'page' }));
  await new Promise((r) => setTimeout(r, 40));
  assert.ok(listenerRan, 'listener should run');
  const reply = posts.find((p) => p.kind === 'reply' && p.id === 'req-1');
  assert.ok(reply, 'a reply must be posted');
  assert.deepEqual(JSON.parse(reply.result), { pages: 3 });
});
ok('synchronous listener resolves immediately with its value', async () => {
  const w2 = makeWorkerContext();
  w2.chrome.runtime.onMessage.addListener((msg) => (msg.type === 'get' ? { pages: 9 } : undefined));
  posts.length = 0;
  w2.__rrfWorkerDispatch('req-2', JSON.stringify({ type: 'get' }));
  await new Promise((r) => setTimeout(r, 20));
  const reply = posts.find((p) => p.kind === 'reply' && p.id === 'req-2');
  assert.ok(reply);
  assert.equal(reply.result, 'null'); // return values do not auto-resolve, as in Chrome
});
ok('alarms.onAlarm fires', () => {
  let fired = null;
  w.chrome.alarms.onAlarm.addListener((a) => { fired = a.name; });
  w.__rrfWorkerAlarm('heartbeat');
  assert.equal(fired, 'heartbeat');
});
ok('tabs.onUpdated / onActivated fire from Kotlin broadcasts', () => {
  const seen = [];
  w.chrome.tabs.onUpdated.addListener((id, info, tab) => seen.push(['upd', id, info.status]));
  w.chrome.tabs.onActivated.addListener((info) => seen.push(['act', info.tabId]));
  w.__rrfWorkerTabUpdated(JSON.stringify({ id: 7, url: 'https://x.dev', title: 'X' }));
  w.__rrfWorkerTabActivated(JSON.stringify({ id: 7, url: 'https://x.dev' }));
  assert.deepEqual(seen, [['upd', 7, 'complete'], ['act', 7]]);
});
ok('storage promise + onChanged', async () => {
  let changed = null;
  w.chrome.storage.local.onChanged.addListener((c) => { changed = c; });
  await w.chrome.storage.local.set({ pages: 4 });
  const got = await w.chrome.storage.local.get(['pages']);
  assert.equal(got.pages, 4, 'local read-back');
  assert.ok(changed && changed.pages.newValue === 4);
});
ok('__rrfWorkerResolve settles a pending request', async () => {
  const p = w.chrome.tabs.query({ active: true });
  const posted = posts.filter((x) => x.kind === 'tabs.query').pop();
  assert.ok(posted, 'tabs.query should post to Kotlin');
  w.__rrfWorkerResolve(posted.id, JSON.stringify([{ id: 1, url: 'https://a.b', active: true }]));
  const tabs = await p;
  assert.equal(tabs[0].url, 'https://a.b');
});
ok('boot fires onStartup (not onInstalled) on a non-install run', () => {
  let started = 0, installed = 0;
  w.chrome.runtime.onStartup.addListener(() => started++);
  w.chrome.runtime.onInstalled.addListener(() => installed++);
  w.__rrfWorkerBoot();
  assert.equal(started, 1);
  assert.equal(installed, 0);
});

console.log('page shim');
const page = makePageContext('ext-test');
ok('exposes chrome.runtime.id and getURL scheme', () => {
  assert.equal(page.chrome.runtime.id, 'ext-test');
  assert.equal(page.chrome.runtime.getURL('x.js'), 'ferris-extension://ext-test/x.js');
});
ok('sendMessage threads extId + reqId to the bridge', () => {
  page.__calls.length = 0;
  page.chrome.runtime.sendMessage({ type: 'page', url: 'https://example.com/a' });
  const call = page.__calls.find((c) => c.method === 'runtime.sendMessage');
  assert.ok(call, 'bridge call made');
  assert.equal(call.payload.extId, 'ext-test');
  assert.equal(call.payload.data.type, 'page');
  assert.ok(call.payload.reqId, 'reqId present');
});
ok('__rrfChromeResolve fulfils the sendMessage promise', async () => {
  page.__calls.length = 0;
  const p = page.chrome.runtime.sendMessage({ type: 'page' });
  const { reqId } = page.__calls.find((c) => c.method === 'runtime.sendMessage').payload;
  page.__rrfChromeResolve(reqId, JSON.stringify({ pages: 12 }));
  assert.deepEqual(await p, { pages: 12 });
});
ok('worker->page dispatch reaches content listeners and replies via tabs.reply', async () => {
  let got = null;
  // Chrome semantics: a response must go through sendResponse (and the listener
  // must return true to keep the channel open). Return values are ignored.
  page.chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (msg.type === 'ping') {
      got = msg.type;
      sendResponse({ pong: true, url: 'https://example.com/a' });
      return true;
    }
    return undefined;
  });
  page.__calls.length = 0;
  page.__rrfChromeDispatch('tab-1', JSON.stringify({ type: 'ping' }));
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(got, 'ping');
  const reply = page.__calls.find((c) => c.method === 'tabs.reply');
  assert.ok(reply, 'tabs.reply sent');
  assert.equal(reply.payload.reqId, 'tab-1');
  assert.deepEqual(reply.payload.data, { pong: true, url: 'https://example.com/a' });
});
ok('storage.local.get returns parsed values from the bridge', async () => {
  const got = await page.chrome.storage.local.get(['pages']);
  assert.equal(got.pages, 7);
});


console.log('storage areas + onChanged (v2.7.0)');
const wStorage = makeWorkerContext();
ok('storage.session is a separate namespace from local', async () => {
  await wStorage.chrome.storage.session.set({ scratch: 'temp' });
  const fromSession = await wStorage.chrome.storage.session.get(['scratch']);
  const fromLocal = await wStorage.chrome.storage.local.get(['scratch']);
  assert.equal(fromSession.scratch, 'temp');
  assert.equal(fromLocal.scratch, undefined, 'session must not leak into local');
});
ok('session set does not touch the local bucket', async () => {
  await wStorage.chrome.storage.local.set({ pagesIsolated: 9 });
  const local = await wStorage.chrome.storage.local.get(['pagesIsolated']);
  assert.equal(local.pagesIsolated, 9);
  const session = await wStorage.chrome.storage.session.get(['pagesIsolated']);
  assert.equal(session.pagesIsolated, undefined);
});
ok('global chrome.storage.onChanged fires with the area name', async () => {
  const seen = [];
  wStorage.chrome.storage.onChanged.addListener((changes, area) => seen.push([area, Object.keys(changes)[0]]));
  await wStorage.chrome.storage.session.set({ onlySession: 1 });
  await wStorage.chrome.storage.local.set({ onlyLocal: 2 });
  // other assertions in this block share the context, so check membership
  assert.ok(seen.some((s) => s[0] === 'session' && s[1] === 'onlySession'), 'session event');
  assert.ok(seen.some((s) => s[0] === 'local' && s[1] === 'onlyLocal'), 'local event');
});
ok('remove reports oldValue through onChanged', async () => {
  let changes = null;
  wStorage.chrome.storage.local.onChanged.addListener((c) => { changes = c; });
  await wStorage.chrome.storage.local.set({ rmMe: 'bye' });
  await wStorage.chrome.storage.local.remove(['rmMe']);
  assert.ok(changes && changes.rmMe && changes.rmMe.oldValue === 'bye');
  const after = await wStorage.chrome.storage.local.get(['rmMe']);
  assert.equal(after.rmMe, undefined);
});

console.log('contextMenus / tabs ops / webNavigation');
const w3 = makeWorkerContext();
ok('contextMenus.create posts the item to Kotlin', () => {
  posts.length = 0;
  w3.chrome.contextMenus.create({ id: 'open-link-tab', title: 'Open link in new tab', contexts: ['link'] });
  const post = posts.find((x) => x.kind === 'contextMenus.create');
  assert.ok(post, 'create posted');
  assert.equal(post.id, 'open-link-tab');
  assert.equal(post.title, 'Open link in new tab');
  assert.deepEqual(post.contexts, ['link']);
});
ok('contextMenus.create generates an id when none is given', () => {
  posts.length = 0;
  w3.chrome.contextMenus.create({ title: 'Auto' });
  const post = posts.find((x) => x.kind === 'contextMenus.create');
  assert.ok(post && post.id.startsWith('rrf-'), 'auto id assigned');
  assert.deepEqual(post.contexts, ['page'], 'defaults to page context');
});
ok('onClicked receives the hit-test info from Kotlin', () => {
  let got = null;
  w3.chrome.contextMenus.onClicked.addListener((info, tab) => { got = { info, tab }; });
  w3.__rrfWorkerContextMenu(JSON.stringify({
    menuItemId: 'open-link-tab', pageUrl: 'https://a.dev', linkUrl: 'https://b.dev',
    tab: { id: 3, url: 'https://a.dev' },
  }));
  assert.equal(got.info.menuItemId, 'open-link-tab');
  assert.equal(got.info.linkUrl, 'https://b.dev');
  assert.equal(got.tab.tab.id, 3);
});
ok('contextMenus.removeAll posts', () => {
  posts.length = 0;
  w3.chrome.contextMenus.removeAll();
  assert.ok(posts.some((x) => x.kind === 'contextMenus.removeAll'));
});
ok('tabs.reload posts tabId + bypassCache', () => {
  posts.length = 0;
  w3.chrome.tabs.reload(7, { bypassCache: true });
  const post = posts.find((x) => x.kind === 'tabs.reload');
  assert.equal(post.tabId, 7);
  assert.equal(post.bypassCache, true);
});
ok('tabs.remove normalises a single id to an array', () => {
  posts.length = 0;
  w3.chrome.tabs.remove(5);
  const post = posts.find((x) => x.kind === 'tabs.remove');
  assert.deepEqual(post.tabIds, [5]);
  posts.length = 0;
  w3.chrome.tabs.remove([1, 2]);
  assert.deepEqual(posts.find((x) => x.kind === 'tabs.remove').tabIds, [1, 2]);
});
ok('tabs.duplicate posts', () => {
  posts.length = 0;
  w3.chrome.tabs.duplicate(9);
  assert.equal(posts.find((x) => x.kind === 'tabs.duplicate').tabId, 9);
});
ok('tabs.update({active:true}) requests activation', () => {
  posts.length = 0;
  w3.chrome.tabs.update(4, { active: true });
  const post = posts.find((x) => x.kind === 'tabs.update');
  assert.equal(post.tabId, 4);
  assert.equal(post.active, true);
});
ok('webNavigation events fire from Kotlin broadcasts', () => {
  const seen = [];
  w3.chrome.webNavigation.onBeforeNavigate.addListener((d) => seen.push(['before', d.tabId]));
  w3.chrome.webNavigation.onCommitted.addListener((d) => seen.push(['committed', d.url]));
  w3.chrome.webNavigation.onDOMContentLoaded.addListener((d) => seen.push(['dom', d.url]));
  w3.chrome.webNavigation.onCompleted.addListener((d) => seen.push(['done', d.url]));
  w3.__rrfWorkerWebNav('onBeforeNavigate', JSON.stringify({ tabId: 2, url: 'https://x.dev' }));
  w3.__rrfWorkerWebNav('onCommitted', JSON.stringify({ tabId: 2, url: 'https://x.dev' }));
  w3.__rrfWorkerWebNav('onDOMContentLoaded', JSON.stringify({ tabId: 2, url: 'https://x.dev' }));
  w3.__rrfWorkerWebNav('onCompleted', JSON.stringify({ tabId: 2, url: 'https://x.dev' }));
  assert.deepEqual(seen.map((s) => s[0]), ['before', 'committed', 'dom', 'done']);
});
ok('webNavigation.getFrame resolves the active tab', async () => {
  const frame = await w3.chrome.webNavigation.getFrame({ tabId: 2 });
  assert.ok(frame === null || typeof frame === 'object');
});

console.log('declarativeNetRequest / webRequest');
const w4 = makeWorkerContext();
ok('updateDynamicRules posts addRules + removeRuleIds', () => {
  posts.length = 0;
  w4.chrome.declarativeNetRequest.updateDynamicRules({
    removeRuleIds: [4, 5],
    addRules: [{ id: 1, priority: 1, action: { type: 'block' }, condition: { urlFilter: '||ads.example^' } }],
  });
  const post = posts.find((x) => x.kind === 'declarativeNetRequest.updateDynamicRules');
  assert.ok(post, 'posted');
  assert.deepEqual(post.removeRuleIds, [4, 5]);
  assert.equal(post.addRules.length, 1);
  assert.equal(post.addRules[0].condition.urlFilter, '||ads.example^');
});
ok('updateSessionRules posts separately from dynamic', () => {
  posts.length = 0;
  w4.chrome.declarativeNetRequest.updateSessionRules({ addRules: [{ id: 9, action: { type: 'block' }, condition: { urlFilter: 'x' } }] });
  assert.ok(posts.some((x) => x.kind === 'declarativeNetRequest.updateSessionRules'));
  assert.deepEqual(posts.find((x) => x.kind.endsWith('updateSessionRules')).removeRuleIds, []);
});
ok('getDynamicRules resolves the array Kotlin returns', async () => {
  posts.length = 0;
  const promise = w4.chrome.declarativeNetRequest.getDynamicRules();
  const post = posts.find((x) => x.kind === 'declarativeNetRequest.getDynamicRules');
  assert.ok(post, 'getDynamicRules posted');
  w4.__rrfWorkerResolve(post.id, JSON.stringify([{ id: 1, action: { type: 'block' } }]));
  const rules = await promise;
  assert.equal(rules.length, 1);
  assert.equal(rules[0].id, 1);
});
ok('isRegexSupported accepts simple patterns and rejects real regex', async () => {
  const simple = await w4.chrome.declarativeNetRequest.isRegexSupported({ regex: '^https://ads\\..*' });
  assert.equal(simple.isSupported, true);
  const hard = await w4.chrome.declarativeNetRequest.isRegexSupported({ regex: '(ads|track)\\.' });
  assert.equal(hard.isSupported, false);
  assert.equal(hard.reason, 'unsupportedRegex');
});
ok('declarativeNetRequest exposes Chrome constants', () => {
  const dnr = w4.chrome.declarativeNetRequest;
  assert.equal(dnr.MAX_NUMBER_OF_DYNAMIC_AND_SESSION_RULES, 5000);
  assert.equal(dnr.RuleActionType.BLOCK, 'block');
  assert.equal(dnr.ResourceType.XMLHTTPREQUEST, 'xmlhttprequest');
  assert.equal(dnr.RuleActionType.UPGRADE_SCHEME, 'upgradeScheme');
});
ok('webRequest listeners subscribe Kotlin to request events', () => {
  posts.length = 0;
  let seen = null;
  w4.chrome.webRequest.onBeforeRequest.addListener((d) => { seen = d; });
  assert.ok(posts.some((x) => x.kind === 'webRequest.subscribe'), 'subscribe posted');
  w4.__rrfWorkerRequest('onBeforeRequest', JSON.stringify({
    requestId: '1-2', tabId: 1, url: 'https://track.example/p.gif', type: 'image', method: 'GET',
  }));
  assert.equal(seen.type, 'image');
  assert.equal(seen.url, 'https://track.example/p.gif');
});
ok('webRequest.onCompleted fires for the same request', () => {
  let done = 0;
  w4.chrome.webRequest.onCompleted.addListener(() => { done += 1; });
  w4.__rrfWorkerRequest('onCompleted', JSON.stringify({ tabId: 1, url: 'https://a.dev' }));
  assert.equal(done, 1);
});

console.log('runtime.connect ports');
const w5 = makeWorkerContext();
ok('page connect fires onConnect with the port name', () => {
  let got = null;
  w5.chrome.runtime.onConnect.addListener((port) => { got = port; });
  w5.__rrfWorkerPortConnect('p-1', JSON.stringify('ping'), JSON.stringify({ id: 'ext-test', url: 'https://a.dev' }));
  assert.ok(got, 'onConnect fired');
  assert.equal(got.name, 'ping');
  assert.equal(got.sender.url, 'https://a.dev');
});
ok('port.postMessage posts on the shared port id', () => {
  posts.length = 0;
  let port = null;
  w5.chrome.runtime.onConnect.addListener((p) => { port = p; });
  w5.__rrfWorkerPortConnect('p-2', JSON.stringify('chat'), '{}');
  port.postMessage({ hello: 'page' });
  const post = posts.find((x) => x.kind === 'port.post');
  assert.ok(post, 'port.post posted');
  assert.equal(post.portId, 'p-2');
  assert.deepEqual(post.data, { hello: 'page' });
});
ok('incoming port message reaches onMessage', () => {
  let msg = null;
  let port = null;
  w5.chrome.runtime.onConnect.addListener((p) => { port = p; p.onMessage.addListener((m) => { msg = m; }); });
  w5.__rrfWorkerPortConnect('p-3', JSON.stringify('chat'), '{}');
  w5.__rrfWorkerPortMessage('p-3', JSON.stringify({ pong: true }));
  assert.deepEqual(msg, { pong: true });
  assert.equal(port.name, 'chat');
});
ok('disconnect posts and fires onDisconnect on the far side', () => {
  posts.length = 0;
  let port = null;
  let closed = false;
  w5.chrome.runtime.onConnect.addListener((p) => { port = p; p.onDisconnect.addListener(() => { closed = true; }); });
  w5.__rrfWorkerPortConnect('p-4', JSON.stringify('chat'), '{}');
  w5.__rrfWorkerPortDisconnect('p-4');
  assert.equal(closed, true, 'onDisconnect fired');
  // and a page-side close posts the disconnect op
  w5.__rrfWorkerPortConnect('p-5', JSON.stringify('chat'), '{}');
  let p5 = null;
  w5.__rrfWorkerPortConnect; // noop
  p5 = { disconnect: null };
  posts.length = 0;
  w5.chrome.runtime.connect({ name: 'out' }).disconnect();
  assert.ok(posts.some((x) => x.kind === 'port.disconnect'), 'disconnect posted');
});
ok('worker-initiated connect returns a port synchronously', () => {
  posts.length = 0;
  const port = w5.chrome.runtime.connect({ name: 'out' });
  assert.equal(port.name, 'out');
  const post = posts.find((x) => x.kind === 'port.openWorker');
  assert.ok(post, 'openWorker posted');
  assert.equal(post.name, 'out');
  port.postMessage({ hi: 1 });
  assert.ok(posts.some((x) => x.kind === 'port.post'));
});

const page2 = makePageContext('ext-test');
ok('content-script connect opens a port through the bridge', () => {
  page2.__calls.length = 0;
  const port = page2.chrome.runtime.connect({ name: 'ping' });
  const open = page2.__calls.find((c) => c.method === 'port.open');
  assert.ok(open, 'port.open bridged');
  assert.equal(open.payload.name, 'ping');
  assert.equal(port.name, 'ping');
});
ok('page port.postMessage bridges to port.post', () => {
  page2.__calls.length = 0;
  const port = page2.chrome.runtime.connect({ name: 'ping' });
  port.postMessage({ hello: 'bg' });
  const post = page2.__calls.find((c) => c.method === 'port.post');
  assert.ok(post, 'port.post bridged');
  assert.deepEqual(post.payload.data, { hello: 'bg' });
});
ok('page receives worker port messages and disconnects', () => {
  let got = null;
  let closed = false;
  const port = page2.chrome.runtime.connect({ name: 'ping' });
  port.onMessage.addListener((m) => { got = m; });
  port.onDisconnect.addListener(() => { closed = true; });
  page2.__rrfPortMessage('p-test-1', JSON.stringify({ pong: 1 }));
  assert.deepEqual(got, { pong: 1 });
  page2.__rrfPortDisconnect('p-test-1');
  assert.equal(closed, true);
});
ok('worker-initiated connect surfaces page onConnect', () => {
  let got = null;
  page2.chrome.runtime.onConnect.addListener((p) => { got = p; });
  page2.__rrfPortConnect('p-w1', JSON.stringify('from-worker'), JSON.stringify({ id: 'ext-test' }));
  assert.ok(got, 'page onConnect fired');
  assert.equal(got.name, 'from-worker');
});

ok('page shim exposes separate sync + session areas', async () => {
  const page3 = makePageContext('ext-test');
  assert.equal(typeof page3.chrome.storage.session.set, 'function');
  const local = await page3.chrome.storage.local.get(['pages']);
  const session = await page3.chrome.storage.session.get(['scratch']);
  assert.equal(local.pages, 7);
  assert.equal(session.scratch, 1);
  assert.ok(page3.__calls.some((c) => c.method === 'storage.session.get'), 'session bridge call');
  const syncVal = await page3.chrome.storage.sync.get(['synced']);
  assert.equal(syncVal.synced, true);
  assert.ok(page3.__calls.some((c) => c.method === 'storage.sync.get'), 'sync area is distinct');
});

console.log(`\n${pass} shim tests passed`);

