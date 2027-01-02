// Runs before the page is drawn: the moving version only starts where motion is welcome and there is room for it.
// Everything else, no script included, is the same page laid out as ordinary sections (class "still").
(() => {
  // The sky outside is the one at your own hour. An address ending in #day, #night, #sunrise or #sunset asks for one.
  const h = new Date().getHours(), at = /^#(sunrise|day|sunset|night)$/.exec(location.hash), when = at ? at[1] : h < 5 || h >= 19 ? "night" : h < 9 ? "sunrise" : h < 16 ? "day" : "sunset", d = document.documentElement.dataset;
  d.hour = when; d.sky = d.now = when === "sunset" ? "sunrise" : when; // the sun is as low at both ends of the day
  document.querySelector('meta[name="theme-color"]').content = { sunrise: "#071a38", day: "#0d3a78", night: "#050a16" }[d.sky]; // --high in launch.css
  const c = document.documentElement.classList; let off = false;
  try { off = localStorage.getItem("early.motion") === "off"; } catch { /* storage is blocked: motion stays on */ }
  if (off || matchMedia("(prefers-reduced-motion: reduce)").matches || matchMedia("(max-height: 430px)").matches) return;
  c.replace("still", "loading");
  // If the page is too slow to load, it opens as it is instead of making anyone wait. Only
  // time spent looking at it counts: a tab opened in the background waits for you.
  let waited = 0; const watch = setInterval(() => {
    if (!c.contains("loading") || c.contains("opening")) { clearInterval(watch); return; }
    if (!document.hidden && ++waited > 40) { // ten seconds: the story, once it has loaded, opens with what it has
      if (d.story === "on" && waited < 80) document.dispatchEvent(new Event("early:now")); else c.replace("loading", "still");
    }
    else if (waited > 14) c.add("slow"); // the way past it shows
  }, 250);
})();
