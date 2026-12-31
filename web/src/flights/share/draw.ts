// Draws one flight as a picture to send, 1080 by 1350: its line raised over the Earth the app shows, in the light there is
// when it takes off (or now, if it is flying), and under it where, when and how it is going. Made on the device.
import { geoOrthographic, geoPath } from "d3-geo";
import { greatCircle, interpolate, subsolarPoint, sunAltitude } from "../../core/geo";
import { fit, type Camera } from "../../map/logic";
import type { Land } from "../../map/paint";
import { drawPin, drawTrails, seenFrom, trailPoints, type Paint, type View } from "../../map/trails";
import { knownSize, OUTLINE } from "../../sky/logic";
import type { CardFacts } from "./facts";

export const PICTURE = { w: 1080, h: 1350 } as const;
/** The part of it the Earth is drawn on. The words begin at `WORDS`, and the Earth has faded away before they need quiet. */
export const EARTH = { w: PICTURE.w, h: 1010 } as const;
const WORDS = 770, X = 72, TOP = 214, LOW = 646;
const FLOOR = "#04101a", INK = "#ffffff", SOFT = "#b9c9d8", RULE = "#ffffff26", TONE = { good: "#6fe3b0", warn: "#ffc15a", bad: "#ff8f85" } as const;
const CORD: Paint = { body: "#f0268f", edge: "#5c0a38", lit: "#ff7cc0", shine: "#fff4fa", glow: 1 };
const ROUND = `"Nunito Variable", ui-rounded, sans-serif`, PLAIN = `"Inter Variable", system-ui, sans-serif`;
export const pictureFonts = (): Promise<unknown> => Promise.all([`900 180px ${ROUND}`, `800 60px ${ROUND}`, `600 30px ${PLAIN}`].map((f) => document.fonts?.load(f, "LHR 3:40"))).catch(() => undefined);

/** How the picture looks at the Earth: the flight across most of its width, seen from a little to the south so that the
 *  line stands up, and moved so that both ends are clear of the words. */
export function pictureView(f: Pick<CardFacts, "from" | "to" | "light">): View & { secs: number } {
  const a = f.from.at, b = f.to.at, cam = fit(greatCircle(a, b, 16), { w: 800, h: 430 }), k = Math.min(3000, Math.max(520, cam.k * 0.96));
  const from = (tilt: number): Camera => ({ lat: Math.max(-62, cam.lat - tilt * (520 / k)), lon: cam.lon, k });
  const ends = (c: Camera) => [a, b].map((p) => seenFrom(c)(trailPoints(p, p, 1)[0]!));
  const flat = ends(from(0)), best = [16, 12, 8, 4].map(from).find((c) => ends(c).every((p, i) => p[2] > 0.1 || flat[i]![2] <= 0.1)) ?? from(0);
  // The whole line, its rise included.
  const ys = trailPoints(a, b, 24).map(seenFrom(best)).filter((p) => p[2] > -0.1).map((p) => p[1]), high = Math.max(...ys), low = Math.min(...ys), fits = Math.min(k, (LOW - TOP) / Math.max(0.01, high - low));
  return { cam: { ...best, k: fits }, cx: PICTURE.w / 2, cy: (TOP + LOW) / 2 + ((high + low) / 2) * fits, secs: f.light };
}
type G = CanvasRenderingContext2D;
type Rest<T extends unknown[]> = T extends [unknown, ...infer R] ? R : never;
/** The flight's own kind of plane, on its line and pointing along it, clear of both airports. */
function plane(g: G, v: View, f: CardFacts): void {
  const line = trailPoints(f.from.at, f.to.at, 200).map(seenFrom(v.cam)), i = Math.round(Math.min(0.84, Math.max(0.16, f.along)) * 200), at = line[i]!, a = line[i - 3]!, b = line[i + 3]!, k = v.cam.k;
  if (at[2] < 0.02 && Math.hypot(at[0], at[1]) < 1) return;
  const x = v.cx + at[0] * k, y = v.cy - at[1] * k, shape = new Path2D(OUTLINE[knownSize(f.type ?? null) ?? "narrow"]), size = 50;
  const put = (dx: number, dy: number, s: number, paint: () => void) => { g.save(); g.translate(x + dx, y + dy); g.rotate(Math.atan2(b[0] - a[0], b[1] - a[1])); g.scale(s, s); paint(); g.restore(); };
  g.save(); g.lineJoin = "round";
  for (const [d, alpha] of [[16, 0.12], [11, 0.2], [7, 0.28]] as const) put(d * 0.7, d, size * 1.03, () => { g.globalAlpha = alpha; g.fillStyle = "#000610"; g.fill(shape); });
  put(0, 0, size, () => { g.lineWidth = 0.2; g.strokeStyle = CORD.edge; g.stroke(shape); const body = g.createLinearGradient(-1, -1, 1, 1); body.addColorStop(0, "#ffffff"); body.addColorStop(1, "#dbe6f2"); g.fillStyle = body; g.fill(shape); });
  g.restore();
}
/** An airport's code beside its pin, on the side away from the line. */
function label(g: G, name: string, at: { x: number; y: number }, other: { x: number; y: number }): void {
  const size = 34, up = at.y <= other.y && Math.abs(at.y - other.y) > Math.abs(at.x - other.x) * 0.6;
  g.font = `800 ${size}px ${PLAIN}`; g.textAlign = "center"; g.lineJoin = "round";
  const half = g.measureText(name).width / 2, x = Math.min(PICTURE.w - 24 - half, Math.max(24 + half, at.x)), y = up ? at.y - 30 : at.y + 30 + size * 0.74;
  g.lineWidth = 9; g.strokeStyle = "#020812b8"; g.strokeText(name, x, y); g.fillStyle = INK; g.fillText(name, x, y);
}

export interface Parts { /** The satellite globe, drawn for `pictureView`. */ earth?: CanvasImageSource | null; land?: Land | null; icon?: CanvasImageSource | null; brand: string; site: string }
/** The Earth with the flight's line, pins and plane over it, and no words but the airports' codes. */
function scene(g: G, f: CardFacts, o: Pick<Parts, "earth" | "land">): void {
  const { w, h } = PICTURE, v = pictureView(f), { cam, cx, cy } = v, k = cam.k;
  g.fillStyle = "#02040a"; g.fillRect(0, 0, w, h);
  for (let i = 0; i < 130; i++) {
    // The same few stars on every picture.
    const a = Math.abs((Math.sin(i * 127.1) * 43758.5) % 1), b = Math.abs((Math.sin(i * 311.7) * 24634.6) % 1), big = Math.abs((Math.sin(i * 74.7) * 9137.3) % 1);
    g.globalAlpha = 0.15 + big * 0.5; g.fillStyle = "#dfeaff"; g.beginPath(); g.arc(a * w, b * EARTH.h, 0.8 + big * big * 1.8, 0, 7); g.fill();
  }
  g.globalAlpha = 1;
  if (o.earth) g.drawImage(o.earth, 0, 0, EARTH.w, EARTH.h);
  else {
    // Until the satellite picture is here, or where it can't be drawn.
    const path = geoPath(geoOrthographic().rotate([-cam.lon, -cam.lat]).scale(k).translate([cx, cy]).clipAngle(90).clipExtent([[-60, -60], [w + 60, h]]), g);
    const air = g.createRadialGradient(cx, cy, k * 0.97, cx, cy, k * 1.14); air.addColorStop(0, "#6cbcff8c"); air.addColorStop(1, "#6cbcff00");
    g.fillStyle = air; g.beginPath(); g.arc(cx, cy, k * 1.14, 0, 7); g.fill();
    const sea = g.createRadialGradient(cx - k * 0.35, cy - k * 0.4, k * 0.05, cx, cy, k); sea.addColorStop(0, "#12304f"); sea.addColorStop(1, "#071222");
    g.fillStyle = sea; g.beginPath(); g.arc(cx, cy, k, 0, 7); g.fill();
    if (o.land) { g.beginPath(); path(o.land.land); g.fillStyle = "#2b4668"; g.fill(); g.lineWidth = 1.2; g.strokeStyle = "#6d93bb66"; g.stroke(); }
  }
  const paint = f.cancelled ? { body: "#8d9aa8", edge: "#2a333d", lit: "#c3ccd6", shine: "#ffffff", glow: 0 } : CORD;
  // With the sun low its shadow would lie half a continent away.
  drawTrails(g, v, [{ from: f.from.at, to: f.to.at, width: 13 }], paint, sunAltitude(interpolate(f.from.at, f.to.at, 0.5), v.secs) > 28 ? subsolarPoint(v.secs) : null);
  const pins = [f.from, f.to].map((e) => drawPin(g, v, e.at, 12, paint));
  if (!f.cancelled) plane(g, v, f);
  [f.from, f.to].forEach((e, i) => { const at = pins[i]; if (at && e.code) label(g, e.code, at, pins[1 - i] ?? { x: cx, y: cy }); });
}
/** Words in one size, made smaller when they would not fit: long ones, or another language's, are never cut. */
function write(g: G, t: string, x: number, y: number, size: number, weight: number, face: string, colour: string, room: number, align: CanvasTextAlign = "left"): number {
  g.textAlign = align; g.fillStyle = colour; g.font = `${weight} ${size}px ${face}`;
  let wide = g.measureText(t).width; if (wide > room) { g.font = `${weight} ${Math.floor((size * room) / wide)}px ${face}`; wide = g.measureText(t).width; }
  g.fillText(t, x, y); return wide;
}
export function drawPicture(canvas: HTMLCanvasElement, f: CardFacts, o: Parts & { scale?: number }): void {
  const g = canvas.getContext("2d"), s = o.scale ?? 1, { w, h } = PICTURE;
  if (!g) throw new Error("canvas");
  canvas.width = Math.round(w * s); canvas.height = Math.round(h * s);
  g.setTransform(s, 0, 0, s, 0, 0); scene(g, f, o);

  // It fades into the words below, and a little behind the ones above.
  const fade = g.createLinearGradient(0, WORDS - 130, 0, WORDS + 90); for (let i = 0; i <= 8; i++) { const t = i / 8; fade.addColorStop(t, FLOOR + Math.round(255 * t * t * (3 - 2 * t)).toString(16).padStart(2, "0")); }
  g.fillStyle = fade; g.fillRect(0, WORDS - 130, w, 220);
  const under = g.createLinearGradient(0, WORDS + 90, 0, h); under.addColorStop(0, FLOOR); under.addColorStop(1, "#0a2b3a"); g.fillStyle = under; g.fillRect(0, WORDS + 89, w, h - WORDS - 89);
  const over = g.createLinearGradient(0, 0, 0, 210); over.addColorStop(0, "#02060cb8"); over.addColorStop(1, "#02060c00"); g.fillStyle = over; g.fillRect(0, 0, w, 210);

  const text = (...a: Rest<Parameters<typeof write>>): number => write(g, ...a);
  const chip = (t: string, x: number, y: number, ink: string, fill: string): number => { g.font = `700 30px ${PLAIN}`; g.textAlign = "left"; const wide = g.measureText(t).width + 44; g.fillStyle = fill; g.beginPath(); if (g.roundRect) g.roundRect(x, y, wide, 56, 28); else g.rect(x, y, wide, 56); g.fill(); g.fillStyle = ink; g.fillText(t, x + 22, y + 39); return wide; };
  if (o.icon) { g.save(); if (g.roundRect) { g.beginPath(); g.roundRect(X, 62, 64, 64, 16); g.clip(); } g.drawImage(o.icon, X, 62, 64, 64); g.restore(); }
  const beside = X + (o.icon ? 80 : 0); text(o.brand, beside, 92, 42, 800, ROUND, INK, 380); text(o.site, beside, 130, 28, 600, PLAIN, SOFT, 400);
  text(f.number, w - X, 92, 42, 800, ROUND, INK, 420, "right"); text(f.airline, w - X, 130, 28, 600, PLAIN, SOFT, 420, "right");

  const row = WORDS + 6, dark = "#03121c", wide = chip(f.status.text, X, row, dark, TONE[f.status.tone]);
  if (f.sample) chip("Sample", X + wide + 14, row, "#ffd28a", "#ffb54733");
  if (!f.cancelled) text(f.took, w - X, row + 39, 32, 700, PLAIN, SOFT, 300, "right");
  const half = (w - X * 2) / 2 - 24;
  ([[f.from, X, "left"], [f.to, w - X, "right"]] as const).forEach(([e, x, align]) => {
    text(e.code, x + (align === "left" ? -6 : 4), WORDS + 222, 178, 900, ROUND, INK, half, align);
    text(e.city, x, WORDS + 272, 34, 700, PLAIN, INK, half, align);
    const moved = e.was !== undefined, size = 60, y = WORDS + 344, took = text(e.time, x, y, size, 800, ROUND, f.cancelled ? SOFT : moved && f.status.tone === "warn" ? TONE.warn : INK, half - 150, align);
    const strike = (at: number, long: number, up: number, thick: number) => { g.fillStyle = SOFT; g.fillRect(align === "left" ? at : at - long, y - up, long, thick); };
    if (f.cancelled) strike(x, took, 23, 5);
    else if (e.was) { const at = align === "left" ? x + took + 18 : x - took - 18; strike(at, text(e.was, at, y, 32, 600, PLAIN, SOFT, 130, align), 12, 3); }
    text(e.day, x, y + 42, 28, 600, PLAIN, SOFT, half, align);
  });
  const rule = h - 156; g.fillStyle = RULE; g.fillRect(X, rule, w - X * 2, 2);
  if (f.cancelled) { text("The airline cancelled this flight.", X, rule + 72, 32, 600, PLAIN, SOFT, w - X * 2); return; }
  // Each as wide as its own words, with the room that is left shared out between them.
  g.font = `700 32px ${PLAIN}`; const wides = f.more.map((m) => g.measureText(m[1]).width), all = wides.reduce((a, b) => a + b, 0), gap = Math.min(110, Math.max(28, (w - X * 2 - all) / Math.max(1, f.more.length - 1))), shrink = Math.min(1, (w - X * 2 - gap * (f.more.length - 1)) / Math.max(1, all));
  let x = X; f.more.forEach(([name, value], i) => { const room = wides[i]! * shrink + 1; text(name, x, rule + 50, 26, 600, PLAIN, SOFT, Math.max(room, 150)); text(value, x, rule + 90, 32, 700, PLAIN, INK, room); x += Math.max(room, 150) + gap; });
}

/** The wide picture a chat shows beside the flight's link, and the page has at its top. */
export const PREVIEW = { w: 1200, h: 630 } as const;
export function drawPreview(canvas: HTMLCanvasElement, f: CardFacts, o: Parts): void {
  const g = canvas.getContext("2d"), { w, h } = PREVIEW, X = 632, room = w - X - 56;
  if (!g) throw new Error("canvas");
  canvas.width = w; canvas.height = h;
  // The same Earth, at seven tenths, so that the whole line is left of the words.
  g.setTransform(0.7, 0, 0, 0.7, -76, 14); scene(g, f, o); g.setTransform(1, 0, 0, 1, 0, 0);
  g.fillStyle = FLOOR; g.fillRect(0, 0, w, 14); g.fillRect(679, 0, w - 679, h);
  for (const [x0, y0, x1, y1] of [[580, 0, 680, 0], [0, 70, 0, 14], [0, h - 90, 0, h]] as const) {
    const fade = g.createLinearGradient(x0, y0, x1, y1); for (let i = 0; i <= 8; i++) { const t = i / 8; fade.addColorStop(t, FLOOR + Math.round(255 * t * t * (3 - 2 * t)).toString(16).padStart(2, "0")); }
    g.fillStyle = fade; if (x0) g.fillRect(x0, 0, 100, h); else g.fillRect(0, Math.min(y0, y1), 680, Math.abs(y1 - y0));
  }
  if (o.icon) { g.save(); if (g.roundRect) { g.beginPath(); g.roundRect(X, 52, 48, 48, 12); g.clip(); } g.drawImage(o.icon, X, 52, 48, 48); g.restore(); }
  write(g, o.brand, X + (o.icon ? 62 : 0), 88, 34, 800, ROUND, INK, 200);
  write(g, f.number, w - 56, 82, 34, 800, ROUND, INK, 230, "right"); write(g, f.sample ? `${f.airline}, sample` : f.airline, w - 56, 112, 22, 600, PLAIN, SOFT, 230, "right");
  const tone = TONE[f.status.tone]; g.font = `700 25px ${PLAIN}`; const wide = Math.min(room, g.measureText(f.status.text).width + 36);
  g.fillStyle = tone; g.beginPath(); if (g.roundRect) g.roundRect(X, 176, wide, 44, 22); else g.rect(X, 176, wide, 44); g.fill();
  write(g, f.status.text, X + 18, 207, 25, 700, PLAIN, "#03121c", room - 36);
  if (!f.cancelled) write(g, f.took, w - 56, 207, 25, 700, PLAIN, SOFT, room - wide - 24, "right");
  const half = room / 2 - 16;
  ([[f.from, X, "left"], [f.to, w - 56, "right"]] as const).forEach(([e, x, align]) => {
    write(g, e.code, x + (align === "left" ? -4 : 3), 366, 112, 900, ROUND, INK, half, align);
    write(g, e.city, x, 408, 27, 700, PLAIN, INK, half, align);
    const took = write(g, e.time, x, 478, 52, 800, ROUND, f.cancelled ? SOFT : e.was && f.status.tone === "warn" ? TONE.warn : INK, half - 40, align);
    if (f.cancelled) { g.fillStyle = SOFT; g.fillRect(align === "left" ? x : x - took, 459, took, 4); }
    write(g, e.day, x, 516, 23, 600, PLAIN, SOFT, half, align);
  });
  write(g, f.cancelled ? "The airline cancelled this flight." : f.more.map(([a, b]) => (a === "Plane" ? b : `${a} ${b}`)).slice(0, 2).join(" · "), X, 582, 22, 600, PLAIN, SOFT, room);
}
/** A chat reads a preview's picture only up to a few hundred kilobytes. */
export const previewFile = (f: CardFacts, o: Parts): Promise<Blob | null> => new Promise((done) => { const c = document.createElement("canvas"); drawPreview(c, f, o); c.toBlob(done, "image/jpeg", 0.84); });
