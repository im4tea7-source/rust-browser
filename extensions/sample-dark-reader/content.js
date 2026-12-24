// Ferris Dark Reader content script — runs in the isolated world with chrome.* access.
(function () {
  chrome.storage.local.get(["darkEnabled"], function (items) {
    if (items.darkEnabled === false) return;
    document.documentElement.style.colorScheme = "dark";
    console.log("[Ferris Dark Reader] active on", location.href);
  });
})();
