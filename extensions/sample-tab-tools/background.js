/*
 * Tab Tools — exercises the v1.9.0 surface:
 *   chrome.contextMenus.create / onClicked   (long-press a link or the page)
 *   chrome.tabs.create / duplicate / reload / remove / update({active})
 *   chrome.webNavigation.onCommitted / onCompleted
 *
 * Everything here is background-only: no content script is injected.
 */

function buildMenus() {
  chrome.contextMenus.removeAll(function () {
    chrome.contextMenus.create({ id: 'open-link-tab', title: 'Open link in new tab', contexts: ['link'] });
    chrome.contextMenus.create({ id: 'search-link', title: 'Search this link', contexts: ['link'] });
    chrome.contextMenus.create({ id: 'duplicate-tab', title: 'Duplicate this tab', contexts: ['page'] });
    chrome.contextMenus.create({ id: 'reload-tab', title: 'Reload this tab', contexts: ['page'] });
    chrome.contextMenus.create({ id: 'close-tab', title: 'Close this tab', contexts: ['page'] });
    console.log('[tab-tools] menus registered');
  });
}

chrome.runtime.onInstalled.addListener(buildMenus);
chrome.runtime.onStartup.addListener(buildMenus);

chrome.contextMenus.onClicked.addListener(function (info, tab) {
  var tabId = tab && tab.id;
  switch (info.menuItemId) {
    case 'open-link-tab':
      chrome.tabs.create({ url: info.linkUrl });
      break;
    case 'search-link':
      chrome.tabs.create({ url: 'https://duckduckgo.com/?q=' + encodeURIComponent(info.linkUrl || '') });
      break;
    case 'duplicate-tab':
      chrome.tabs.duplicate(tabId);
      break;
    case 'reload-tab':
      chrome.tabs.reload(tabId, { bypassCache: true });
      break;
    case 'close-tab':
      chrome.tabs.remove(tabId);
      break;
    default:
      console.log('[tab-tools] unhandled item', info.menuItemId);
  }
});

var navCount = 0;

function bump(delta) {
  chrome.storage.local.get(['navs']).then(function (d) {
    navCount = (typeof d.navs === 'number' ? d.navs : 0) + delta;
    chrome.storage.local.set({ navs: navCount });
    chrome.action.setBadgeText({ text: navCount > 0 ? String(navCount) : '' });
    chrome.action.setTitle({ title: 'Tab Tools — ' + navCount + ' navigations' });
  });
}

chrome.webNavigation.onCommitted.addListener(function (details) {
  bump(1);
  console.log('[tab-tools] committed', details.tabId, details.url);
});

chrome.webNavigation.onCompleted.addListener(function (details) {
  chrome.storage.local.set({ lastUrl: details.url, lastAt: Date.now() });
});

chrome.runtime.onMessage.addListener(function (message, sender, sendResponse) {
  if (message && message.type === 'stats') {
    chrome.storage.local.get(['navs', 'lastUrl']).then(function (d) {
      sendResponse({ navs: d.navs || 0, lastUrl: d.lastUrl || '' });
    });
    return true;
  }
  if (message && message.type === 'reset') {
    chrome.storage.local.set({ navs: 0 }).then(function () {
      chrome.action.setBadgeText({ text: '' });
      sendResponse({ navs: 0 });
    });
    return true;
  }
  return undefined;
});

console.log('[tab-tools] service worker loaded');
