/*
 * MV3 background service worker for RRF Browser.
 *
 * Exercises the parts of the worker runtime that matter:
 *   - chrome.runtime.onInstalled / onStartup lifecycle
 *   - chrome.runtime.onMessage (called by content.js on every page)
 *   - chrome.storage.local (persisted per extension)
 *   - chrome.action.setBadgeText (rendered in the Extensions sheet)
 *   - chrome.alarms (a repeating heartbeat)
 */

var MAX_SEEN = 200;

function readCount() {
  return chrome.storage.local.get(['pages']).then(function (data) {
    return typeof data.pages === 'number' ? data.pages : 0;
  });
}

function writeBadge(count) {
  var text = count > 999 ? '999+' : String(count);
  chrome.action.setBadgeText({ text: count > 0 ? text : '' });
  chrome.action.setTitle({ title: 'Session Counter — ' + count + ' pages' });
}

function bump(delta) {
  return readCount().then(function (count) {
    var next = Math.max(0, count + delta);
    return chrome.storage.local.set({ pages: next }).then(function () {
      writeBadge(next);
      return next;
    });
  });
}

chrome.runtime.onInstalled.addListener(function (details) {
  console.log('[session-counter] installed', details && details.reason);
  chrome.storage.local.set({ pages: 0, installedAt: Date.now() }).then(function () {
    writeBadge(0);
  });
});

chrome.runtime.onStartup.addListener(function () {
  readCount().then(writeBadge);
  // heartbeat: keeps the badge honest even if a page message is missed
  chrome.alarms.create('heartbeat', { periodInMinutes: 1 });
});

chrome.runtime.onMessage.addListener(function (message, sender, sendResponse) {
  if (!message || !message.type) return undefined;

  if (message.type === 'page') {
    bump(1).then(function (count) {
      sendResponse({ pages: count, url: message.url || (sender && sender.url) || '' });
    });
    return true; // async response
  }

  if (message.type === 'get') {
    readCount().then(function (count) {
      sendResponse({ pages: count });
    });
    return true;
  }

  if (message.type === 'reset') {
    chrome.storage.local.set({ pages: 0 }).then(function () {
      writeBadge(0);
      sendResponse({ pages: 0 });
    });
    return true;
  }

  if (message.type === 'recent') {
    chrome.storage.local.get(['recent']).then(function (data) {
      sendResponse({ recent: data.recent || [] });
    });
    return true;
  }

  return undefined;
});

chrome.alarms.onAlarm.addListener(function (alarm) {
  if (alarm.name !== 'heartbeat') return;
  chrome.storage.local.set({ lastHeartbeat: Date.now() }).then(readCount).then(writeBadge);
});

// Track the most recent URLs (bounded) so the popup can show a list.
chrome.runtime.onMessage.addListener(function (message, sender, sendResponse) {
  if (!message || message.type !== 'visited') return undefined;
  chrome.storage.local.get(['recent']).then(function (data) {
    var recent = data.recent || [];
    recent.unshift({ url: message.url, at: Date.now() });
    if (recent.length > MAX_SEEN) recent = recent.slice(0, MAX_SEEN);
    chrome.storage.local.set({ recent: recent }).then(function () { sendResponse({ ok: true }); });
  });
  return true;
});

console.log('[session-counter] service worker loaded');
