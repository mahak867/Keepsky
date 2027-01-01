// The colours of the ground anywhere on Earth, cut from the same world picture that the satellite globe uses.
const WHOLE = { w: 5400, h: 2700, side: 1350 }, SIZE = 256;
const picture = async (x: number, y: number): Promise<ImageBitmap> => { const r = await fetch(`/data/satellite/${x}-${y}.webp`); if (!r.ok) throw new Error("world"); return createImageBitmap(await r.blob()); };

/** Which part of the world picture a square round a place covers, in its pixels: left, top, width and height. */
export function windowOn(at: { lat: number; lon: number }, half: number): { x: number; y: number; w: number; h: number } {
  const lat = half / 111.2, lon = Math.min(180, lat / Math.max(0.05, Math.cos((at.lat * Math.PI) / 180)));
  return { x: ((at.lon - lon + 180) / 360) * WHOLE.w, y: ((90 - at.lat - lat) / 180) * WHOLE.h, w: ((lon * 2) / 360) * WHOLE.w, h: ((lat * 2) / 180) * WHOLE.h };
}
export async function cutOut(at: { lat: number; lon: number }, half: number): Promise<HTMLCanvasElement> {
  const v = windowOn(at, half), c = document.createElement("canvas"), g = c.getContext("2d")!, k = SIZE / v.w, m = SIZE / v.h; c.width = c.height = SIZE;
  g.imageSmoothingQuality = "high";
  const jobs: Promise<void>[] = [];
  for (let i = Math.floor(v.x / WHOLE.side); i * WHOLE.side < v.x + v.w; i++) for (let j = Math.max(0, Math.floor(v.y / WHOLE.side)); j < 2 && j * WHOLE.side < v.y + v.h; j++)
    // Past the date line the picture goes on from its other side.
    jobs.push(picture(((i % 4) + 4) % 4, j).then((p) => { g.drawImage(p, (i * WHOLE.side - v.x) * k, (j * WHOLE.side - v.y) * m, WHOLE.side * k + 1, WHOLE.side * m + 1); p.close(); }));
  await Promise.all(jobs);
  return c;
}

const LAMPS = { w: 21600, h: 10800, side: 675, edge: 2, across: 32, down: 16 };
/** The lights at night round a place, from the same pictures as the globe's dark side. Black where nobody lives. */
export async function lampsOut(at: { lat: number; lon: number }, half: number): Promise<HTMLCanvasElement> {
  const v = windowOn(at, half), up = LAMPS.w / WHOLE.w, x = v.x * up, y = v.y * up, w = v.w * up, h = v.h * up, c = document.createElement("canvas"), g = c.getContext("2d")!, k = SIZE / w, m = SIZE / h; c.width = c.height = SIZE;
  g.fillStyle = "#000"; g.fillRect(0, 0, SIZE, SIZE); g.imageSmoothingQuality = "high";
  const jobs: Promise<void>[] = [], { side, edge, across, down } = LAMPS;
  for (let i = Math.floor(x / side); i * side < x + w; i++) for (let j = Math.max(0, Math.floor(y / side)); j < down && j * side < y + h; j++)
    jobs.push(fetch(`/data/satellite/lamps/${((i % across) + across) % across}-${j}.webp`).then(async (r) => { if (!r.ok) return; const p = await createImageBitmap(await r.blob()); g.drawImage(p, edge, edge, side, side, (i * side - x) * k, (j * side - y) * m, side * k + 1, side * m + 1); p.close(); }));
  await Promise.all(jobs);
  return c;
}
