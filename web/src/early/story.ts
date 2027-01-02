// The launch page's motion. The page scrolls natively (Lenis only smooths the wheel); GSAP turns the scroll into one
// progress number for the dark part, and three.js draws the phone. A computer that can't draw it fast enough gets a flat
// one (flatphone.ts) in the same story, with the same scenes and the same gentle hold. page.ts loads this only where motion is welcome.
import { gsap } from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";
import Lenis from "lenis";
import { createFlatPhone, type Stand } from "./flatphone";
import type { Phone, Sky } from "./phone";
import { SCREENS, type ScreenName } from "./screens";

declare global { interface Window { launch?: { lenis: Lenis; stops: () => number[]; frames: number[] } } }
type Target = number | HTMLElement;
type Pose = Partial<Stand["pose"]>;

const $ = <T extends HTMLElement = HTMLElement>(q: string, el: ParentNode = document) => el.querySelector<T>(q)!;
const $$ = <T extends HTMLElement = HTMLElement>(q: string, el: ParentNode = document) => [...el.querySelectorAll<T>(q)];
const root = document.documentElement;
const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));
/** The loader takes its time once a visit, not on every page view. */
const seen = () => { try { const s = sessionStorage.getItem("early.seen"); sessionStorage.setItem("early.seen", "1"); return Boolean(s); } catch { return false; } };

/** "flat" once this visit's computer has turned out too slow for the 3D phone; "3d" asks for it without timing it, as the tests do. */
const KEPT = "early.phone", kept = (key = KEPT) => { try { return sessionStorage.getItem(key); } catch { return null; } };
/** Whether there is a graphics card to try the 3D phone on. Without one it isn't even loaded. */
function hasCard(): boolean {
  const k = kept(); if (k === "flat" || (k !== "3d" && kept("keepsky.graphics") === "no")) return false;
  const gl = document.createElement("canvas").getContext("webgl2", { failIfMajorPerformanceCaveat: k !== "3d" }); if (!gl) return false;
  const info = gl.getExtension("WEBGL_debug_renderer_info"), name = String(gl.getParameter(info ? info.UNMASKED_RENDERER_WEBGL : gl.RENDERER)); gl.getExtension("WEBGL_lose_context")?.loseContext();
  return k === "3d" || !/swiftshader|llvmpipe|softpipe|software|basic render/i.test(name); // those are the processor pretending to be one
}
/** Whether that card keeps up: the phone is drawn a few times behind the shade. A good one takes a few milliseconds; at sixty
    or more the story would stutter and the sign-up would answer late, so the flat phone takes its place. */
function keepsUp(phone: Phone): boolean {
  if (kept() === "3d" || phone.time() < 60) return true;
  try { sessionStorage.setItem(KEPT, "flat"); } catch { /* timed again next time */ }
  return false;
}

export async function start(): Promise<void> {
  let done = 0, shown = 0, closed = false; const need = SCREENS.length + 2, shade = $("#shade"), pct = $("#load-pct"), began = performance.now(), least = seen() ? 500 : 1700;
  // From here a slow device or line costs the 3D phone, not the story: when ten seconds have gone (early/start.js) or
  // someone presses "Open the page now", it opens with the flat one and the pictures come in as they arrive.
  root.dataset.story = "on"; const now = new Promise<true>((go) => document.addEventListener("early:now", () => go(true), { once: true }));
  let tick = began;
  const count = setInterval(() => { const t = performance.now(), full = Math.min(100, (done / need) * 100); shown += (full - shown) * (1 - 0.86 ** ((t - tick) / 16)); tick = t; // by the clock: a tab in the background ticks rarely
    shade.style.transform = `translateY(${-shown * 0.94}%)`; pct.textContent = `${Math.round(shown)}%`; }, 16);
  const canvas = $<HTMLCanvasElement>("#phone"), card = hasCard(), three = card ? import("./phone") : undefined; three?.catch(() => undefined);
  let solid: Phone | undefined;
  const screens = Promise.all(SCREENS.map(async (f) => {
    const src = `${import.meta.env.BASE_URL}early/app-${f}.webp`, plain = async () => { const i = new Image(); i.src = src; await i.decode(); return i; };
    if (!card) { await plain(); done++; return undefined; }
    const pixels = await fetch(src).then((r) => (r.ok ? r.blob() : Promise.reject(new Error(`${f}: ${r.status}`)))).catch(plain); // where fetch isn't allowed, an ordinary picture may be
    const bitmap = await createImageBitmap(pixels, { imageOrientation: "flipY" }); done++; return [f, bitmap] as const;
  }));
  const view = Promise.race([$<HTMLImageElement>(`.air [data-sky="${root.dataset.sky}"] img`).decode().catch(() => undefined), wait(3000)]).then(() => { done++; }); // the view, before the shade is all the way up
  const ready = (async () => {
    const [maps] = await Promise.all([screens, view, document.fonts.ready]);
    if (three && !closed) try { const { createPhone } = await three; if (!closed) solid = createPhone(canvas, Object.fromEntries(maps.filter((m) => m !== undefined)) as Record<ScreenName, ImageBitmap>); } catch { /* the flat one, then */ }
    return false;
  })();
  try {
    const hurried = await Promise.race([ready, now, ...(card ? [] : [wait(4000)])]); closed = true; done = need;
    if (hurried !== true) await Promise.race([now, wait(Math.max(0, least - (performance.now() - began)))]);
    while (shown < 99.4) await wait(16);
  } finally { closed = true; clearInterval(count); }
  if (!root.classList.contains("loading")) return;
  // The opening is for someone who is looking.
  while (document.hidden) await wait(200);
  if (solid && !keepsUp(solid)) { solid.gl.forceContextLoss(); solid.gl.dispose(); solid = undefined; }
  if (!root.classList.contains("loading")) return;
  if (!solid) root.classList.add("simple");
  run(solid ?? createFlatPhone(canvas));
}

/** The hours of the page: which sky each of its five scenes has, from the one you arrive to. They turn between the scenes, while no words are up. */
const HOURS: Record<string, Sky[]> = { sunrise: ["sunrise", "day", "day", "sunrise", "night"], day: ["day", "day", "sunrise", "night", "night"], sunset: ["sunrise", "night", "night", "night", "sunrise"], night: ["night", "night", "night", "sunrise", "day"] };
const TURNS = [1.05, 3.3, 5.7, 7.95];
function sky(phone: Stand): (t: number) => void {
  const air = $("#air"), hours = HOURS[root.dataset.hour ?? ""] ?? HOURS.sunrise!, layers = Object.fromEntries($$("picture", air).map((p) => [p.dataset.sky, p])) as Record<Sky, HTMLElement>;
  let last = "", now = 0;
  const show = (t: number) => {
    now = t; let i = 0; while (i < 3 && t > TURNS[i]! + 0.5) i++;
    const from = hours[i]!, to = hours[i + 1]!, img = $<HTMLImageElement>("img", layers[to]), ready = img.complete && img.naturalWidth > 0, x = ready ? gsap.utils.clamp(0, 1, t - TURNS[i]! + 0.5) : 0, k = from === to ? 0 : x * x * (3 - 2 * x);
    air.style.transform = `scale(1.07) translateY(${(-t * 0.38).toFixed(3)}%)`;
    const key = `${from} ${to} ${k.toFixed(3)}`; if (key === last) return; last = key;
    for (const s in layers) { const l = layers[s as Sky]; l.style.opacity = s === from ? "1" : s === to ? String(k) : "0"; l.style.zIndex = s === to && from !== to ? "1" : "0"; }
    root.dataset.now = k > 0.5 ? to : from; phone.light(from, to, k); phone.draw();
  };
  for (const i of $$<HTMLImageElement>("img", air)) i.addEventListener("load", () => { last = ""; show(now); });
  show(0); return show;
}

/** The gentle hold, second half: once you've stopped, and only if a scene is already almost in place, it eases in. */
function settle(lenis: Lenis, stops: () => number[]): { forget(): void } {
  let by = "", touching = false, going = false, last = 0, was = scrollY, way = 1, moved = 0, began = 0;
  const now = () => performance.now(), input = (kind: string) => (e?: Event) => { if ((e as WheelEvent | undefined)?.ctrlKey) return; const t = now(); if (t - last > 400) began = t; by = kind; last = t; if (going) { going = false; if (kind !== "wheel") lenis.scrollTo(scrollY, { immediate: true, force: true }); } };
  addEventListener("wheel", input("wheel"), { passive: true }); addEventListener("touchstart", () => { touching = true; input("touch")(); }, { passive: true });
  for (const n of ["touchend", "touchcancel"]) addEventListener(n, () => { touching = false; last = now(); }, { passive: true });
  // Keys, the scroll bar, the menu and the markers go exactly where they were sent.
  addEventListener("keydown", input("")); addEventListener("pointerdown", (e) => { if (e.pointerType === "mouse") input("")(e); });
  gsap.ticker.add(() => {
    const y = scrollY, t = now();
    if (Math.abs(y - was) > 0.5) { way = Math.sign(y - was); was = y; moved = t; return; }
    if (by && !touching && moved < began && t - last > 1000) by = ""; // a tap that moved nothing doesn't count later
    if (going || touching || !by || (visualViewport?.scale ?? 1) > 1.05 || moved < began || t - last < 170 || t - moved < 130 || lenis.isScrolling || document.hidden || document.querySelector("dialog[open]")) return;
    const reach = innerHeight * (by === "touch" ? 0.1 : 0.2);
    by = ""; // once for each time you scroll
    const stop = stops().map((s) => s - y).filter((d) => Math.abs(d) <= (Math.sign(d) === way ? reach : reach * 0.5)).sort((a, b) => Math.abs(a) - Math.abs(b))[0];
    if (stop === undefined || Math.abs(stop) < 3) return;
    going = true; lenis.scrollTo(y + stop, { duration: 0.55 + (Math.abs(stop) / innerHeight) * 1.6, easing: (x) => 1 - (1 - x) ** 3, onComplete: () => { going = false; } });
  });
  return { forget() { by = ""; } };
}

function run(phone: Stand): void {
  gsap.registerPlugin(ScrollTrigger); gsap.ticker.lagSmoothing(0); root.classList.add("opening");
  // Sign-up opens in a window of its own; the page behind it stays where it is.
  const lenis = new Lenis({ lerp: 0.12, prevent: (n) => Boolean(n.closest("dialog")) }); lenis.on("scroll", ScrollTrigger.update); gsap.ticker.add((t) => lenis.raf(t * 1000));

  // The loader's line settles into its place in the opening.
  const from = $("#load-tag").getBoundingClientRect(), to = $("#tag").getBoundingClientRect(), hero = $("#hero"), heroButton = $<HTMLButtonElement>(".pill", hero);
  const top = scrollY < innerHeight * 0.3;
  gsap.set("#tag", { opacity: 0 });
  const near = { z: parseFloat(getComputedStyle($("#loader")).getPropertyValue("--fit")) || 1 }, turnSky = sky(phone); // the window comes closer until the sky is all there is
  gsap.timeline({ onComplete: () => { $("#loader").remove(); $("#air").classList.add("all"); (["day", "night", "sunrise"] as const).forEach((s, i) => setTimeout(() => phone.reflections(s), 700 * (i + 1))); } })
    .to(".loader .pct, .loader .word", { opacity: 0, duration: 0.4, ease: "power2.out" })
    .to(near, { z: () => Math.max(innerWidth / 220, innerHeight / 304) * 1.5, duration: 1.25, ease: "power3.in", onUpdate: () => { $("#wall").style.setProperty("--z", String(near.z)); $("#window").style.transform = `scale(${near.z})`; } }, 0.1)
    .to(".glare", { opacity: 0, duration: 0.5 }, 0.75).to("#window", { opacity: 0, duration: 0.35 }, 1)
    .to("#load-tag", top ? { x: to.left - from.left, y: to.top - from.top, yPercent: 0, duration: 1.1, ease: "expo.inOut" } : { opacity: 0, duration: 0.4 }, 0.15)
    .set("#tag", { opacity: 1 }).add(() => { root.classList.remove("loading", "opening", "slow"); });
  if (top) gsap.from(".hero .sub, .name .pill", { opacity: 0, y: 14, duration: 0.8, delay: 1.15, stagger: 0.08, clearProps: "transform" });
  gsap.from(".head", { opacity: 0, duration: 0.8, delay: 1.1 });

  // The dark story, in ten beats. Each pose has a wide and a phone version.
  const pose = phone.pose, wide = () => innerWidth > 700, P = <A>(a: A, b: A): A => (wide() ? a : b);
  const tl = gsap.timeline({ defaults: { ease: "power2.inOut" } });
  const at = (t: number, d: number, a: Pose, b: Pose) => tl.to(pose, { ...Object.fromEntries((Object.keys(a) as (keyof Pose)[]).map((k) => [k, () => P(a, b)[k]])), duration: d }, t);
  const base = () => { Object.assign(pose, P({ x: 1.04, y: -0.04, s: 1.52, rx: 0.06, ry: -0.44, rz: 0.05 }, { x: 0.04, y: -0.03, s: 0.94, rx: 0.05, ry: -0.36, rz: 0.04 }), { lift: 0 }); }; base();
  if (top) gsap.from(phone.enter, { y: -0.5, ry: -0.7, o: 0, duration: 1.7, delay: 1, ease: "expo.out", onUpdate: phone.draw });
  tl.to(hero, { opacity: 0, duration: 0.55, ease: "none" }, 0.35);
  at(0.5, 1.1, { x: 0.86, y: 0.12, s: 1.5, rx: 0.02, ry: 0.3, rz: -0.03 }, { x: 0, y: 0.33, s: 1.06, rx: 0.02, ry: 0.26, rz: -0.02 });
  tl.to(pose, { lift: 1, duration: 0.7 }, 1.75).to(pose, { lift: 0, duration: 0.5 }, 3.0);
  at(3.1, 1.1, { x: 0.94, y: -0.03, s: 1.6, rx: -0.02, ry: -0.27, rz: 0.03 }, { x: 0, y: 0.32, s: 1.12, rx: 0, ry: -0.24, rz: 0.02 });
  tl.to(pose, { lift: 1, duration: 0.45 }, 3.85).to(pose, { lift: 0, duration: 0.3 }, 4.5).to(pose, { lift: 1, duration: 0.45 }, 4.95).to(pose, { lift: 0, duration: 0.3 }, 5.5);
  at(5.5, 1.1, { x: 0.28, y: 0.33, s: 1.34, rx: 0.03, ry: 0.24, rz: -0.03 }, { x: 0, y: 0.36, s: 1.04, rx: 0.02, ry: 0.22, rz: -0.02 });
  tl.to(pose, { lift: 1, duration: 0.7 }, 6.4).to(pose, { lift: 0, duration: 0.5 }, 7.6);
  at(7.8, 1.2, { x: 0, y: -0.05, s: 1.6, rx: 0, ry: 0, rz: 0 }, { x: 0, y: 0.02, s: 1.16, rx: 0, ry: 0, rz: 0 });
  tl.to({}, { duration: 0.01 }, 9.99);

  const steps = $$(".step"), pills = $$("#pills li"), marks = $$("#marks button"), aside = $("#aside"), BEAT: [number, number][] = [[1.15, 3.2], [3.45, 5.55], [5.8, 7.9]];
  // Screens change on their own clock, so a stop halfway never leaves two on top of each other.
  const screenAt = (t: number): ScreenName => (t < 3.3 ? "flights" : t < 4.8 ? "window" : t < 5.8 ? "side" : t < 7.95 ? "passport" : "year");
  const turn = (next: ScreenName) => { const v = phone.view; if (v.to === next) return; v.from = v.to; v.to = next; v.t = 0; gsap.to(v, { t: 1, duration: 0.45, ease: "power1.inOut", overwrite: true, onUpdate: phone.draw }); };
  let state = -2;
  const beat = (t: number) => {
    const n = t < 1.05 ? -1 : t < 3.3 ? 0 : t < 5.7 ? 1 : t < 7.95 ? 2 : 3;
    if (n >= 0 && n < 3) pills[n]!.style.setProperty("--f", gsap.utils.clamp(0, 1, (t - BEAT[n]![0]) / (BEAT[n]![1] - BEAT[n]![0])).toFixed(3));
    turn(screenAt(t));
    const back = n === 2 && t > 6.7; aside.classList.toggle("in", back); steps[2]!.classList.toggle("gone", back);
    if (n === state) return;
    state = n; steps.forEach((s, i) => { s.classList.toggle("in", i === n); $("h2", s).classList.toggle("in", i === n); }); pills.forEach((s, i) => s.classList.toggle("on", i === n)); $("#pills").classList.toggle("on", n >= 0 && n < 3);
    marks.forEach((m, i) => { m.classList.toggle("on", i === n + 1); if (i === n + 1) m.setAttribute("aria-current", "true"); else m.removeAttribute("aria-current"); }); hero.style.pointerEvents = n < 0 ? "" : "none"; heroButton.inert = n >= 0;
  };
  // The gentle hold, first half: around each scene's best moment the story runs slower than the scroll, so the scene
  // rests under your finger and then lets go. Nothing is stopped: every bit of scrolling still moves something.
  const REST = [0, 2.35, 4.35, 6.95, 10], KNOTS: [number, number][] = [[0, 0], [0.45, 0.12], [1.95, 2.1], [2.95, 2.6], [3.95, 4.1], [4.95, 4.6], [6.45, 6.7], [7.45, 7.2], [9.3, 9.85], [10, 10]];
  const through = (v: number) => { let i = 1; while (i < KNOTS.length - 1 && v > KNOTS[i]![0]) i++; const a = KNOTS[i - 1]!, b = KNOTS[i]!; return a[1] + ((v - a[0]) / (b[0] - a[0])) * (b[1] - a[1]); };
  const story = (u: number) => u + (through(u) - u) * (wide() ? 1 : 0.6);
  let aim = -1, was = wide();
  const tell = (p: number) => { const t = story(p * 10); beat(t); if (Math.abs(t - aim) > 1e-4) { aim = t; gsap.to(tl, { progress: t / 10, duration: 0.5, ease: "power3", overwrite: true }); } };
  tl.pause();
  ScrollTrigger.create({ trigger: "#dark", start: "top top", end: "bottom bottom", onUpdate: (s) => tell(s.progress), onRefresh: (s) => { if (was !== wide()) { was = wide(); gsap.killTweensOf(tl); tl.progress(0); base(); tl.invalidate(); aim = -1; } tell(s.progress); } });
  tl.eventCallback("onUpdate", () => { turnSky(tl.time()); phone.draw(); });
  const span = () => $("#dark").offsetHeight - innerHeight, seat = (t: number) => { let lo = 0, hi = 10; for (let i = 0; i < 24; i++) { const m = (lo + hi) / 2; if (story(m) < t) lo = m; else hi = m; } return hi; };
  const stopAt = (n: number) => Math.round((span() * (n === 0 ? 0 : n === 4 ? 10 : seat(REST[n]!))) / 10), stops = () => [0, stopAt(1), stopAt(2), stopAt(3), Math.round($("#end").getBoundingClientRect().top + scrollY)];
  const hold = settle(lenis, stops), jump = (where: Target, o: Parameters<Lenis["scrollTo"]>[1]) => { hold.forget(); lenis.scrollTo(where, o); };
  marks.forEach((m, i) => m.addEventListener("click", () => jump(stopAt(i), { duration: 1.1 })));
  const place = (id: string): Target => (id === "#steps" ? stopAt(1) : id === "#top" ? 0 : $(id)), go = (id: string, o: { duration?: number; immediate?: boolean }) => jump(place(id), { ...o, onComplete: () => { const t = $(id); t.tabIndex = -1; t.focus({ preventScroll: true }); } });
  for (const a of $$<HTMLAnchorElement>('a[href^="#"]')) a.addEventListener("click", (e) => { e.preventDefault(); go(a.getAttribute("href")!, { duration: 1.4 }); });
  if (/^#(steps|film|inside|everything|coming-soon|fund|questions|your-email)$/.test(location.hash)) requestAnimationFrame(() => go(location.hash, { immediate: true }));

  // Measured in screens: a percentage here would be of the whole dark part, and the band would half show far below.
  gsap.from("#band", { y: 90, autoAlpha: 0, ease: "power2.out", scrollTrigger: { trigger: "#dark", start: () => `bottom-=${innerHeight * 0.75} bottom`, end: "bottom bottom", scrub: 0.4 } });
  ScrollTrigger.create({ trigger: "#dark", start: () => `bottom-=${innerHeight * 0.22} bottom`, onEnter: () => { $(".band p").classList.add("in"); }, onLeaveBack: () => { $(".band p").classList.remove("in"); } });
  // Only a slight turn towards the pointer, and only where there is one.
  if (matchMedia("(hover: hover)").matches) { const tx = gsap.quickTo(phone.lean, "x", { duration: 0.9, ease: "power3", onUpdate: phone.draw }), ty = gsap.quickTo(phone.lean, "y", { duration: 0.9, ease: "power3" }); addEventListener("pointermove", (e) => { if (scrollY < $("#dark").offsetHeight) { tx((e.clientX / innerWidth - 0.5) * 0.09); ty((e.clientY / innerHeight - 0.5) * 0.06); } }); }

  ScrollTrigger.create({ trigger: "#light", start: "top 70%", onEnter: () => { $("#marks").classList.add("off"); }, onLeaveBack: () => { $("#marks").classList.remove("off"); } });
  for (const r of $$(".rule")) ScrollTrigger.create({ trigger: r, start: "top 85%", once: true, onEnter: () => { r.animate([{ transform: "scaleX(0)" }, { transform: "none" }], { duration: 1400, easing: "cubic-bezier(.2,.7,.1,1)", pseudoElement: "::before" }); } });
  for (const e of $$("[data-split], [data-lines]")) if (!e.closest(".stage, .band")) ScrollTrigger.create({ trigger: e, start: "top 86%", once: true, onEnter: () => { e.classList.add("in"); } });
  gsap.fromTo("#lift", { y: 190 }, { y: -70, ease: "none", scrollTrigger: { trigger: ".panel", start: "top bottom", end: "bottom top", scrub: 0.5 } });
  for (const e of $$("[data-count]")) { const n = { v: 0 }, end = Number(e.dataset.count); gsap.to(n, { v: end, duration: end > 10 ? 1.6 : 0.8, ease: "power3.out", onStart: () => { e.textContent = "0"; }, onUpdate: () => { e.textContent = Math.round(n.v).toLocaleString("en"); }, scrollTrigger: { trigger: e, start: "top 90%", once: true } }); }
  gsap.fromTo(".sky img", { y: 0 }, { y: -60, ease: "none", scrollTrigger: { trigger: ".hold", start: "top bottom", end: "bottom bottom", scrub: 0.5 } });
  // The closing words and the header's note make room for the footer.
  gsap.to(".closing", { opacity: 0, ease: "none", scrollTrigger: { trigger: "footer", start: "top 85%", end: "bottom bottom+=60", scrub: true } });
  ScrollTrigger.create({ trigger: "footer", start: "top 80%", onEnter: () => { $("#head").classList.add("late"); }, onLeaveBack: () => { $("#head").classList.remove("late"); } });
  addEventListener("resize", () => { phone.size(); phone.draw(); });
  // An opened question or a shorter list moves everything below it.
  let height = 0; new ResizeObserver(() => { const h = $("#light").offsetHeight; if (h !== height) { height = h; ScrollTrigger.refresh(); } }).observe($("#light"));

  const frames: number[] = []; let before = 0; gsap.ticker.add((t) => { frames.push((t - before) * 1000); before = t; if (frames.length > 2400) frames.shift(); });
  phone.draw(); window.launch = { lenis, stops, frames };
}
