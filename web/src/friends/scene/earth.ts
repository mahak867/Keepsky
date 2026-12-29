// The app's satellite Earth (NASA Blue Marble, in the sunlight of this moment, lamps where it is night) as a solid ball
// that planes and contrails can pass behind. The light is worked out as in map/earth.ts.
import { AddEquation, BackSide, CustomBlending, LinearMipmapLinearFilter, Matrix3, Mesh, NoColorSpace, OneFactor, RepeatWrapping, ShaderMaterial, SphereGeometry, Texture, Vector3 } from "three";
import { subsolarPoint } from "../../core/geo";
import { EDITION } from "../../map/earth";

const picture = async (name: string): Promise<Texture> => {
  const r = await fetch(`/data/satellite/${name}.webp?v=${EDITION}`);
  if (!r.ok) throw new Error(name);
  const t = new Texture(await createImageBitmap(await r.blob()));
  t.flipY = false; t.colorSpace = NoColorSpace; t.wrapS = RepeatWrapping; t.minFilter = LinearMipmapLinearFilter; t.anisotropy = 4; t.needsUpdate = true;
  return t;
};
const VERT = "varying vec3 at, eye; void main() { at = normalize(position); vec4 p = modelMatrix * vec4(position, 1.); eye = cameraPosition - p.xyz; gl_Position = projectionMatrix * viewMatrix * p; }";
const LIGHT = "const vec3 SKY = vec3(.42, .68, 1.), DUSK = vec3(.98, .58, .36); vec3 airAt(float up) { return mix(DUSK, SKY, smoothstep(-.08, .2, up)); }";
const GROUND = `varying vec3 at, eye; uniform sampler2D whole, lamps; uniform mat3 turn; uniform vec3 sun, plane[2]; uniform float lit, size;
const float TURN = 6.28318530718;
${LIGHT}
// How much of the sun a plane takes from this place: a soft spot where the line to the sun passes it.
float shadeOf(vec3 p, vec3 n) { vec3 d = p - n; float along = dot(d, sun); return along <= 0. ? 0. : (1. - smoothstep(size * .1, size * .62, length(d - along * sun))) * .62; }
void main() {
  vec3 n = normalize(at), g = turn * n, v = normalize(eye);
  vec2 uv = vec2(atan(g.x, g.z) / TURN + .5, .5 - asin(clamp(g.y, -1., 1.)) * 2. / TURN);
  // The step at the date line would pick the smallest picture and draw a seam: take the slope from the side that has none.
  vec2 other = vec2(fract(uv.x + .5), uv.y);
  vec2 dx = abs(dFdx(uv.x)) < abs(dFdx(other.x)) ? dFdx(uv) : dFdx(other), dy = abs(dFdy(uv.x)) < abs(dFdy(other.x)) ? dFdy(uv) : dFdy(other);
  vec3 c = textureGrad(whole, uv, dx, dy).rgb;
  float up = dot(n, sun), z = max(dot(n, v), 0.), rim = 1. - z, water = smoothstep(.02, .05, c.b - c.r) * (1. - smoothstep(.2, .3, c.r));
  float low = (up - .04) / .075;
  vec3 day = c * (.72 + .62 * pow(max(up, 0.), .7)) * (1. + vec3(.12, -.03, -.16) * exp(-low * low));
  day *= 1. - max(shadeOf(plane[0], n), shadeOf(plane[1], n)) * smoothstep(0., .2, up);
  vec3 night = c * vec3(.1, .135, .22) + vec3(.004, .008, .02);
  vec3 o = mix(night, day, smoothstep(-.07, .2, up));
  float lamp = min(1.1, textureGrad(lamps, uv, dx * .7, dy * .7).r * 1.5) * (1. - smoothstep(-.12, -.01, up)) * smoothstep(.05, .3, z) * lit;
  o += lamp * vec3(1., .72, .4) + lamp * lamp * lamp * vec3(0., .18, .32);
  float shine = max(dot(n, normalize(sun + v)), 0.);
  o += vec3(1., .86, .62) * water * smoothstep(-.02, .25, up) * .16 * pow(shine, 260.);
  o = mix(o, airAt(up), pow(rim, 3.2) * .62 * smoothstep(-.22, .22, up)) + vec3(.04, .072, .136) * pow(rim, 4.);
  gl_FragColor = vec4(min(o, 1.), 1.);
}`;
const AIR = `varying vec3 at, eye; uniform vec3 sun;
${LIGHT}
void main() { vec3 n = normalize(at); float edge = max(dot(n, -normalize(eye)), 0.), up = dot(n, sun); gl_FragColor = vec4(airAt(up), 1.) * min(1., pow(edge, 2.6) * 2.4) * (.12 + .88 * smoothstep(-.3, .3, up)); }`;

export class Ground {
  readonly body: Mesh<SphereGeometry, ShaderMaterial>;
  readonly air: Mesh<SphereGeometry, ShaderMaterial>;
  /** Towards the sun, in the scene. */
  readonly sun = new Vector3(0, 0, 1);
  private fixed = new Vector3();
  private ended = false;

  constructor(secs: number, planeLength: number) {
    const u = { whole: { value: null as Texture | null }, lamps: { value: null as Texture | null }, turn: { value: new Matrix3() }, sun: { value: this.sun }, plane: { value: [new Vector3(), new Vector3()] }, lit: { value: 0 }, size: { value: planeLength } };
    this.body = new Mesh(new SphereGeometry(1, 96, 64), new ShaderMaterial({ vertexShader: VERT, fragmentShader: GROUND, uniforms: u }));
    this.air = new Mesh(new SphereGeometry(1.045, 64, 48), new ShaderMaterial({ vertexShader: VERT, fragmentShader: AIR, uniforms: { sun: { value: this.sun } }, side: BackSide, transparent: true, depthWrite: false, blending: CustomBlending, blendEquation: AddEquation, blendSrc: OneFactor, blendDst: OneFactor }));
    const s = subsolarPoint(secs), f = (s.lat * Math.PI) / 180, l = (s.lon * Math.PI) / 180;
    this.fixed.set(Math.cos(f) * Math.sin(l), Math.sin(f), Math.cos(f) * Math.cos(l));
  }
  async load(): Promise<void> {
    const u = this.body.material.uniforms, put = (name: string, t: Texture) => { if (this.ended) t.dispose(); else u[name]!.value = t; };
    put("whole", await picture("base"));
    // Without the lamps the night side is only dark.
    await picture("lights").then((t) => { put("lamps", t); u["lit"]!.value = 1; }, () => undefined);
  }
  /** Turned so that this longitude faces the viewer, who stands on the z side. */
  face(lon: number, planes: [Vector3, Vector3]): void {
    const l = (lon * Math.PI) / 180, c = Math.cos(l), s = Math.sin(l), u = this.body.material.uniforms;
    (u["turn"]!.value as Matrix3).set(c, 0, s, 0, 1, 0, -s, 0, c);
    this.sun.set(c * this.fixed.x - s * this.fixed.z, this.fixed.y, s * this.fixed.x + c * this.fixed.z);
    const p = u["plane"]!.value as Vector3[]; p[0]!.copy(planes[0]); p[1]!.copy(planes[1]);
  }
  end(): void { this.ended = true; const u = this.body.material.uniforms; (u["whole"]!.value as Texture | null)?.dispose(); (u["lamps"]!.value as Texture | null)?.dispose(); for (const m of [this.body, this.air]) { m.geometry.dispose(); m.material.dispose(); } }
}
