// Page Analyzer — demonstrates chrome.storage + chrome.tabs in Ferris.
(function () {
  var data = {
    url: location.href,
    title: document.title,
    links: document.querySelectorAll("a").length,
    images: document.querySelectorAll("img").length,
    analyzedAt: new Date().toISOString()
  };
  chrome.storage.local.set({ lastAnalysis: data }, function () {
    console.log("[Page Analyzer]", data);
  });
  chrome.tabs.query({ active: true }, function (tabs) {
    console.log("[Page Analyzer] tabs:", tabs);
  });
})();
