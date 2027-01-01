// The launch film on the launch page: 17 seconds at 60 frames a second, tall for phones and wide for everything else. The page shows a still
// picture and fetches only the version it needs, once it is in view. It has no sound, stops out of view, and
// waits for a press where less motion is asked for or data is being saved. If the film can't be had, the still stays.
const TALL = matchMedia("(max-width: 700px)");

export function film(box: HTMLElement, calm: boolean): void {
  const bar = box.parentElement!.querySelector<HTMLElement>(".film-bar")!, play = bar.querySelector("button")!;
  const net = (navigator as { connection?: { saveData?: boolean; effectiveType?: string; type?: string } }).connection;
  const sparing = Boolean(net && (net.saveData || net.type === "cellular" || /2g|3g/.test(net.effectiveType ?? "")));
  let video: HTMLVideoElement | null = null, asked = !calm && !sparing, seen = false;
  const says = () => { const on = Boolean(video && !video.paused); play.textContent = on ? "Pause" : "Play"; play.setAttribute("aria-label", on ? "Pause the film" : "Play the film"); box.classList.toggle("on", on || Boolean(video?.currentTime)); };
  const drop = () => { const v = video; video = null; if (v) { v.pause(); v.removeAttribute("src"); v.load(); v.remove(); } says(); };
  const make = () => {
    const v = document.createElement("video"), shape = TALL.matches ? "tall" : "wide";
    v.muted = v.defaultMuted = true; v.loop = true; v.playsInline = true; v.preload = "auto"; v.disablePictureInPicture = true; v.setAttribute("aria-hidden", "true"); v.tabIndex = -1;
    v.src = `/early/film-${shape}.${v.canPlayType('video/mp4; codecs="avc1.64002a"') ? "mp4" : "webm"}`;
    for (const e of ["play", "pause", "playing"]) v.addEventListener(e, () => { if (v === video) says(); });
    v.addEventListener("error", () => { if (v === video) { drop(); bar.hidden = true; } });
    video = v; box.append(v);
  };
  // A browser may refuse to start it by itself; the button is there for that.
  const go = () => { if (!video) make(); void video?.play().catch(() => says()); };
  // The button sits under the film, off the page's own buttons that show in it; a press on the film does the same.
  // The button goes by what it shows, so a press on Pause always pauses, even where the player's own state lags behind it.
  const press = () => { if (bar.hidden) return; if (video && (!video.paused || play.getAttribute("aria-label") === "Pause the film")) { asked = false; video.pause(); says(); } else { asked = true; go(); } };
  play.addEventListener("click", press); box.addEventListener("click", press);
  new IntersectionObserver(([e]) => { seen = e!.isIntersecting; if (bar.hidden) return; if (seen && asked) go(); else video?.pause(); }, { threshold: 0.45 }).observe(box);
  document.addEventListener("visibilitychange", () => { if (document.hidden) video?.pause(); else if (seen && asked && !bar.hidden) go(); });
  // Turned or resized past the line: the other version, if this one had been started.
  TALL.addEventListener("change", () => { const was = Boolean(video); drop(); if (was && seen && asked) go(); });
  bar.hidden = false; says();
}
