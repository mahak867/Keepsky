// The small pictures in the list: each plane turned the way you would see it from where you stand. The scene draws them
// into these canvases when it has a moment, so the list needs no 3D of its own. No three.js here.
export interface Picture { el: HTMLCanvasElement; done: string }
export const pictures = new Map<string, Picture>();
/** What a picture shows, in steps coarse enough that it isn't drawn again every second. */
export const pose = (model: string, accent: number, x: number, up: number, north: number, track: number | null): { key: string; turn: number; over: number } => {
  const towards = (Math.atan2(x, north) * 180) / Math.PI, flat = Math.hypot(x, north);
  const turn = Math.round(((((track ?? 0) - towards) % 360) + 360) / 4) * 4 % 360, over = Math.round((Math.atan2(up, Math.max(0.1, flat)) * 180) / Math.PI / 4) * 4;
  return { key: `${model}|${accent}|${turn}|${over}`, turn, over };
};
