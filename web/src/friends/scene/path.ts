// Where the two planes are at any moment, and how long their contrails are. The graphics chip works out the same path
// for every particle (particles.ts), so a contrail lies exactly where its plane has been.
import type { Vector3 } from "three";

const TAU = Math.PI * 2;
/** Radians a second round the Earth, and round each other. Never so fast round each other that one would fly backwards. */
export const SPEED = 0.5, ROLL = 1.3;
/** How far out they fly, and how near the oldest end of a contrail may sink, in the Earth's radii. */
export const OUT = 1.66, IN = 1.16;
/** Above this many turns nobody can count them, so both contrails are drawn shorter by the same share. */
export const MOST_TURNS = 14;

/** Radians of contrail behind each plane: one turn is once round the equator. Both keep their share of the longer one. */
export function lengths(real: [number, number]): [number, number] {
  const squeeze = Math.min(1, MOST_TURNS / Math.max(1, ...real));
  return real.map((n) => Math.max(0.05, n * squeeze) * TAU) as [number, number];
}
/** How much nearer the Earth a contrail lies one turn further back. */
export const sinkFor = (longest: number): number => Math.min(0.26, (OUT - IN) / Math.max(1, longest / TAU));

/** The two roll round one shared course like planes in a playful chase: side by side, over and under, in and out. */
export function placeAt(who: 0 | 1, t: number, out: Vector3): Vector3 {
  const turn = ROLL * t + who * Math.PI, wide = 0.14 + 0.08 * Math.sin(0.31 * t);
  const angle = SPEED * t + wide * Math.sin(turn), up = 0.14 * Math.cos(turn), r = OUT + 0.075 * Math.cos(turn + 0.9);
  return out.set(r * Math.cos(angle), up, -r * Math.sin(angle));
}
export const PATH_GLSL = `
const float SPEED = ${SPEED.toFixed(4)}, ROLL = ${ROLL.toFixed(4)}, OUT = ${OUT.toFixed(4)};
vec3 placeAt(float who, float t, float sunk) {
  float turn = ROLL * t + who * ${Math.PI.toFixed(8)}, wide = 0.14 + 0.08 * sin(0.31 * t);
  float angle = SPEED * t + wide * sin(turn), up = 0.14 * cos(turn), r = OUT + 0.075 * cos(turn + 0.9) - sunk;
  return vec3(r * cos(angle), up, -r * sin(angle));
}`;
