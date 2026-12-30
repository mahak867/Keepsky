// Runs before the first paint. The app is black unless a saved choice says light, or to follow the device.
(function () {
  var t = null;
  try { t = localStorage.getItem("contrail.theme"); } catch (e) {}
  if (t !== "system") document.documentElement.dataset.theme = t === "light" ? "light" : "dark";
})();
