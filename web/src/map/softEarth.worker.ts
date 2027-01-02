// One of the workers behind softEarth.ts: keeps its own pictures and draws its own rows of the globe with them.
import { ALL, BRIGHT, CLOSE, drawGlobe, EDGE, FULL, groundFrom, lampsOf, LIGHTS, SHARP_ACROSS, shrink, SIDE, SMALLER, WHOLE, type Atlas, type Ground, type Lamps, type Look, type Part } from "./softGlobe";

export type ToWorker =
  | { kind: "make"; what: "whole" | "lamps"; blob: Blob; /** How many more workers want it. */ copies: number }
  | { kind: "take"; what: "whole" | "lamps"; made: Ground | Lamps }
  | { kind: "square"; id: number; blob: Blob }
  | { kind: "draw"; job: number; look: Look; part: Part; /** May be dropped halfway for a newer one. */ patient: boolean };
export type FromWorker =
  | { kind: "made"; what: "whole" | "lamps"; copies: (Ground | Lamps)[] } | { kind: "have"; what: "whole" | "lamps" } | { kind: "had"; id: number; ok: boolean }
  | { kind: "bad"; what: "whole" | "lamps" } | { kind: "drawn"; job: number; picture: ImageBitmap | null; ms: number; need: number[] };

const post = (m: FromWorker, move: Transferable[] = []) => (self as unknown as { postMessage(m: FromWorker, move: Transferable[]): void }).postMessage(m, move);
const atlas: Atlas = { whole: { px: new Int32Array(0), at: [] }, lamps: null, sharp: new Array<Ground | null>(32).fill(null), close: new Array<Ground | null>(512).fill(null), bright: new Array<Lamps | null>(512).fill(null) };
/** The squares that are here, the longest unused first. */
const used = new Set<number>();
/** A square takes up to 2.5 MB, so only as many as a few screens need are kept. */
const ROOM = 36;
let newest = 0;

let pad: OffscreenCanvasRenderingContext2D | null = null;
/** The colours of a part of a picture, as numbers. */
function read(image: ImageBitmap, x: number, y: number, w: number, h: number): Uint8ClampedArray {
  if (!pad) { const g = new OffscreenCanvas(1, 1).getContext("2d", { willReadFrequently: true }); if (!g) throw new Error("canvas"); pad = g; }
  if (pad.canvas.width !== w || pad.canvas.height !== h) { pad.canvas.width = w; pad.canvas.height = h; }
  pad.drawImage(image, -x, -y);
  return pad.getImageData(0, 0, w, h).data;
}
/** One number a point, a strip at a time so that a large picture never takes its room four times over. */
function readLamps(image: ImageBitmap, l: Lamps, w: number, h: number): void {
  for (let y = 0; y < h; y += 256) { const rows = Math.min(256, h - y), from = read(image, 0, y, w, rows); for (let i = 0, o = y * w; i < from.length; i += 4, o++) l.px[o] = from[i]!; }
}
async function make(what: "whole" | "lamps", blob: Blob, copies: number): Promise<void> {
  const image = await createImageBitmap(blob);
  let made: Ground | Lamps;
  if (what === "whole") { if (image.width !== WHOLE) throw new Error("size"); made = atlas.whole = groundFrom(read(image, 0, 0, WHOLE, WHOLE / 2), WHOLE, WHOLE / 2, SMALLER.whole); }
  else { if (image.width !== LIGHTS) throw new Error("size"); const l = lampsOf(LIGHTS, LIGHTS / 2, SMALLER.whole); readLamps(image, l, LIGHTS, LIGHTS / 2); made = atlas.lamps = shrink(l, LIGHTS, LIGHTS / 2, true); }
  image.close();
  const all = Array.from({ length: copies }, () => structuredClone(made));
  post({ kind: "made", what, copies: all }, all.flatMap((m) => ("lit" in m ? [m.px.buffer, m.lit.buffer] : [m.px.buffer]) as ArrayBuffer[]));
}
async function square(id: number, blob: Blob): Promise<void> {
  let image: ImageBitmap | null = null;
  try {
    if (id < CLOSE) {
      // A quarter of one of the eight pieces. At the piece's own edge the last points are repeated.
      image = await createImageBitmap(blob);
      const qx = (id % SHARP_ACROSS) % 2, qy = Math.floor(id / SHARP_ACROSS) % 2, g = new OffscreenCanvas(FULL, FULL).getContext("2d");
      if (!g || image.width !== SIDE * 2) throw new Error("size");
      for (const [dx, dy] of [[qx ? EDGE : -EDGE, qy ? EDGE : -EDGE], [0, 0]] as const) g.drawImage(image, EDGE - qx * SIDE + dx, EDGE - qy * SIDE + dy);
      atlas.sharp[id] = groundFrom(g.getImageData(0, 0, FULL, FULL).data, FULL, FULL, SMALLER.square);
    } else {
      image = await createImageBitmap(blob);
      if (image.width !== FULL) throw new Error("size");
      if (id < BRIGHT) atlas.close[id - CLOSE] = groundFrom(read(image, 0, 0, FULL, FULL), FULL, FULL, SMALLER.square);
      else { const l = lampsOf(FULL, FULL, SMALLER.square); readLamps(image, l, FULL, FULL); atlas.bright[id - BRIGHT] = shrink(l, FULL, FULL, false); }
    }
    used.add(id); post({ kind: "had", id, ok: true });
  } catch { post({ kind: "had", id, ok: false }); }
  image?.close();
}
/** Lets go of squares nobody has looked at for the longest. */
function tidy(now: Uint8Array): void {
  for (const id of used) { if (used.size <= ROOM) return; if (now[id]) continue; used.delete(id); (id < CLOSE ? atlas.sharp : id < BRIGHT ? atlas.close : atlas.bright)[id < CLOSE ? id : id < BRIGHT ? id - CLOSE : id - BRIGHT] = null; }
}
const turns = new MessageChannel(), waiting: (() => void)[] = [];
turns.port1.onmessage = () => waiting.shift()?.();
/** Lets newer messages in. */
const pause = () => new Promise<void>((ok) => { waiting.push(ok); turns.port2.postMessage(0); });

async function draw(job: number, look: Look, part: Part, patient: boolean): Promise<void> {
  let ms = 0;
  const image = new ImageData(Math.max(1, part.w), Math.max(1, part.h)), out = new Int32Array(image.data.buffer), need = new Uint8Array(ALL), rows = patient ? 24 : part.h;
  for (let y = 0; y < part.h; y += rows) {
    const t = performance.now();
    drawGlobe(look, atlas, part, y, Math.min(part.h, y + rows), out, need);
    ms += performance.now() - t;
    if (patient && y + rows < part.h) { await pause(); if (newest !== job) { post({ kind: "drawn", job, picture: null, ms: 0, need: [] }); return; } }
  }
  const missing: number[] = [], seen = new Uint8Array(ALL);
  for (let i = 0; i < ALL; i++) if (need[i]) missing.push(i);
  // What these rows could have used counts as looked at, so it isn't thrown out between two drawings.
  for (const id of [...used]) if (touches(id, look, part)) { seen[id] = 1; used.delete(id); used.add(id); }
  tidy(seen);
  const picture = await createImageBitmap(image);
  post({ kind: "drawn", job, picture, ms, need: missing }, [picture]);
}
/** Whether a square lies in these rows, near enough: tried at 25 places across it. */
function touches(id: number, look: Look, part: Part): boolean {
  const across = id < CLOSE ? SHARP_ACROSS : 32, n = id < CLOSE ? id : id < BRIGHT ? id - CLOSE : id - BRIGHT, a = (Math.PI * 2) / across, m = look.turn, top = part.y * (look.ph / look.h) - 2, foot = (part.y + part.h) * (look.ph / look.h) + 2;
  for (let j = 0; j <= 4; j++) for (let i = 0; i <= 4; i++) {
    const lat = Math.PI / 2 - (Math.floor(n / across) + j / 4) * a, lon = ((n % across) + i / 4) * a - Math.PI, x = Math.cos(lat) * Math.sin(lon), y = Math.sin(lat), z = Math.cos(lat) * Math.cos(lon);
    if (m[6]! * x + m[7]! * y + m[8]! * z < 0) continue;
    const sy = look.y - (m[3]! * x + m[4]! * y + m[5]! * z) * look.r, sx = look.x + (m[0]! * x + m[1]! * y + m[2]! * z) * look.r;
    if (sy >= top && sy <= foot && sx >= -2 && sx <= look.pw + 2) return true;
  }
  return false;
}
self.onmessage = (e: MessageEvent<ToWorker>) => {
  const m = e.data;
  if (m.kind === "draw") { newest = m.job; void draw(m.job, m.look, m.part, m.patient); }
  else if (m.kind === "make") make(m.what, m.blob, m.copies).catch(() => post({ kind: "bad", what: m.what }));
  else if (m.kind === "take") { if (m.what === "whole") atlas.whole = m.made as Ground; else atlas.lamps = m.made as Lamps; post({ kind: "have", what: m.what }); }
  else if (m.kind === "square") void square(m.id, m.blob);
};
