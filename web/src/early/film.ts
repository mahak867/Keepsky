// The launch film on the launch page: 13 seconds, tall for phones and wide for everything else. The page shows a still
// picture and fetches only the version it needs, once it is in view. It starts without sound, stops out of view, and
// waits for a press where less motion is asked for or data is being saved. If the film can't be had, the still stays.
const TALL = matchMedia("(max-width: 700px)");

export function film(box: HTMLElement, calm: boolean): void {
  const bar = box.querySelector<HTMLElement>(".film-bar")!, [play, sound] = [...bar.querySelectorAll("button")] as [HTMLButtonElement, HTMLButtonElement];
  const net = (navigator as { connection?: { saveData?: boolean; effectiveType?: string; type?: string } }).connection;
  const sparing = Boolean(net && (net.saveData || net.type === "cellular" || /2g|3g/.test(net.effectiveType ?? "")));
  let video: HTMLVideoElement | null = null, asked = !calm && !sparing, seen = false;
  const says = () => { const on = Boolean(video && !video.paused); play.textContent = on ? "Pause" : "Play"; play.setAttribute("aria-label", on ? "Pause the film" : "Play the film"); box.classList.toggle("on", on || Boolean(video?.currentTime)); sound.hidden = !video; };
  const drop = () => { const v = video; video = null; if (v) { v.pause(); v.removeAttribute("src"); v.load(); v.remove(); } says(); };
  const make = () => {
    const v = document.createElement("video"), shape = TALL.matches ? "tall" : "wide";
    v.muted = v.defaultMuted = true; v.loop = true; v.playsInline = true; v.preload = "auto"; v.disablePictureInPicture = true; v.setAttribute("aria-hidden", "true"); v.tabIndex = -1;
    v.src = `/early/film-${shape}.${v.canPlayType('video/mp4; codecs="avc1.640028"') ? "mp4" : "webm"}`;
    for (const e of ["play", "pause", "playing"]) v.addEventListener(e, () => { if (v === video) says(); });
    v.addEventListener("error", () => { if (v === video) { drop(); bar.hidden = true; } });
    sound.textContent = "Sound on"; sound.setAttribute("aria-pressed", "false"); video = v; box.append(v);
  };
  // A browser may refuse to start it by itself; the button is there for that.
  const go = () => { if (!video) make(); void video?.play().catch(() => says()); };
  play.addEventListener("click", () => { if (video && !video.paused) { asked = false; video.pause(); } else { asked = true; go(); } });
  sound.addEventListener("click", () => { if (!video) return; video.muted = !video.muted; sound.textContent = video.muted ? "Sound on" : "Sound off"; sound.setAttribute("aria-pressed", String(!video.muted)); });
  new IntersectionObserver(([e]) => { seen = e!.isIntersecting; if (bar.hidden) return; if (seen && asked) go(); else video?.pause(); }, { threshold: 0.45 }).observe(box);
  document.addEventListener("visibilitychange", () => { if (document.hidden) video?.pause(); else if (seen && asked && !bar.hidden) go(); });
  // Turned or resized past the line: the other version, if this one had been started.
  TALL.addEventListener("change", () => { const was = Boolean(video); drop(); if (was && seen && asked) go(); });
  bar.hidden = false; says();
}
