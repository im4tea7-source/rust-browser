/*
 * Runs at document_start (before the page's HTML exists), which is the whole
 * point: the port is open and the chip is queued before the first paint.
 */
(function () {
  if (window.__portPingLoaded) return;
  window.__portPingLoaded = true;

  var port = chrome.runtime.connect({ name: 'ping' });
  var seq = 0;
  var chip = null;
  var lastRtt = null;

  function ensureChip() {
    if (chip || !document.body) return chip;
    chip = document.createElement('div');
    chip.className = 'rrf-port-ping';
    chip.textContent = 'port: opening…';
    document.body.appendChild(chip);
    return chip;
  }

  function paint(text, ok) {
    var el = ensureChip();
    if (!el) return;
    el.textContent = text;
    el.classList.toggle('bad', ok === false);
  }

  port.onMessage.addListener(function (message) {
    if (!message || message.type !== 'pong') return;
    lastRtt = Date.now() - message.sentAt;
    paint('port ' + message.seq + ' · ' + lastRtt + ' ms · ' + message.pings + ' total', true);
    document.documentElement.setAttribute('data-port-ping', String(lastRtt));
  });

  port.onDisconnect.addListener(function () {
    paint('port closed', false);
  });

  function ping() {
    seq += 1;
    var sentAt = Date.now();
    paint('port ' + seq + ' · …');
    port.postMessage({ type: 'ping', seq: seq, sentAt: sentAt, href: location.href });
  }

  ping();
  setInterval(ping, 4000);
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', ensureChip);
  } else {
    ensureChip();
  }
})();
