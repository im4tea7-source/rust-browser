/*
 * Port Ping — background half.
 *
 * A content script opens a long-lived port at document_start; this worker echoes
 * every message back on the same port so the page can measure the round trip.
 */

var pings = 0;

chrome.runtime.onConnect.addListener(function (port) {
  console.log('[port-ping] connected: ' + port.name + ' from ' + ((port.sender || {}).url || 'unknown'));

  port.onMessage.addListener(function (message) {
    if (!message) return;
    if (message.type === 'ping') {
      pings += 1;
      port.postMessage({
        type: 'pong',
        seq: message.seq,
        sentAt: message.sentAt,
        at: Date.now(),
        pings: pings,
        href: message.href,
      });
    }
  });

  port.onDisconnect.addListener(function () {
    console.log('[port-ping] disconnected: ' + port.name);
  });
});

chrome.runtime.onMessage.addListener(function (message, sender, sendResponse) {
  if (message && message.type === 'stats') {
    sendResponse({ pings: pings });
    return true;
  }
  return undefined;
});

console.log('[port-ping] service worker loaded');
