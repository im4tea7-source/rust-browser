/*
 * Mini Shield — exercises chrome.declarativeNetRequest end to end.
 *
 * Rules are session rules (memory-only, Chrome's default for on-demand filters):
 * they are installed when the worker starts and dropped when the shield is
 * switched off. Matching happens in the Rust core; this file only declares intent.
 */

var BASE_RULES = [
  {
    id: 1,
    priority: 1,
    action: { type: 'block' },
    condition: {
      urlFilter: '||doubleclick.net^',
      resourceTypes: ['script', 'image', 'xmlhttprequest', 'sub_frame'],
    },
  },
  {
    id: 2,
    priority: 1,
    action: { type: 'block' },
    condition: {
      urlFilter: '||googletagmanager.com^',
      resourceTypes: ['script', 'xmlhttprequest'],
    },
  },
  {
    id: 3,
    priority: 1,
    action: { type: 'block' },
    condition: {
      urlFilter: '||google-analytics.com^',
      resourceTypes: ['script', 'image', 'xmlhttprequest'],
    },
  },
  {
    id: 4,
    priority: 1,
    action: { type: 'block' },
    condition: {
      urlFilter: '/ads/*',
      resourceTypes: ['image', 'sub_frame'],
    },
  },
  {
    id: 5,
    priority: 1,
    action: { type: 'block' },
    condition: {
      urlFilter: '||amazon-adsystem.com^',
      resourceTypes: ['script', 'image', 'xmlhttprequest'],
    },
  },
  {
    id: 6,
    priority: 2,
    action: { type: 'upgradeScheme' },
    condition: { resourceTypes: ['main_frame'] },
  },
];

var RULE_IDS = BASE_RULES.map(function (r) { return r.id; });
var enabled = true;
var blocked = 0;

function setBadge(n) {
  chrome.action.setBadgeText({ text: n > 0 ? String(n) : '' });
}

function applyState() {
  if (enabled) {
    chrome.declarativeNetRequest.updateSessionRules({
      removeRuleIds: RULE_IDS,
      addRules: BASE_RULES,
    }).then(function () {
      console.log('[mini-shield] armed with ' + BASE_RULES.length + ' rules');
      setBadge(blocked);
    });
  } else {
    chrome.declarativeNetRequest.updateSessionRules({ removeRuleIds: RULE_IDS, addRules: [] })
      .then(function () {
        console.log('[mini-shield] disarmed');
        setBadge(0);
      });
  }
}

chrome.runtime.onInstalled.addListener(function () {
  chrome.storage.local.get(['enabled']).then(function (d) {
    enabled = d.enabled !== false;
    applyState();
  });
});

chrome.runtime.onStartup.addListener(applyState);

// webRequest is observational in MV3 — enough to count what the rules stopped.
chrome.webRequest.onBeforeRequest.addListener(function (details) {
  if (details && details.rrfBlocked) {
    blocked += 1;
    setBadge(blocked);
  }
});

chrome.storage.local.get(['enabled']).then(function (d) {
  enabled = d.enabled !== false;
  applyState();
  console.log('[mini-shield] service worker loaded');
});

chrome.runtime.onMessage.addListener(function (message, sender, sendResponse) {
  if (!message) return undefined;
  if (message.type === 'state') {
    chrome.declarativeNetRequest.getSessionRules().then(function (rules) {
      sendResponse({ enabled: enabled, rules: (rules || []).length, blocked: blocked });
    });
    return true;
  }
  if (message.type === 'toggle') {
    enabled = !enabled;
    chrome.storage.local.set({ enabled: enabled }).then(function () {
      if (enabled) blocked = 0;
      applyState();
      sendResponse({ enabled: enabled, rules: enabled ? BASE_RULES.length : 0, blocked: blocked });
    });
    return true;
  }
  return undefined;
});
