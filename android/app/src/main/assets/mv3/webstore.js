/*
 * RRF Browser — Chrome Web Store helper.
 *
 * Injected into chromewebstore.google.com / chrome.google.com/webstore pages.
 *
 * Why: Google's store refuses to offer installation to a WebView ("available on
 * desktop"), and even a desktop UA can't complete a real Chrome install from
 * here. So we add our *own* install affordance that talks to the native CRX3
 * pipeline, and we keep it in sync across the store's SPA navigation.
 */
(function () {
  'use strict';

  var ID_RE = /[a-p]{32}/;
  var BTN_ID = '__rrf_store_btn';

  if (window.__rrfStore) {
    try { window.__rrfStore.refresh(); } catch (e) {}
    return;
  }

  function extIdFromPage() {
    var m = ID_RE.exec(location.pathname || '');
    if (m) return m[0];
    var sel = ['[data-item-id]', 'meta[itemprop="identifier"]', 'link[rel="canonical"]'];
    for (var i = 0; i < sel.length; i++) {
      var el = document.querySelector(sel[i]);
      if (!el) continue;
      var v = el.getAttribute('data-item-id') || el.getAttribute('content') || el.getAttribute('href') || '';
      var mm = ID_RE.exec(v);
      if (mm) return mm[0];
    }
    var links = document.querySelectorAll('a[href*="/detail/"]');
    for (var j = 0; j < links.length; j++) {
      var m2 = ID_RE.exec(links[j].getAttribute('href') || '');
      if (m2) return m2[0];
    }
    return '';
  }

  function bridge(method, payload) {
    try {
      if (!window.FerrisBridge) return '';
      return window.FerrisBridge.call(method, JSON.stringify(payload || {})) || '';
    } catch (e) {
      return '';
    }
  }

  function parse(json, fallback) {
    try { return JSON.parse(json || '') || fallback; } catch (e) { return fallback; }
  }

  // ------------------------------------------------------------------- button
  var btn = document.createElement('button');
  btn.id = BTN_ID;
  btn.type = 'button';
  btn.style.cssText = [
    'position:fixed', 'right:18px', 'bottom:96px', 'z-index:2147483647',
    'display:flex', 'align-items:center', 'gap:8px',
    'padding:12px 18px', 'border:1px solid rgba(255,255,255,.9)', 'border-radius:999px',
    'font:700 14px/1 -apple-system,system-ui,"Segoe UI",Roboto,sans-serif',
    'color:#062031', 'cursor:pointer',
    'background:linear-gradient(180deg,#ffffff,#bfe9ff 55%,#8fd6ff)',
    'box-shadow:0 10px 26px rgba(0,40,70,.35), inset 0 1px 0 #fff',
    'transform:translateY(0)', 'transition:transform .16s ease, box-shadow .16s ease',
    'user-select:none', '-webkit-tap-highlight-color:transparent',
  ].join(';');
  btn.addEventListener('pointerdown', function () { btn.style.transform = 'translateY(1px)'; });
  btn.addEventListener('pointerup', function () { btn.style.transform = 'translateY(0)'; });

  function setLabel(text, tone) {
    var icon = tone === 'ok' ? '\u2713' : tone === 'err' ? '\u26a0' : '\u002b';
    btn.textContent = icon + '  ' + text;
    btn.style.background = tone === 'ok'
      ? 'linear-gradient(180deg,#ffffff,#b8f5d0 55%,#7fe3a8)'
      : tone === 'err'
        ? 'linear-gradient(180deg,#fff,#ffd0c4 55%,#ffab93)'
        : 'linear-gradient(180deg,#ffffff,#bfe9ff 55%,#8fd6ff)';
  }

  var currentTone = '';
  function refresh() {
    var id = extIdFromPage();
    if (!id) { btn.style.display = 'none'; return; }
    btn.style.display = 'flex';
    var status = parse(bridge('webstore.status', { id: id }), {});
    if (status && status.installed) {
      currentTone = 'ok';
      setLabel('Added to RRF \u00b7 ' + (status.name || 'installed'), 'ok');
      btn.disabled = true;
      btn.style.opacity = '.85';
      btn.style.cursor = 'default';
    } else {
      btn.disabled = false;
      btn.style.opacity = '1';
      btn.style.cursor = 'pointer';
      currentTone = '';
      setLabel('Add to RRF Browser', '');
    }
  }

  btn.addEventListener('click', function () {
    if (btn.disabled) return;
    var id = extIdFromPage();
    if (!id) { setLabel('Open an extension page first', 'err'); return; }
    btn.disabled = true;
    btn.style.cursor = 'wait';
    setLabel('Installing\u2026', '');
    try {
      if (!window.FerrisBridge) throw new Error('bridge');
      window.FerrisBridge.call('webstore.install', JSON.stringify({ id: id, url: location.href }));
    } catch (e) {
      btn.disabled = false;
      btn.style.cursor = 'pointer';
      setLabel('Bridge unavailable', 'err');
    }
  });

  /** Called from Kotlin when the install finishes. */
  window.__rrfStoreResult = function (ok, message) {
    btn.disabled = false;
    btn.style.cursor = 'pointer';
    if (ok) {
      setLabel(message || 'Added to RRF', 'ok');
      btn.disabled = true;
      btn.style.cursor = 'default';
    } else {
      setLabel(message || 'Install failed', 'err');
      btn.style.background = 'linear-gradient(180deg,#fff,#ffd0c4 55%,#ffab93)';
    }
  };

  // Google's own install path, when it exists at all.
  try {
    window.chrome = window.chrome || {};
    window.chrome.webstore = window.chrome.webstore || {};
    window.chrome.webstore.install = function (url, success, fail) {
      btn.click();
      if (fail) setTimeout(function () { fail('handled by RRF Browser'); }, 0);
    };
  } catch (e) {}

  document.documentElement.appendChild(btn);

  // The store is a single-page app: re-resolve the id on navigation.
  var lastHref = location.href;
  setInterval(function () {
    if (location.href !== lastHref) {
      lastHref = location.href;
      refresh();
    }
  }, 1000);

  window.__rrfStore = { refresh: refresh, id: extIdFromPage };
  refresh();
})();
