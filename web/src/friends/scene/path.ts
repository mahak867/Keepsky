// Where the two planes are at any moment, and how long their contrails are. The graphics chip works out the same path
// for every particle (particles.ts), so a contrail lies exactly where its plane has been.
const TAU = Math.PI * 2;
/** Radians a second round the Earth, and round each other. Never so fast round each other that one would fly backwards. */
export const SPEED = 0.5, ROLL = 1.3;
/** How far out they fly, and how near the oldest end of a contrail may sink, in the Earth's radii. */
export const OUT = 1.66, IN = 1.16;
/** Above this many turns nobody can count them, so both contrails are drawn shorter by the same share. */
export const MOST_TURNS = 14;

export const PINK = 0xff3fae, BLUE = 0x35c8ff;
/** The longitude that faces the viewer first, and how many degrees a second the Earth turns under the planes. */
export const LON = 78, DRIFT = 2.2, LEAN = (19 * Math.PI) / 180, TIP = (-10 * Math.PI) / 180, /** Where in their course they start: at the left edge, about to pass in front. */ FROM = 57.3;
/** The moment shown when nothing may move, or can: both planes in front of the Earth. */
export const STILL = 1.9;
/** The whole plane in its person's colour, as lacquered metal: at this size a coloured tail alone can't be told apart. */
export const LACQUER: Record<string, [white: number, metal: number, rough: number]> = { paint: [0.1, 0.5, 0.3], belly: [0.03, 0.6, 0.34], wing: [0.3, 0.65, 0.32], stab: [0.06, 0.55, 0.3], livery: [0, 0.5, 0.26] };
/** How far the camera stands: the planes' whole course fits, at the sides on a narrow card, above and below on a wide one. */
export const standOff = (aspect: number, tall: number): number => Math.max(2.05 / (tall * aspect), 1.32 / tall);
/** What the page asks of a globe, with a graphics chip (Globe.ts) or without one (SoftGlobe.ts). */
export interface GlobeLike { load(): Promise<void>; fly(laps: [number, number]): void; size(w: number, h: number): void; turn(by: number): void; still(t: number): void; play(): void; pause(): void; end(): void }

/** Radians of contrail behind each plane: one turn is once round the equator. Both keep their share of the longer one. */
export function lengths(real: [number, number]): [number, number] {
  const squeeze = Math.min(1, MOST_TURNS / Math.max(1, ...real));
  return real.map((n) => Math.max(0.05, n * squeeze) * TAU) as [number, number];
}
/** How much nearer the Earth a contrail lies one turn further back. */
export const sinkFor = (longest: number): number => Math.min(0.26, (OUT - IN) / Math.max(1, longest / TAU));

/** The two roll round one shared course like planes in a playful chase: side by side, over and under, in and out. */
export function placeAt<T extends { set(x: number, y: number, z: number): unknown }>(who: 0 | 1, t: number, out: T): T {
  const turn = ROLL * t + who * Math.PI, wide = 0.14 + 0.08 * Math.sin(0.31 * t);
  const angle = SPEED * t + wide * Math.sin(turn), up = 0.14 * Math.cos(turn), r = OUT + 0.075 * Math.cos(turn + 0.9);
  out.set(r * Math.cos(angle), up, -r * Math.sin(angle)); return out;
}
export const PATH_GLSL = `
const float SPEED = ${SPEED.toFixed(4)}, ROLL = ${ROLL.toFixed(4)}, OUT = ${OUT.toFixed(4)};
vec3 placeAt(float who, float t, float sunk) {
  float turn = ROLL * t + who * ${Math.PI.toFixed(8)}, wide = 0.14 + 0.08 * sin(0.31 * t);
  float angle = SPEED * t + wide * sin(turn), up = 0.14 * cos(turn), r = OUT + 0.075 * cos(turn + 0.9) - sunk;
  return vec3(r * cos(angle), up, -r * sin(angle));
}`;
