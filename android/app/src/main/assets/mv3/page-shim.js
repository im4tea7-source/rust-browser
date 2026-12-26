/*
 * RRF Browser — chrome.* shim for *page* contexts (content scripts + popups).
 *
 * Injected once per document, before any extension content script. Messaging is
 * promise/callback based: the JavascriptInterface call returns immediately with
 * an id, and Kotlin pushes the answer back through __rrfChromeResolve (reply to
 * our request) or __rrfChromeDispatch (a message coming the other way, from the
 * extension's MV3 service worker).
 */
(function () {
  'use strict';
  if (window.chrome && window.chrome.__ferris) return;

  window.chrome = window.chrome || {};
  window.chrome.__ferris = true;

  var pendingReq = {};
  var messageListeners = [];
  var connectListeners = [];

  function extId() { return window.__ferrisExtId || 'unknown'; }

  function bridge(method, payload) {
    try {
      if (!window.FerrisBridge) return '';
      payload = payload || {};
      payload.extId = extId();
      return window.FerrisBridge.call(method, JSON.stringify(payload)) || '';
    } catch (e) {
      return '';
    }
  }

  function parse(json, fallback) {
    if (!json) return fallback;
    try { return JSON.parse(json); } catch (e) { return fallback; }
  }

  function cb2promise(p, cb) {
    if (typeof cb === 'function') { p.then(function (v) { try { cb(v); } catch (e) {} }); return undefined; }
    return p;
  }

  function Event() { this._l = []; }
  Event.prototype.addListener = function (fn) { if (this._l.indexOf(fn) < 0) this._l.push(fn); };
  Event.prototype.removeListener = function (fn) { var i = this._l.indexOf(fn); if (i >= 0) this._l.splice(i, 1); };
  Event.prototype.hasListener = function (fn) { return this._l.indexOf(fn) >= 0; };
  Event.prototype.hasListeners = function () { return this._l.length > 0; };
  Event.prototype.dispatch = function () {
    var args = arguments, out = [];
    this._l.slice().forEach(function (fn) {
      try { out.push(fn.apply(null, args)); } catch (e) { console.error('[rrf]', e); }
    });
    return out;
  };

  // ------------------------------------------------------- kotlin -> page
  window.__rrfChromeResolve = function (id, json) {
    var fn = pendingReq[id];
    if (!fn) return;
    delete pendingReq[id];
    fn(parse(json, null));
  };

  window.__rrfChromeDispatch = function (id, json) {
    var msg = parse(json, json);
    var answered = false;
    function sendResponse(res) {
      if (answered) return;
      answered = true;
      bridge('tabs.reply', { reqId: id, data: res === undefined ? null : res });
    }
    var sender = { id: extId(), url: location.href, origin: location.origin, tab: { url: location.href, id: -1 } };
    var rets = messageEvent.dispatch(msg, sender, sendResponse);
    var keepOpen = false, sawPromise = false;
    rets.forEach(function (r) {
      if (r === true) keepOpen = true;
      if (r && typeof r.then === 'function') { sawPromise = true; r.then(sendResponse, function () { sendResponse(undefined); }); }
    });
    if (!keepOpen && !sawPromise) sendResponse(undefined);
  };

  var messageEvent = new Event();
  var connectEvent = new Event();

  // ---------------------------------------------------------------- ports
  // chrome.runtime.connect from a content script/popup: the port id comes back
  // synchronously from Kotlin, messages stream both ways until disconnect.
  var pagePorts = {};

  function makePagePort(portId, name, sender) {
    var port = {
      name: name || '',
      sender: sender || {},
      onMessage: new Event(),
      onDisconnect: new Event(),
    };
    port.postMessage = function (message) {
      bridge('port.post', { portId: portId, data: message === undefined ? null : message });
    };
    port.disconnect = function () {
      delete pagePorts[portId];
      bridge('port.disconnect', { portId: portId });
    };
    if (portId) pagePorts[portId] = port;
    return port;
  }

  window.__rrfPortMessage = function (portId, json) {
    var port = pagePorts[portId];
    if (!port) return;
    port.onMessage.dispatch(parse(json, null), port);
  };

  window.__rrfPortDisconnect = function (portId) {
    var port = pagePorts[portId];
    if (!port) return;
    delete pagePorts[portId];
    port.onDisconnect.dispatch(port);
  };

  /** Worker-initiated connect: Kotlin opens the channel, we surface onConnect. */
  window.__rrfPortConnect = function (portId, nameJson, senderJson) {
    var port = makePagePort(portId, parse(nameJson, ''), parse(senderJson, {}));
    connectEvent.dispatch(port);
    return true;
  };



  // ---------------------------------------------------------------- runtime
  var runtime = {
    lastError: undefined,
    getManifest: function () { return parse(bridge('runtime.getManifest', {}), {}); },
    getURL: function (p) { return 'ferris-extension://' + extId() + '/' + String(p || '').replace(/^\/+/, ''); },
    getPlatformInfo: function (cb) { return cb2promise(Promise.resolve({ os: 'android', arch: 'arm' }), cb); },
    sendMessage: function (message, cb) {
      var p = new Promise(function (resolve) {
        var id = 'p' + Math.random().toString(36).slice(2) + Date.now().toString(36);
        pendingReq[id] = resolve;
        bridge('runtime.sendMessage', { data: message, reqId: id });
        setTimeout(function () { if (pendingReq[id]) { delete pendingReq[id]; resolve(undefined); } }, 14000);
      });
      return cb2promise(p, cb);
    },
    onMessage: messageEvent,
    onConnect: connectEvent,
    onInstalled: new Event(),
    onStartup: new Event(),
    connect: function (extensionIdOrInfo, maybeInfo) {
      var info = (typeof extensionIdOrInfo === 'object' ? extensionIdOrInfo : maybeInfo) || {};
      var name = info.name || '';
      var portId = bridge('port.open', { name: name, url: location.href });
      return makePagePort(portId, name, {});
    },
    sendNativeMessage: function () {},
    reload: function () {},
  };

  // ---------------------------------------------------------------- storage
  var globalStorageChanged = new Event();
  function firePageChanged(changes, areaName) {
    if (!changes || !Object.keys(changes).length) return;
    areas.forEach(function (a) { if (a.name === areaName) a.onChanged.dispatch(changes, areaName); });
    globalStorageChanged.dispatch(changes, areaName);
  }

  var areas = [];
  function makeArea(name) {
    var area = {
      name: name,
      onChanged: new Event(),
      get: function (keys, cb) {
        var p = Promise.resolve().then(function () {
          return parse(bridge('storage.' + name + '.get', { keys: keys === undefined ? null : keys }), {});
        });
        return cb2promise(p, cb);
      },
      set: function (items, cb) {
        var p = Promise.resolve().then(function () {
          var before = parse(bridge('storage.' + name + '.get', { keys: Object.keys(items || {}) }), {});
          bridge('storage.' + name + '.set', { items: items || {} });
          var changes = {};
          Object.keys(items || {}).forEach(function (k) {
            changes[k] = { oldValue: before[k], newValue: items[k] };
          });
          firePageChanged(changes, name);
        });
        return cb2promise(p, cb);
      },
      remove: function (keys, cb) {
        var p = Promise.resolve().then(function () {
          var gone = parse(bridge('storage.' + name + '.get', {
            keys: typeof keys === 'string' ? [keys] : keys,
          }), {});
          bridge('storage.' + name + '.remove', { keys: keys });
          var changes = {};
          Object.keys(gone || {}).forEach(function (k) { changes[k] = { oldValue: gone[k] }; });
          firePageChanged(changes, name);
        });
        return cb2promise(p, cb);
      },
      clear: function (cb) {
        var p = Promise.resolve().then(function () {
          var all = parse(bridge('storage.' + name + '.get', { keys: null }), {});
          bridge('storage.' + name + '.clear', {});
          var changes = {};
          Object.keys(all || {}).forEach(function (k) { changes[k] = { oldValue: all[k] }; });
          firePageChanged(changes, name);
        });
        return cb2promise(p, cb);
      },
    };
    areas.push(area);
    return area;
  }

  var localArea = makeArea('local');
  var syncArea = makeArea('sync');
  var sessionArea = makeArea('session');

  // ------------------------------------------------------------------- tabs
  var tabs = {
    onUpdated: new Event(),
    onActivated: new Event(),
    onRemoved: new Event(),
    query: function (info, cb) {
      return cb2promise(Promise.resolve(parse(bridge('tabs.query', info || {}), [])), cb);
    },
    getCurrent: function (cb) {
      var list = parse(bridge('tabs.query', {}), []);
      var active = list.filter(function (t) { return t.active; })[0] || list[0] || null;
      return cb2promise(Promise.resolve(active), cb);
    },
    sendMessage: function (tabId, message, cb) {
      if (window.FerrisBridge && window.FerrisBridge.call) {
        return cb2promise(Promise.resolve(undefined), cb);
      }
      return cb2promise(Promise.resolve(undefined), cb);
    },
  };

  // ---------------------------------------------------------------- scripting
  var scripting = {
    executeScript: function (opts, cb) {
      return cb2promise(Promise.resolve([]), cb);
    },
    insertCSS: function (opts, cb) {
      try {
        var css = typeof opts.css === 'string' ? opts.css : '';
        if (css) {
          var s = document.createElement('style');
          s.textContent = css;
          (document.head || document.documentElement).appendChild(s);
        }
      } catch (e) {}
      return cb2promise(Promise.resolve(), cb);
    },
  };

  // chrome.runtime.id is read lazily: the shim is shared by every extension on
  // the page, and the injected wrapper sets window.__ferrisExtId per script.
  Object.defineProperty(runtime, 'id', { get: function () { return extId(); }, enumerable: true });

  var action = { onClicked: new Event(), setBadgeText: function () {}, setTitle: function () {} };

  window.chrome.runtime = runtime;
  window.chrome.storage = { local: localArea, sync: syncArea, session: sessionArea, onChanged: globalStorageChanged };
  window.chrome.tabs = tabs;
  window.chrome.scripting = scripting;
  window.chrome.action = action;
  window.chrome.browserAction = action;
  window.chrome.i18n = { getMessage: function () { return ''; }, getUILanguage: function () { return 'en-US'; } };
  window.chrome.permissions = { contains: function (p, cb) { return cb2promise(Promise.resolve(true), cb); } };
  window.browser = window.chrome;
})();
