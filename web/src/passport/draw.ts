// Draws a year on one picture, 1080 by 1920 like a phone's screen: the year's own flights raised over the Earth the app
// shows, then what they add up to. Made on the device; nothing is sent anywhere. No names, dates or booking codes go on it.
import { geoOrthographic, geoPath } from "d3-geo";
import { greatCircle, subsolarPoint } from "../core/geo";
import { plural } from "../core/format";
import { code } from "../core/models";
import { fit, type Camera } from "../map/logic";
import type { Land } from "../map/paint";
import { whenSunOver } from "../map/still";
import { drawPin, drawTrails, seenFrom, trailPoints, type Paint } from "../map/trails";
import type { FlownRoute, YearRecap } from "./stats";

export const CARD = { w: 1080, h: 1920 } as const;
export type Look = "dark" | "light";
const LOOKS = {
  dark: { top: "#02040a", bottom: "#0a2f3d", floor: "#071d2a", sea: ["#12304f", "#071222"], land: "#2b4668", coast: "#6d93bb66", rim: "#6cbcff", ink: "#ffffff", soft: "#ffffffb8", line: "#ffffff2e" },
  light: { top: "#cfe1f0", bottom: "#fbf6f0", floor: "#ecf0f2", sea: ["#ffffff", "#b9d3e6"], land: "#fffdf8", coast: "#7f9db866", rim: "#ffffff", ink: "#0b1220", soft: "#3f4c5e", line: "#0b122026" },
} as const;
const CORD: Paint = { body: "#f0268f", edge: "#5c0a38", lit: "#ff7cc0", shine: "#fff4fa", glow: 1 };
const ROUND = `"Nunito Variable", ui-rounded, sans-serif`, PLAIN = `"Inter Variable", system-ui, sans-serif`;
/** The card's type has to be here before it is drawn: a canvas doesn't wait for it. */
export const cardFonts = (): Promise<unknown> => Promise.all([`900 200px ${ROUND}`, `800 60px ${ROUND}`, `600 30px ${PLAIN}`].map((f) => document.fonts?.load(f, "2026 km"))).catch(() => undefined);

/** The part of the card the Earth is drawn on. */
export const SCENE = { w: CARD.w, h: 1140 } as const;
const PALE = 780, LOW = 815;
/** How the card looks at the Earth: close enough to fill the width, turned to where they flew, and from a little to the
 *  south, so that the flights stand up from the ground. The sun is to the left, with evening on the right. */
export function cardView(routes: FlownRoute[]): { cam: Camera; cx: number; cy: number; secs: number } {
  const cam = fit(routes.flatMap((x) => greatCircle(x.from, x.to, 12)), { w: 780, h: 560 }), k = Math.min(1000, Math.max(500, cam.k * 0.96));
  const ends = routes.flatMap((x) => [x.from, x.to]), from = (tilt: number): Camera => ({ lat: Math.max(-58, cam.lat - tilt * (500 / k)), lon: cam.lon, k });
  const seen = (c: Camera) => { const turn = seenFrom(c); return ends.map((a) => turn(trailPoints(a, a, 1)[0]!)); };
  // No airport that shows from straight above may go behind the Earth for it.
  const flat = seen(from(0)), best = [14, 11, 8, 5, 2].map(from).find((c) => seen(c).every((p, i) => p[2] > 0.07 || flat[i]![2] <= 0.02)) ?? from(0);
  // And none may go down among the words: the Earth moves up a little then, and is a little smaller if it has to be.
  const ys = seen(best).filter((p) => p[2] > 0).map((p) => p[1]), tall = Math.max(...ys) - Math.min(...ys), fits = ys.length ? Math.min(k, (LOW - 70) / Math.max(0.01, tall)) : k;
  const cy = ys.length ? Math.min(600, LOW + Math.min(...ys) * fits) : 600;
  return { cam: { ...best, k: fits }, cx: SCENE.w / 2, cy, secs: whenSunOver(cam.lon - 58) };
}

export function drawYear(canvas: HTMLCanvasElement, r: YearRecap, routes: FlownRoute[], o: { look: Look; scale?: number; /** The satellite globe, drawn for `cardView`. */ earth?: CanvasImageSource | null; land: Land | null; icon?: CanvasImageSource | null; sample: boolean; brand: string; site: string }): void {
  const s = o.scale ?? 1, g = canvas.getContext("2d"), c = LOOKS[o.look], { w, h } = CARD, X = 76;
  if (!g) throw new Error("canvas");
  canvas.width = w * s; canvas.height = h * s;
  g.setTransform(s, 0, 0, s, 0, 0);
  const sky = g.createLinearGradient(0, 0, 0, h); sky.addColorStop(0, c.top); sky.addColorStop(1, c.bottom);
  g.fillStyle = sky; g.fillRect(0, 0, w, h);

  const v = cardView(routes), { cam, cx, cy } = v, k = cam.k;
  if (o.look === "dark") for (let i = 0; i < 170; i++) {
    // The same few stars on every card.
    const a = (Math.sin(i * 127.1) * 43758.5) % 1, b = (Math.sin(i * 311.7) * 24634.6) % 1, size = Math.abs((Math.sin(i * 74.7) * 9137.3) % 1);
    g.globalAlpha = 0.15 + size * 0.5; g.fillStyle = "#dfeaff"; g.beginPath(); g.arc(Math.abs(a) * w, Math.abs(b) * SCENE.h, 0.8 + size * size * 1.8, 0, 7); g.fill();
  }
  g.globalAlpha = 1;
  if (o.earth) g.drawImage(o.earth, 0, 0, SCENE.w, SCENE.h);
  else {
    // Until the satellite picture is here, or where it can't be drawn.
    const path = geoPath(geoOrthographic().rotate([-cam.lon, -cam.lat]).scale(k).translate([cx, cy]).clipAngle(90).clipExtent([[-60, -60], [w + 60, 1300]]), g);
    const air = g.createRadialGradient(cx, cy, k * 0.97, cx, cy, k * 1.14); air.addColorStop(0, `${c.rim}8c`); air.addColorStop(1, `${c.rim}00`);
    g.fillStyle = air; g.beginPath(); g.arc(cx, cy, k * 1.14, 0, 7); g.fill();
    const sea = g.createRadialGradient(cx - k * 0.35, cy - k * 0.4, k * 0.05, cx, cy, k); sea.addColorStop(0, c.sea[0]); sea.addColorStop(1, c.sea[1]);
    g.fillStyle = sea; g.beginPath(); g.arc(cx, cy, k, 0, 7); g.fill();
    if (o.land) { g.beginPath(); path(o.land.land); g.fillStyle = c.land; g.fill(); g.lineWidth = 1.2; g.strokeStyle = c.coast; g.stroke(); }
  }
  // Each route once, thicker the more often it was flown, and thinner where there are many.
  const base = routes.length > 40 ? 5 : routes.length > 18 ? 7 : 10, paint = { ...CORD, glow: o.look === "dark" ? 1 : 0 };
  drawTrails(g, v, routes.map((x) => ({ from: x.from, to: x.to, width: base + Math.min(3, x.count - 1) * 2 })), paint, subsolarPoint(v.secs));
  const spots = new Map<string, { at: FlownRoute["from"]; n: number }>();
  for (const x of routes) for (const a of [x.from, x.to]) { const id = code(a) || `${a.lat},${a.lon}`, had = spots.get(id); if (had) had.n += x.count; else spots.set(id, { at: a, n: x.count }); }
  const pins = [...spots.values()].flatMap((p) => { const name = code(p.at); const at = drawPin(g, v, p.at, base * 0.95, paint); return at ? [{ name, n: p.n, ...at }] : []; });
  names(g, pins, o.sample, routes.flatMap((x) => trailPoints(x.from, x.to, 24).map(seenFrom(cam)).map((p) => ({ x: cx + p[0] * k, y: cy - p[1] * k }))));

  // It fades into the words below.
  const fade = g.createLinearGradient(0, PALE, 0, o.look === "dark" ? SCENE.h : 965); for (let i = 0; i <= 8; i++) { const t = i / 8; fade.addColorStop(t, c.floor + Math.round(255 * t * t * (3 - 2 * t)).toString(16).padStart(2, "0")); }
  g.fillStyle = fade; g.fillRect(0, PALE, w, SCENE.h - PALE);
  const under = g.createLinearGradient(0, SCENE.h, 0, h); under.addColorStop(0, c.floor); under.addColorStop(1, c.bottom); g.fillStyle = under; g.fillRect(0, SCENE.h, w, h - SCENE.h);

  const text = (t: string, x: number, y: number, size: number, weight: number, face: string, colour: string, room = w - X - x, align: CanvasTextAlign = "left") => {
    g.textAlign = align; g.fillStyle = colour; g.font = `${weight} ${size}px ${face}`;
    // Long words in another language, or a large number, get smaller letters rather than being cut.
    const wide = g.measureText(t).width; if (wide > room) g.font = `${weight} ${Math.floor((size * room) / wide)}px ${face}`;
    g.fillText(t, x, y);
  };
  text(String(r.year), X - 8, 1118, 268, 900, ROUND, c.ink);
  text(`${plural(r.flights, "flight")}, my year in the air`, X, 1184, 44, 700, PLAIN, c.soft);
  const col = (w - X * 2) / 3;
  r.totals.forEach((x, i) => { const left = X + (i % 3) * col, y = 1316 + Math.floor(i / 3) * 134; text(x.value, left, y, 60, 800, ROUND, c.ink, col - 46); text(x.label, left, y + 38, 28, 600, PLAIN, c.soft, col - 24); });
  const rows = [...r.records, ...(r.fresh ? [{ label: "New this year", value: r.fresh }] : [])];
  g.strokeStyle = c.line; g.lineWidth = 2;
  rows.forEach((x, i) => { const y = 1590 + i * 62; g.beginPath(); g.moveTo(X, y - 42); g.lineTo(w - X, y - 42); g.stroke(); text(x.label, X, y, 28, 600, PLAIN, c.soft, 300); text(x.value, w - X, y, 30, 700, PLAIN, c.ink, w - X * 2 - 320, "right"); });
  const foot = 1866;
  if (o.icon) { g.save(); if (g.roundRect) { g.beginPath(); g.roundRect(X, foot - 36, 48, 48, 12); g.clip(); } g.drawImage(o.icon, X, foot - 36, 48, 48); g.restore(); }
  text(o.brand, X + 64, foot, 34, 800, ROUND, c.ink, 400); text(o.site, w - X, foot, 28, 600, PLAIN, c.soft, 500, "right");
  if (o.sample) {
    g.font = `800 34px ${PLAIN}`; const t = "SAMPLE TRIPS", box = g.measureText(t).width + 48;
    g.fillStyle = "#ffb547"; g.beginPath(); if (g.roundRect) g.roundRect(X, 72, box, 64, 32); else g.rect(X, 72, box, 64); g.fill(); text(t, X + 24, 116, 34, 800, PLAIN, "#241400", 900);
  }
}
interface Box { x: number; y: number; w: number; h: number }
/** The codes of the airports they used most, each on the side of its pin with the most room. */
function names(g: CanvasRenderingContext2D, pins: { name: string; n: number; x: number; y: number }[], sample: boolean, cords: { x: number; y: number }[]): void {
  const size = 30, taken: Box[] = pins.map((p) => ({ x: p.x - 12, y: p.y - 12, w: 24, h: 24 }));
  if (sample) taken.push({ x: 0, y: 0, w: 420, h: 160 });
  const meets = (a: Box, b: Box) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
  g.font = `800 ${size}px ${PLAIN}`; g.textAlign = "left"; g.lineJoin = "round";
  for (const p of pins.filter((x) => x.name).sort((a, b) => b.n - a.n).slice(0, 9)) {
    const wide = g.measureText(p.name).width, high = size * 0.76;
    const best = ([[1, 0], [-1, 0], [0, 1], [0, -1], [0.8, 1], [-0.8, 1], [0.8, -1], [-0.8, -1]] as const).flatMap(([a, b]) => {
      const box = { x: p.x - wide / 2 + a * (wide / 2 + 22), y: p.y - high / 2 + b * (high / 2 + 24), w: wide, h: high }, room = { x: box.x - 6, y: box.y - 6, w: box.w + 12, h: box.h + 12 };
      if (box.x < 30 || box.x + wide > CARD.w - 30 || box.y < 30 || box.y > PALE + 60 || taken.some((t) => meets(t, room))) return [];
      return [{ box, over: cords.filter((q) => meets({ x: q.x - 5, y: q.y - 5, w: 10, h: 10 }, room)).length }];
    }).sort((a, b) => a.over - b.over)[0];
    if (!best) continue;
    taken.push(best.box);
    g.lineWidth = 8; g.strokeStyle = "#020812b8"; g.strokeText(p.name, best.box.x, best.box.y + high); g.fillStyle = "#ffffff"; g.fillText(p.name, best.box.x, best.box.y + high);
  }
}
