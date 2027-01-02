// The studio's looks and lamps, the same with a graphics chip (stage.ts) and without one (studio.ts). No three.js here.
export const LOOKS = {
  dark: { ground: 0x0d1626, studio: 0x070b14, key: 11, fill: 3.2, floor: 0.8, shadow: 0.55, sun: 1.5 },
  light: { ground: 0xcbd6e4, studio: 0x6d809b, key: 7, fill: 2.6, floor: 0.8, shadow: 0.34, sun: 1.7 },
} as const;
/** How long every plane is made, whatever its real size. */
export const LONG = 10;
export const rad = Math.PI / 180;
/** Where it comes to rest: nose towards you, a little to the left. */
export const REST = 38;
/** The view from above looks down this steeply. */
export const UP = 58 * rad;
export interface SunFrom { /** The share of the flight with sun on each side, 0 to 1. */ left: number; right: number }
type Box = [x: number, y: number, z: number, wide: number, high: number, deep: number, red: number, green: number, blue: number];
/** The soft boxes round the plane, as light and reflections: one long one above, a cool one and a warm one at the sides. */
export const softBoxes = (name: "dark" | "light"): Box[] => {
  const { key, fill } = LOOKS[name], low = name === "dark" ? 0.05 : 0.7;
  return [[0, 7, 1, 13, 0.2, 2.2, key, key, key], [-7.5, 2.5, 3, 0.2, 5, 5, fill * 0.72, fill * 0.86, fill], [7.5, 1.5, 1, 0.2, 3, 6, fill, fill * 0.82, fill * 0.62], [0, 1.6, 8, 12, 0.5, 0.2, fill, fill, fill], [0, -5, 0, 14, 0.2, 14, low, low, low]];
};
/** How far the studio's camera stands: the whole plane fits, and it comes nearer while the plane turns in. */
export const standOff = (aspect: number, come: number) => Math.max(12.5, 6.1 / (Math.tan(13 * rad) * aspect) + 2.4) + (1 - come) * 5;
