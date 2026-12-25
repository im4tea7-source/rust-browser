/*
 * Content script: reports the visit to the extension's service worker and shows
 * a small acknowledgement pill. This is the page -> worker -> page round trip.
 */
(function () {
  if (window.__sessionCounterInjected) return;
  window.__sessionCounterInjected = true;

  function toast(text) {
    try {
      var el = document.createElement('div');
      el.textContent = text;
      el.style.cssText = [
        'position:fixed', 'z-index:2147483647', 'right:14px', 'bottom:96px',
        'padding:9px 14px', 'border-radius:999px', 'font:600 12px/1.2 system-ui,sans-serif',
        'color:#08202c', 'background:linear-gradient(180deg,#e9fbff,#b9ecff)',
        'box-shadow:0 8px 24px rgba(0,0,0,.28), inset 0 1px 0 #fff',
        'opacity:0', 'transform:translateY(8px)', 'transition:opacity .25s, transform .25s',
        'pointer-events:none',
      ].join(';');
      (document.body || document.documentElement).appendChild(el);
      requestAnimationFrame(function () { el.style.opacity = '1'; el.style.transform = 'translateY(0)'; });
      setTimeout(function () {
        el.style.opacity = '0';
        setTimeout(function () { el.remove(); }, 300);
      }, 2600);
    } catch (e) { /* ignore */ }
  }

  try {
    var url = location.href;
    chrome.runtime.sendMessage({ type: 'page', url: url }).then(function (res) {
      if (res && typeof res.pages === 'number') {
        toast('RRF · ' + res.pages + (res.pages === 1 ? ' page this session' : ' pages this session'));
      }
      return chrome.runtime.sendMessage({ type: 'visited', url: url });
    }).catch(function () {
      // no worker running (extension disabled) — stay silent
    });
  } catch (e) { /* ignore */ }

  // worker -> page ping (used by the popup's "Ping tab" button)
  chrome.runtime.onMessage.addListener(function (msg, sender, sendResponse) {
    if (msg && msg.type === 'ping') {
      sendResponse({ pong: true, url: location.href, title: document.title });
      return true;
    }
    return undefined;
  });
})();
