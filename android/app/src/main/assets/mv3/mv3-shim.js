/*
 * RRF Browser — MV3 service-worker shim.
 *
 * Runs inside a hidden WebView page (assets/mv3/worker.html) before the
 * extension's own service_worker script, so `chrome.*` is available at top
 * level exactly as it is in Chrome. Kotlin calls the __rrfWorker* hooks; JS
 * calls the RRFWorker JavascriptInterface.
 *
 * Supported: runtime (id/getManifest/getURL/sendMessage/onMessage/onInstalled/
 * onStartup/onConnect stub), storage.local + storage.sync (promise + callback,
 * onChanged), tabs (query/get/getCurrent/sendMessage/create/update/onUpdated/
 * onActivated/onRemoved), alarms, action (badge/title/onClicked),
 * scripting.executeScript, i18n stub, permissions stub.
 */
(function () {
  'use strict';
  if (window.chrome && window.chrome.__rrfWorker) return;

  var DOMAIN = 'appassets.androidplatform.net';
  var params = new URLSearchParams(location.search);
  var preCtxId = params.get('ext') || '';
  var ctx = {};
  try {
    ctx = JSON.parse(RRFWorker.call('context', '{}'));
  } catch (e) {
    ctx = { extId: preCtxId, event: 'startup', serviceWorker: '', manifest: {} };
  }
  var extId = ctx.extId || preCtxId;
  var base = 'https://' + DOMAIN + '/ext/' + extId + '/';

  var pending = {};
  var seq = 0;

  // ---------------------------------------------------------------- plumbing
  function Event() { this._l = []; }
  Event.prototype.addListener = function (fn) { if (this._l.indexOf(fn) < 0) this._l.push(fn); };
  Event.prototype.removeListener = function (fn) {
    var i = this._l.indexOf(fn); if (i >= 0) this._l.splice(i, 1);
  };
  Event.prototype.hasListener = function (fn) { return this._l.indexOf(fn) >= 0; };
  Event.prototype.hasListeners = function () { return this._l.length > 0; };
  Event.prototype.dispatch = function () {
    var args = arguments, out = [];
    this._l.slice().forEach(function (fn) {
      try { out.push(fn.apply(null, args)); } catch (e) { console.error('[rrf-sw]', e); }
    });
    return out;
  };

  function cb2promise(p, cb) {
    if (typeof cb === 'function') {
      p.then(function (v) { try { cb(v); } catch (e) { console.error(e); } });
      return undefined;
    }
    return p;
  }

  /** async call into Kotlin; resolved by __rrfWorkerResolve */
  function req(kind, extra, timeoutMs) {
    return new Promise(function (resolve) {
      var id = 'w' + (++seq);
      pending[id] = resolve;
      var payload = { kind: kind, id: id };
      if (extra) for (var k in extra) payload[k] = extra[k];
      try {
        RRFWorker.post(JSON.stringify(payload));
      } catch (e) {
        delete pending[id]; resolve(null); return;
      }
      setTimeout(function () {
        if (pending[id]) { delete pending[id]; resolve(null); }
      }, timeoutMs || 12000);
    });
  }

  function parse(json, fallback) {
    if (json === null || json === undefined) return fallback;
    try { return JSON.parse(json); } catch (e) { return fallback; }
  }

  // ------------------------------------------------------------- runtime bus
  var onMessage = new Event();
  var onInstalled = new Event();
  var onStartup = new Event();
  var onConnect = new Event();
  var onSuspend = new Event();
  var onUpdateAvailable = new Event();

  function dispatchMessage(msg, sender) {
    return new Promise(function (resolve) {
      var done = false;
      function sendResponse(r) { if (done) return; done = true; resolve(r); }
      var rets = onMessage.dispatch(msg, sender, sendResponse);
      var keepOpen = false, sawPromise = false;
      rets.forEach(function (r) {
        if (r === true) keepOpen = true;
        if (r && typeof r.then === 'function') { sawPromise = true; r.then(sendResponse, function () { sendResponse(undefined); }); }
      });
      if (!keepOpen && !sawPromise) sendResponse(undefined);
    });
  }

  var runtime = {
    id: extId,
    lastError: undefined,
    getManifest: function () { return ctx.manifest || {}; },
    getURL: function (p) { return base + String(p || '').replace(/^\/+/, ''); },
    getPlatformInfo: function (cb) { return cb2promise(Promise.resolve({ os: 'android', arch: 'arm', nacl_arch: 'arm' }), cb); },
    setUninstallURL: function () {},
    reload: function () {},
    openOptionsPage: function (cb) { return cb2promise(Promise.resolve(), cb); },
    onMessage: onMessage,
    onInstalled: onInstalled,
    onStartup: onStartup,
    onSuspend: onSuspend,
    onUpdateAvailable: onUpdateAvailable,
    onConnect: onConnect,
    connect: function () {
      var p = { name: arguments[0] && arguments[0].name || '', onMessage: new Event(), onDisconnect: new Event() };
      p.postMessage = function () {};
      p.disconnect = function () {};
      return p;
    },
    sendMessage: function (message, cb) {
      // worker -> active tab (Chrome would also hit other extension contexts)
      var p = tabs.query({ active: true }).then(function (list) {
        var tab = (list && list[0]) || null;
        if (!tab) return undefined;
        return tabs.sendMessage(tab.id, message).catch(function () { return undefined; });
      });
      return cb2promise(p, cb);
    },
  };

  // ---------------------------------------------------------------- storage
  var globalStorageChanged = new Event();
  function fireChanged(changes, areaName) {
    var keys = Object.keys(changes || {});
    if (!keys.length) return;
    areas.forEach(function (a) { if (a.name === areaName) a.onChanged.dispatch(changes, areaName); });
    // chrome.storage.onChanged fires for every area, with the area name as 2nd arg.
    globalStorageChanged.dispatch(changes, areaName);
  }

  var areas = [];
  function makeArea(name) {
    var area = {
      name: name,
      onChanged: new Event(),
      QUOTA_BYTES: 5 * 1024 * 1024,
      setAccessLevel: function (o, cb) { return cb2promise(Promise.resolve(), cb); },
      get: function (keys, cb) {
        var p = Promise.resolve().then(function () {
          return parse(RRFWorker.call('storage.get', JSON.stringify({
            keys: keys === undefined ? null : keys, area: name,
          })), {});
        });
        return cb2promise(p, cb);
      },
      getBytesInUse: function (k, cb) {
        return cb2promise(Promise.resolve().then(function () {
          var all = parse(RRFWorker.call('storage.get', JSON.stringify({ keys: null, area: name })), {});
          return JSON.stringify(all).length;
        }), cb);
      },
      set: function (items, cb) {
        var p = Promise.resolve().then(function () {
          var before = parse(RRFWorker.call('storage.get', JSON.stringify({
            keys: Object.keys(items || {}), area: name,
          })), {});
          RRFWorker.call('storage.set', JSON.stringify({ items: JSON.stringify(items || {}), area: name }));
          var changes = {};
          Object.keys(items || {}).forEach(function (k) {
            changes[k] = { oldValue: before[k], newValue: items[k] };
          });
          fireChanged(changes, name);
        });
        return cb2promise(p, cb);
      },
      remove: function (keys, cb) {
        var p = Promise.resolve().then(function () {
          var gone = parse(RRFWorker.call('storage.get', JSON.stringify({
            keys: typeof keys === 'string' ? [keys] : keys, area: name,
          })), {});
          RRFWorker.call('storage.remove', JSON.stringify({ keys: JSON.stringify(keys), area: name }));
          var changes = {};
          Object.keys(gone || {}).forEach(function (k) { changes[k] = { oldValue: gone[k] }; });
          fireChanged(changes, name);
        });
        return cb2promise(p, cb);
      },
      clear: function (cb) {
        var p = Promise.resolve().then(function () {
          var all = parse(RRFWorker.call('storage.get', JSON.stringify({ keys: null, area: name })), {});
          RRFWorker.call('storage.clear', JSON.stringify({ area: name }));
          var changes = {};
          Object.keys(all || {}).forEach(function (k) { changes[k] = { oldValue: all[k] }; });
          fireChanged(changes, name);
        });
        return cb2promise(p, cb);
      },
    };
    areas.push(area);
    return area;
  }

  var localArea = makeArea('local');
  var syncArea = makeArea('sync');
  // session: memory-only on the Kotlin side, wiped with the process.
  var sessionArea = makeArea('session');
  sessionArea.QUOTA_BYTES = 10 * 1024 * 1024;

  // ------------------------------------------------------------------- tabs
  var onTabUpdated = new Event();
  var onTabActivated = new Event();
  var onTabRemoved = new Event();
  var onTabCreated = new Event();

  var tabs = {
    onUpdated: onTabUpdated,
    onActivated: onTabActivated,
    onRemoved: onTabRemoved,
    onCreated: onTabCreated,
    query: function (info, cb) { return cb2promise(req('tabs.query', { query: info || {} }).then(function (r) { return r || []; }), cb); },
    get: function (id, cb) {
      return cb2promise(req('tabs.query', { query: {} }).then(function (r) {
        var list = r || [];
        for (var i = 0; i < list.length; i++) if (list[i].id === id) return list[i];
        return null;
      }), cb);
    },
    getCurrent: function (cb) {
      return cb2promise(req('tabs.query', { query: { active: true } }).then(function (r) { return (r || [])[0] || null; }), cb);
    },
    sendMessage: function (tabId, message, cb) {
      if (typeof tabId === 'object' && tabId) { message = tabId.message; tabId = undefined; }
      return cb2promise(req('tabs.sendMessage', { tabId: tabId === undefined ? -1 : tabId, data: message }, 15000), cb);
    },
    create: function (props, cb) { return cb2promise(req('tabs.create', { url: (props && props.url) || 'about:blank' }), cb); },
    update: function (tabId, props, cb) {
      if (typeof tabId === 'object' && tabId) { cb = props; props = tabId; tabId = -1; }
      props = props || {};
      return cb2promise(req('tabs.update', {
        tabId: tabId === undefined ? -1 : tabId,
        url: props.url || '',
        active: !!props.active,
      }), cb);
    },
    reload: function (tabId, props, cb) {
      if (typeof tabId === 'function') { cb = tabId; tabId = -1; props = {}; }
      if (typeof tabId === 'object' && tabId) { cb = props; props = tabId; tabId = -1; }
      return cb2promise(req('tabs.reload', {
        tabId: tabId === undefined ? -1 : tabId,
        bypassCache: !!(props && props.bypassCache),
      }), cb);
    },
    remove: function (tabIds, cb) {
      var ids = Array.isArray(tabIds) ? tabIds : [tabIds];
      return cb2promise(req('tabs.remove', { tabIds: ids }), cb);
    },
    duplicate: function (tabId, cb) { return cb2promise(req('tabs.duplicate', { tabId: tabId }), cb); },
    captureVisibleTab: function () {},
  };

  // ------------------------------------------------------------------- ports
  // chrome.runtime.connect / onConnect — long-lived duplex channels.
  var portSeq = 0;
  var portMap = {};
  var runtimeOnConnect = new Event();

  function makeWorkerPort(id, name, sender) {
    var port = {
      name: name || '',
      sender: sender || {},
      onMessage: new Event(),
      onDisconnect: new Event(),
    };
    port.postMessage = function (message) {
      req('port.post', { portId: id, data: message === undefined ? null : message });
    };
    port.disconnect = function () {
      delete portMap[id];
      req('port.disconnect', { portId: id });
    };
    portMap[id] = port;
    return port;
  }

  window.__rrfWorkerPortConnect = function (portId, nameJson, senderJson) {
    var port = makeWorkerPort(portId, parse(nameJson, ''), parse(senderJson, {}));
    runtimeOnConnect.dispatch(port);
    return true;
  };

  window.__rrfWorkerPortMessage = function (portId, json) {
    var port = portMap[portId];
    if (!port) return;
    var msg = parse(json, null);
    port.onMessage.dispatch(msg, port);
  };

  window.__rrfWorkerPortDisconnect = function (portId) {
    var port = portMap[portId];
    if (!port) return;
    delete portMap[portId];
    port.onDisconnect.dispatch(port);
  };

  /** Worker-initiated connection (to its own popup/pages). Chrome returns a port synchronously. */
  function connectPort(info) {
    info = info || {};
    var id = 'wport' + (++portSeq);
    var port = makeWorkerPort(id, info.name || '', {});
    req('port.openWorker', { portId: id, name: port.name });
    return port;
  }

  // ------------------------------------------------------- declarativeNetRequest
  var dnrRuleTypes = {
    BLOCK: 'block', REDIRECT: 'redirect', ALLOW: 'allow',
    UPGRADE_SCHEME: 'upgradeScheme', MODIFY_HEADERS: 'modifyHeaders',
    ALLOW_ALL_REQUESTS: 'allowAllRequests',
  };
  var dnrResourceTypes = {
    MAIN_FRAME: 'main_frame', SUB_FRAME: 'sub_frame', STYLESHEET: 'stylesheet',
    SCRIPT: 'script', IMAGE: 'image', FONT: 'font', OBJECT: 'object',
    XMLHTTPREQUEST: 'xmlhttprequest', PING: 'ping', CSP_REPORT: 'csp_report',
    MEDIA: 'media', WEBSOCKET: 'websocket', WEBTRANSPORT: 'webtransport',
    WEBBUNDLE: 'webbundle', OTHER: 'other',
  };
  var declarativeNetRequest = {
    RuleActionType: dnrRuleTypes,
    ResourceType: dnrResourceTypes,
    RequestMethod: { CONNECT: 'connect', DELETE: 'delete', GET: 'get', HEAD: 'head', OPTIONS: 'options', PATCH: 'patch', POST: 'post', PUT: 'put' },
    MAX_NUMBER_OF_DYNAMIC_RULES: 5000,
    MAX_NUMBER_OF_SESSION_RULES: 5000,
    MAX_NUMBER_OF_DYNAMIC_AND_SESSION_RULES: 5000,
    MAX_NUMBER_OF_UNSAFE_DYNAMIC_RULES: 5000,
    MAX_NUMBER_OF_ENABLED_STATIC_RULESETS: 50,
    MAX_NUMBER_OF_REGEX_RULES: 1000,
    updateDynamicRules: function (opts, cb) {
      opts = opts || {};
      return cb2promise(req('declarativeNetRequest.updateDynamicRules', {
        addRules: opts.addRules || [],
        removeRuleIds: opts.removeRuleIds || [],
      }), cb);
    },
    updateSessionRules: function (opts, cb) {
      opts = opts || {};
      return cb2promise(req('declarativeNetRequest.updateSessionRules', {
        addRules: opts.addRules || [],
        removeRuleIds: opts.removeRuleIds || [],
      }), cb);
    },
    getDynamicRules: function (cb) {
      return cb2promise(req('declarativeNetRequest.getDynamicRules', {}).then(function (r) { return r || []; }), cb);
    },
    getSessionRules: function (cb) {
      return cb2promise(req('declarativeNetRequest.getSessionRules', {}).then(function (r) { return r || []; }), cb);
    },
    getEnabledRulesets: function (cb) { return cb2promise(Promise.resolve([]), cb); },
    updateEnabledRulesets: function (o, cb) { return cb2promise(Promise.resolve(), cb); },
    isRegexSupported: function (cond, cb) {
      var re = (cond && cond.regex) || '';
      var simple = /^[\w\-./:*^$\\]+$/.test(re);
      return cb2promise(Promise.resolve(
        simple ? { isSupported: true, reason: 'supported' }
               : { isSupported: false, reason: 'unsupportedRegex' }
      ), cb);
    },
    onRuleMatchedDebug: new Event(),
  };

  // -------------------------------------------------------------- webRequest
  // MV3 made blocking webRequest unavailable; these listeners are observational
  // (onBeforeRequest / onCompleted), which is what analytics/debug extensions use.
  var wrBeforeRequest = new Event();
  var wrCompleted = new Event();
  var wrError = new Event();
  var wrBeforeSend = new Event();
  var wrHeaders = new Event();
  var wrSubscribed = false;

  function subscribeRequests() {
    if (wrSubscribed) return;
    wrSubscribed = true;
    req('webRequest.subscribe', {});
  }

  function wrEvent(name, ev) {
    var add = ev.addListener;
    ev.addListener = function (fn, filter, extra) { subscribeRequests(); return add.call(ev, fn, filter, extra); };
    return ev;
  }

  var webRequest = {
    onBeforeRequest: wrEvent('onBeforeRequest', wrBeforeRequest),
    onCompleted: wrEvent('onCompleted', wrCompleted),
    onErrorOccurred: wrEvent('onErrorOccurred', wrError),
    onBeforeSendHeaders: wrEvent('onBeforeSendHeaders', wrBeforeSend),
    onHeadersReceived: wrEvent('onHeadersReceived', wrHeaders),
    MAX_HANDLER_BEHAVIOR_CHANGED_CALLS_PER_10_MINUTES: 20,
    handlerBehaviorChanged: function (cb) { return cb2promise(Promise.resolve(), cb); },
  };

  window.__rrfWorkerRequest = function (kind, json) {
    var details = parse(json, null);
    if (!details) return;
    if (kind === 'onBeforeRequest') wrBeforeRequest.dispatch(details);
    else if (kind === 'onCompleted') wrCompleted.dispatch(details);
    else if (kind === 'onErrorOccurred') wrError.dispatch(details);
  };

  // ----------------------------------------------------------- contextMenus
  var onContextMenuClicked = new Event();
  var menuSeq = 0;
  var contextMenus = {
    onClicked: onContextMenuClicked,
    ACTION_MENU_TOP_LEVEL_LIMIT: 6,
    create: function (props, cb) {
      props = props || {};
      var id = props.id !== undefined ? String(props.id) : ('rrf-' + (++menuSeq));
      var contexts = props.contexts
        ? (Array.isArray(props.contexts) ? props.contexts : [props.contexts])
        : ['page'];
      req('contextMenus.create', {
        id: id,
        title: props.title || '',
        contexts: contexts,
        parentId: props.parentId !== undefined ? String(props.parentId) : '',
        type: props.type || 'normal',
        enabled: props.enabled !== false,
        documentUrlPatterns: props.documentUrlPatterns || [],
      });
      return cb2promise(Promise.resolve(id), cb);
    },
    update: function (id, props, cb) {
      req('contextMenus.update', { id: String(id), changes: props || {} });
      return cb2promise(Promise.resolve(), cb);
    },
    remove: function (id, cb) { req('contextMenus.remove', { id: String(id) }); return cb2promise(Promise.resolve(), cb); },
    removeAll: function (cb) { req('contextMenus.removeAll', {}); return cb2promise(Promise.resolve(), cb); },
  };

  // ------------------------------------------------------------ webNavigation
  var navEvents = {
    onBeforeNavigate: new Event(),
    onCommitted: new Event(),
    onDOMContentLoaded: new Event(),
    onCompleted: new Event(),
    onErrorOccurred: new Event(),
    onHistoryStateUpdated: new Event(),
  };
  var webNavigation = {
    onBeforeNavigate: navEvents.onBeforeNavigate,
    onCommitted: navEvents.onCommitted,
    onDOMContentLoaded: navEvents.onDOMContentLoaded,
    onCompleted: navEvents.onCompleted,
    onErrorOccurred: navEvents.onErrorOccurred,
    onHistoryStateUpdated: navEvents.onHistoryStateUpdated,
    getFrame: function (details, cb) {
      return cb2promise(req('tabs.query', { query: {} }).then(function (list) {
        var t = (list || [])[0] || null;
        if (!t) return null;
        return { url: t.url, tabId: t.id, frameId: 0, parentFrameId: -1 };
      }), cb);
    },
    getAllFrames: function (details, cb) {
      return cb2promise(req('tabs.query', { query: {} }).then(function (list) {
        var t = (list || [])[0];
        return t ? [{ url: t.url, tabId: t.id, frameId: 0, parentFrameId: -1 }] : [];
      }), cb);
    },
  };

  // ----------------------------------------------------------------- alarms
  var onAlarm = new Event();
  var alarmState = {};
  var alarms = {
    onAlarm: onAlarm,
    create: function (name, info) {
      if (typeof name === 'object') { info = name; name = ''; }
      info = info || {};
      var delay = info.delayInMinutes !== undefined ? info.delayInMinutes
        : (info.when ? Math.max(0, (info.when - Date.now()) / 60000) : 0);
      var period = info.periodInMinutes || 0;
      alarmState[name] = { name: name, scheduledTime: Date.now() + delay * 60000, periodInMinutes: period };
      req('alarms.create', { name: name, delayInMinutes: delay, periodInMinutes: period });
    },
    clear: function (name, cb) {
      var had = !!alarmState[name];
      delete alarmState[name];
      req('alarms.clear', { name: name });
      return cb2promise(Promise.resolve(had), cb);
    },
    clearAll: function (cb) {
      Object.keys(alarmState).forEach(function (n) { req('alarms.clear', { name: n }); });
      alarmState = {};
      return cb2promise(Promise.resolve(true), cb);
    },
    get: function (name, cb) { return cb2promise(Promise.resolve(alarmState[name] || null), cb); },
    getAll: function (cb) { return cb2promise(Promise.resolve(Object.keys(alarmState).map(function (n) { return alarmState[n]; })), cb); },
  };

  // ----------------------------------------------------------------- action
  var onActionClicked = new Event();
  var badge = { text: '', title: '' };
  var action = {
    onClicked: onActionClicked,
    setBadgeText: function (o, cb) { badge.text = (o && o.text) || ''; req('action.setBadgeText', { text: badge.text }); return cb2promise(Promise.resolve(), cb); },
    getBadgeText: function (o, cb) { return cb2promise(Promise.resolve(badge.text), cb); },
    setTitle: function (o, cb) { badge.title = (o && o.title) || ''; req('action.setTitle', { text: badge.title }); return cb2promise(Promise.resolve(), cb); },
    setBadgeBackgroundColor: function (o, cb) { return cb2promise(Promise.resolve(), cb); },
    setIcon: function (o, cb) { return cb2promise(Promise.resolve(), cb); },
    disable: function () {}, enable: function () {},
  };

  // -------------------------------------------------------------- scripting
  var scripting = {
    executeScript: function (opts, cb) {
      var tabId = opts && opts.target && opts.target.tabId;
      var code = '';
      if (opts && typeof opts.func === 'function') {
        code = '(' + opts.func.toString() + ').apply(null, ' + JSON.stringify(opts.args || []) + ')';
      } else if (opts && opts.files && opts.files.length) {
        code = '';
      }
      if (!code) return cb2promise(Promise.resolve([]), cb);
      return cb2promise(req('scripting.executeScript', { tabId: tabId === undefined ? -1 : tabId, code: code }), cb);
    },
    insertCSS: function () {}, removeCSS: function () {},
  };

  // ------------------------------------------------------------- misc stubs
  var i18n = {
    getMessage: function (k, subs) { return ''; },
    getUILanguage: function () { return 'en-US'; },
  };

  var chrome = window.chrome || {};
  chrome.__rrfWorker = true;
  chrome.runtime = runtime;
  chrome.storage = { local: localArea, sync: syncArea, session: sessionArea, onChanged: globalStorageChanged };
  chrome.tabs = tabs;
  chrome.alarms = alarms;
  chrome.action = action;
  chrome.browserAction = action;
  chrome.scripting = scripting;
  chrome.i18n = i18n;
  chrome.permissions = { contains: function (p, cb) { return cb2promise(Promise.resolve(true), cb); }, request: function (p, cb) { return cb2promise(Promise.resolve(true), cb); } };
  chrome.declarativeNetRequest = { getEnabledRulesets: function (cb) { return cb2promise(Promise.resolve([]), cb); }, updateEnabledRulesets: function (o, cb) { return cb2promise(Promise.resolve(), cb); } };
  chrome.notifications = {
    create: function (idOrOpts, opts, cb) { req('log', { message: 'notifications.create (stub)' }); return cb2promise(Promise.resolve('n1'), typeof opts === 'function' ? opts : cb); },
    onClicked: new Event(), clear: function () {},
  };
  chrome.contextMenus = contextMenus;
  chrome.webNavigation = webNavigation;
  chrome.declarativeNetRequest = declarativeNetRequest;
  chrome.runtime.onConnect = runtimeOnConnect;
  chrome.runtime.connect = connectPort;
  chrome.webRequest = webRequest;
  window.chrome = chrome;
  window.browser = chrome;
  window.self.chrome = chrome;

  // Classic service workers import helpers with importScripts(); emulate it
  // with a same-origin sync read so unbundled extensions still boot.
  window.self.importScripts = window.self.importScripts || function () {
    for (var i = 0; i < arguments.length; i++) {
      try {
        var url = new URL(arguments[i], base).toString();
        var xhr = new XMLHttpRequest();
        xhr.open('GET', url, false);
        xhr.send(null);
        if (xhr.status === 200) (0, eval)(xhr.responseText);
      } catch (e) { console.error('[rrf-sw] importScripts failed', e); }
    }
  };

  // ----------------------------------------------------- Kotlin -> JS hooks
  window.__rrfWorkerResolve = function (id, json) {
    var fn = pending[id];
    if (!fn) return;
    delete pending[id];
    fn(parse(json, null));
  };

  window.__rrfWorkerDispatch = function (id, json) {
    var msg = parse(json, json);
    var sender = { id: extId, url: '', origin: '', tab: null };
    dispatchMessage(msg, sender).then(function (res) {
      var out = res === undefined ? null : res;
      try {
        RRFWorker.post(JSON.stringify({ kind: 'reply', id: id, result: JSON.stringify(out) }));
      } catch (e) {
        RRFWorker.post(JSON.stringify({ kind: 'reply', id: id, result: 'null' }));
      }
    });
  };

  window.__rrfWorkerAlarm = function (name) {
    var a = alarmState[name] || { name: name, scheduledTime: Date.now() };
    if (a.periodInMinutes) a.scheduledTime = Date.now();
    onAlarm.dispatch(a);
  };

  window.__rrfWorkerTabUpdated = function (json) {
    var t = parse(json, null);
    if (t) onTabUpdated.dispatch(t.id, { url: t.url, status: 'complete' }, t);
  };

  window.__rrfWorkerContextMenu = function (json) {
    var info = parse(json, null);
    if (!info) return;
    if (info.menuItemId === undefined && info.id !== undefined) info.menuItemId = info.id;
    onContextMenuClicked.dispatch(info, info.tab ? { id: extId, tab: info.tab, url: info.pageUrl } : { id: extId });
  };

  window.__rrfWorkerWebNav = function (kind, json) {
    var details = parse(json, null);
    if (!details) return;
    var ev = navEvents[kind];
    if (ev) ev.dispatch(details);
  };

  window.__rrfWorkerTabActivated = function (json) {
    var t = parse(json, null);
    if (t) onTabActivated.dispatch({ tabId: t.id });
  };

  /** Called by worker.html once the extension's script has been evaluated. */
  window.__rrfWorkerBoot = function () {
    if (ctx.event === 'installed') {
      onInstalled.dispatch({ reason: 'install', previousVersion: undefined });
    } else {
      onStartup.dispatch();
    }
    try {
      RRFWorker.post(JSON.stringify({ kind: 'log', message: 'booted (' + (ctx.event || 'startup') + ') sw=' + (ctx.serviceWorker || '?') }));
    } catch (e) {}
  };

  window.__rrfWorkerError = function (src) {
    try { RRFWorker.post(JSON.stringify({ kind: 'log', message: 'failed to load ' + src })); } catch (e) {}
  };
})();
