// A contrail as thousands of ice crystals, moved by the graphics chip alone. Each one is let go behind the engines, stays
// where it was, spreads and swirls as it ages, sinks a little, and is let go again once it is older than the contrail.
import { BufferAttribute, BufferGeometry, Color, CustomBlending, OneFactor, OneMinusSrcAlphaFactor, Points, ShaderMaterial, type Vector3 } from "three";
import { PATH_GLSL } from "./path";

const VERT = `attribute vec4 seed; uniform float who, t, reach, sink, grow, px, wide; uniform vec3 tint, sun; varying vec4 colour; varying float soft;
${PATH_GLSL}
void main() {
  float life = reach / SPEED, age = fract(seed.x + t / life) * life, back = age * SPEED, share = back / reach;
  vec3 p = placeAt(who, t - age, sink * back / 6.2831853), aside = normalize(vec3(p.x, 0., p.z));
  // Two engines at first, one cloud further back.
  float engine = (seed.y < .5 ? -1. : 1.) * .02 * exp(-back * 5.), spread = min(.007 + .021 * sqrt(back), wide);
  vec3 r = vec3(fract(seed.y * 7.13), fract(seed.z * 5.71), fract(seed.w * 9.37)) * 2. - 1.;
  // Slow swirls: neighbours move alike, so the cloud curls instead of buzzing.
  vec3 q = p * 11. + vec3(0., age * .5, 0.), swirl = vec3(sin(q.y + 1.7 * sin(q.z)), sin(q.z + 1.7 * sin(q.x)), sin(q.x + 1.7 * sin(q.y)));
  p += (aside * r.x + vec3(0., r.y, 0.)) * abs(r.z) * spread * 1.5 + aside * engine + swirl * spread * .55;
  vec4 v = viewMatrix * vec4(p, 1.); gl_Position = projectionMatrix * v;
  // Fine ice dust that glints, inside large, faint, soft puffs that give the cloud its body.
  float puff = smoothstep(.68, .74, seed.w); soft = puff;
  gl_PointSize = clamp(px / -v.z * mix(.0052 + .009 * pow(seed.z, 8.), .035 + .075 * min(1., back * .5) * (.6 + .8 * seed.y), puff), 1., 120.);
  float fresh = 1. - smoothstep(0., .5, back), a = smoothstep(.02, .05, back) * (1. - smoothstep(.94, 1., share)) * step(share, grow) * mix(mix(.8, .5, share), mix(.17, .085, min(1., back)), puff);
  // Where the plane flew slowly they lie closer together: thinner there, so the contrail stays even.
  float then = t - age; a *= clamp(1. + (.14 + .08 * sin(.31 * then)) * ROLL * cos(ROLL * then + who * 3.14159265) / SPEED, .3, 1.35);
  // Bright where the sun is on them, dusky in the Earth's shadow, a little pale at the edges like real vapour.
  float day = smoothstep(-.35, .45, dot(normalize(p), sun));
  colour = vec4(mix(tint, vec3(1.), min(1., .06 + .62 * fresh + mix(.5 * pow(seed.z, 6.), .1, puff))) * mix(.62, 1.08, day), a);
}`;
const FRAG = `varying vec4 colour; varying float soft; void main() { float d = length(gl_PointCoord - .5) * 2.; float a = colour.a * mix(1. - smoothstep(.35, 1., d), exp(-d * d * 3.4) * (1. - smoothstep(.7, 1., d)), soft); if (a < .004) discard; gl_FragColor = vec4(colour.rgb * a, a * .55); }`;

export function contrail(who: 0 | 1, tint: number, long: number, sink: number, count: number, sun: Vector3): Points<BufferGeometry, ShaderMaterial> {
  const g = new BufferGeometry(), seed = new Float32Array(count * 4);
  // Any first part of the list lies evenly along the whole contrail (steps of the golden ratio), so a slow phone can draw
  // fewer. The rest is chance, the same at every visit.
  let s = 7 + who; const chance = () => (s = (s * 16807) % 2147483647) / 2147483647;
  for (let i = 0; i < count; i++) seed.set([(i * 0.6180339887498949) % 1, chance(), chance(), chance()], i * 4);
  g.setAttribute("position", new BufferAttribute(new Float32Array(count * 3), 3)); g.setAttribute("seed", new BufferAttribute(seed, 4));
  const m = new ShaderMaterial({ vertexShader: VERT, fragmentShader: FRAG, uniforms: { who: { value: who }, t: { value: 0 }, reach: { value: long }, sink: { value: sink }, wide: { value: Math.max(0.012, sink * 0.24) }, grow: { value: 1 }, px: { value: 1 }, sun: { value: sun }, tint: { value: new Color(tint).convertLinearToSRGB() } }, transparent: true, depthWrite: false, blending: CustomBlending, blendSrc: OneFactor, blendDst: OneMinusSrcAlphaFactor });
  const p = new Points(g, m); p.frustumCulled = false; return p;
}
