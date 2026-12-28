// Flights as raised cords over a globe: each leaves the ground, rises with its length and comes down again, throws its
// shadow where the sun would put it, and stays in view where it passes over the edge. The places are worked out in three
// dimensions and drawn on a plain canvas, so it works over the satellite globe and the drawn one, still or moving.
import { greatCircle, type Coord } from "../core/geo";
import { turnOf } from "./earth";
import type { Camera } from "./logic";

/** A point round the middle of the Earth, in its radii. */
export type Point = [x: number, y: number, z: number];
export interface Trail { from: Coord; to: Coord; /** In the canvas's points. */ width: number }
export interface View { cam: Camera; cx: number; cy: number }
const rad = (d: number) => (d * Math.PI) / 180;
const dot = (a: Point, b: Point) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const long = (a: Point) => Math.hypot(a[0], a[1], a[2]);
const unit = (a: Point): Point => { const l = long(a) || 1; return [a[0] / l, a[1] / l, a[2] / l]; };
/** What is left of `a` across `b`, one long. */
const across = (a: Point, b: Point): Point => { const d = dot(a, b); return unit([a[0] - b[0] * d, a[1] - b[1] * d, a[2] - b[2] * d]); };
const ball = (p: Coord): Point => { const f = rad(p.lat), l = rad(p.lon); return [Math.cos(f) * Math.sin(l), Math.sin(f), Math.cos(f) * Math.cos(l)]; };

/** How high the middle of a flight stands, in Earth's radii: far more than a plane flies, or it couldn't be seen. */
export const liftOf = (a: Coord, b: Coord): number => Math.min(0.24, 0.022 + 0.13 * Math.acos(Math.min(1, Math.max(-1, dot(ball(a), ball(b))))));
/** A flight's line over the Earth, from the ground up and back to it. */
export function trailPoints(a: Coord, b: Coord, steps = 72): Point[] {
  const top = liftOf(a, b);
  return greatCircle(a, b, steps).map((p, i) => { const up = 1 + top * Math.max(0, Math.sin((Math.PI * i) / steps)) ** 0.8, n = ball(p); return [n[0] * up, n[1] * up, n[2] * up]; });
}
/** Turns a point over the Earth to how the globe shows it: x right, y up, z towards the viewer. */
export function seenFrom(cam: Camera): (p: Point) => Point {
  const t = turnOf(cam);
  return (p) => [t[0]! * p[0] + t[1]! * p[1] + t[2]! * p[2], t[3]! * p[0] + t[4]! * p[1] + t[5]! * p[2], t[6]! * p[0] + t[7]! * p[1] + t[8]! * p[2]];
}
/** Where the shadow of a raised point falls on the ground, or null where the sun is down there. */
export function shadowOf(p: Point, sun: Point): Point | null {
  const b = dot(p, sun), d = b * b - (dot(p, p) - 1);
  if (b <= 0 || d < 0) return null;
  const t = b - Math.sqrt(d), g: Point = [p[0] - sun[0] * t, p[1] - sun[1] * t, p[2] - sun[2] * t];
  return dot(g, sun) > 0.06 ? g : null;
}
/** The stretches of a line that `keep` lets through. */
function stretches<T>(points: (T | null)[], keep: (p: T) => boolean): T[][] {
  const out: T[][] = []; let run: T[] = [];
  for (const p of points) if (p && keep(p)) run.push(p); else { if (run.length > 1) out.push(run); run = []; }
  if (run.length > 1) out.push(run);
  return out;
}

export interface Paint { /** The cord's own colour, its shaded edge and its lit side. */ body: string; edge: string; lit: string; shine: string; /** Light it gives off, for a dark sky; 0 for none. */ glow: number }
/** Draws every trail, the lowest first, with all the shadows under all the cords. */
export function drawTrails(g: CanvasRenderingContext2D, v: View, trails: Trail[], paint: Paint, sun: Coord | null): void {
  const turn = seenFrom(v.cam), k = v.cam.k, light = sun ? turn(ball(sun)) : unit([-0.5, 0.6, 0.6]);
  // Halfway between the light and the eye: where a round cord shines.
  const half = unit([light[0], light[1], light[2] + 1]);
  const lines = trails.map((t) => ({ ...t, top: liftOf(t.from, t.to), points: trailPoints(t.from, t.to).map(turn) })).sort((a, b) => a.top - b.top);
  const trace = (run: Point[], off?: (i: number) => Point) => { g.beginPath(); run.forEach((p, i) => { const o = off?.(i), x = v.cx + p[0] * k + (o?.[0] ?? 0), y = v.cy - p[1] * k - (o?.[1] ?? 0); if (i) g.lineTo(x, y); else g.moveTo(x, y); }); };
  const stroke = (width: number, colour: string, alpha: number) => { g.lineWidth = width; g.strokeStyle = colour; g.globalAlpha = alpha; g.stroke(); };
  g.save(); g.lineCap = "round"; g.lineJoin = "round";
  if (sun) for (const l of lines) for (const run of stretches(l.points.map((p) => shadowOf(p, light)), (p) => p[2] > 0.03)) {
    // Soft at the edges, softer the higher the cord.
    trace(run); const soft = 1 + l.top * 5;
    stroke(l.width * (1.3 + soft), "#000610", 0.16); stroke(l.width * (0.8 + soft * 0.5), "#000610", 0.26); stroke(l.width * 0.8, "#000610", 0.36);
  }
  const cord = (run: Point[], w: number) => {
    const way = (i: number): Point => { const a = run[Math.max(0, i - 1)]!, b = run[Math.min(run.length - 1, i + 1)]!; return unit([b[0] - a[0], b[1] - a[1], b[2] - a[2]]); };
    const sides = run.map((_, i) => across(half, way(i))), aside = (by: number) => (i: number): Point => { const s = sides[i]!; return [s[0] * w * by, s[1] * w * by, 0]; };
    trace(run);
    if (paint.glow) { stroke(w * 4.4, paint.body, 0.06 * paint.glow); stroke(w * 2.4, paint.body, 0.11 * paint.glow); }
    stroke(w * 1.28, paint.edge, 0.95); stroke(w, paint.body, 1);
    trace(run, aside(-0.3)); stroke(w * 0.4, paint.edge, 0.42);
    trace(run, aside(0.16)); stroke(w * 0.5, paint.lit, 0.7);
    trace(run, aside(0.29)); stroke(w * 0.15, paint.shine, 0.92);
  };
  // What is beyond the edge shows only past it: the Earth hides the rest.
  g.save(); g.beginPath(); g.rect(-1e5, -1e5, 2e5, 2e5); g.arc(v.cx, v.cy, k, 0, Math.PI * 2, true); g.clip("evenodd");
  for (const l of lines) for (const run of stretches(l.points, (p) => p[2] < 0.06)) cord(run, l.width);
  g.restore(); g.lineCap = "butt";
  for (const l of lines) for (const run of stretches(l.points, (p) => p[2] > 0)) cord(run, l.width);
  g.restore();
}
/** A small round pin where a trail meets the ground. Returns where it is on the canvas, or null on the far side. */
export function drawPin(g: CanvasRenderingContext2D, v: View, at: Coord, size: number, paint: Paint): { x: number; y: number } | null {
  const p = seenFrom(v.cam)(ball(at));
  if (p[2] <= 0.02) return null;
  const x = v.cx + p[0] * v.cam.k, y = v.cy - p[1] * v.cam.k, disc = (r: number, fill: string | CanvasGradient, dx = 0, dy = 0) => { g.fillStyle = fill; g.beginPath(); g.arc(x + dx, y + dy, r, 0, 7); g.fill(); };
  const round = g.createRadialGradient(x - size * 0.35, y - size * 0.4, size * 0.1, x, y, size);
  round.addColorStop(0, "#ffffff"); round.addColorStop(0.55, "#fff1f8"); round.addColorStop(1, paint.lit);
  disc(size * 1.5, "#0008144d", size * 0.35, size * 0.4); disc(size * 1.24, paint.edge); disc(size, round);
  return { x, y };
}
