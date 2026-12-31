// The phone: built from plain geometry and lit by its own soft boxes. The screens are real pictures of the app.
import { AdditiveBlending, Color, DirectionalLight, ExtrudeGeometry, Group, LinearFilter, LinearMipmapLinearFilter, type Material, Mesh, MeshBasicMaterial, MeshPhysicalMaterial, NoColorSpace, PerspectiveCamera, PMREMGenerator, BoxGeometry, Scene, ShaderMaterial, Shape, ShapeGeometry, Texture, Vector2, Vector4, WebGLRenderer } from "three";

export type ScreenName = "flights" | "window" | "side" | "passport" | "year";
export const SCREENS: ScreenName[] = ["flights", "window", "side", "passport", "year"];
export type Phone = ReturnType<typeof createPhone>;
export type Sky = "sunrise" | "day" | "night";
type RGB = [number, number, number];
/** What each sky throws on the phone: the dark behind, light from the left, above, the right edge, the front and below, then the sun or moon and its strength. */
const LIGHT: Record<Sky, { room: RGB[]; sun: RGB; from: RGB; power: number }> = {
  sunrise: { room: [[0.02, 0.025, 0.05], [38, 17, 5], [1.8, 3, 6.5], [4, 6, 11], [0.9, 0.8, 1], [1.4, 0.7, 0.7]], sun: [1, 0.52, 0.24], from: [-6, 0.8, 0.4], power: 9 },
  day: { room: [[0.1, 0.18, 0.3], [8, 9, 10], [11, 13, 16], [7, 9, 12], [1.4, 1.5, 1.7], [2.2, 3.6, 5]], sun: [1, 0.96, 0.9], from: [-4, 5, 2], power: 2.6 },
  night: { room: [[0.004, 0.007, 0.016], [2.6, 3.6, 6], [1.6, 2.4, 4.6], [3.4, 4.6, 7.5], [0.25, 0.3, 0.45], [0.2, 0.3, 0.6]], sun: [0.62, 0.74, 1], from: [-5, 3, -1], power: 0.9 },
};

const W = 1, H = 2.092, D = 0.108, SW = 0.944, SH = (SW * 2868) / 1320, PX = SW / 1320;
/** The card that lifts off each screen, in the picture's own pixels: x, y, width, height, corner. */
const CARDS: Record<ScreenName, [number, number, number, number, number]> = { flights: [49, 1907, 1222, 405, 72], window: [234, 272, 850, 1070, 320], side: [99, 974, 1122, 563, 50], passport: [49, 732, 1222, 848, 72], year: [0, 0, 1320, 100, 1] };

function rounded(w: number, h: number, r: number): Shape {
  const s = new Shape(), x = -w / 2, y = -h / 2, k = r * 0.35; // a little fuller than a quarter circle, like the real thing
  s.moveTo(x + r, y); s.lineTo(x + w - r, y); s.bezierCurveTo(x + w - k, y, x + w, y + k, x + w, y + r); s.lineTo(x + w, y + h - r); s.bezierCurveTo(x + w, y + h - k, x + w - k, y + h, x + w - r, y + h);
  s.lineTo(x + r, y + h); s.bezierCurveTo(x + k, y + h, x, y + h - k, x, y + h - r); s.lineTo(x, y + r); s.bezierCurveTo(x, y + k, x + k, y, x + r, y); return s;
}
const SCREEN = { vertexShader: "varying vec2 p; void main() { p = position.xy; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }",
  fragmentShader: "uniform sampler2D a, b; uniform float t, o; uniform vec2 size; uniform vec4 at; varying vec2 p; void main() { vec2 uv = at.xy + (p / size + 0.5) * at.zw; gl_FragColor = vec4(mix(texture2D(a, uv).rgb, texture2D(b, uv).rgb, t), o); }" };

export function createPhone(canvas: HTMLCanvasElement, bitmaps: Record<ScreenName, ImageBitmap>) {
  const gl = new WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "high-performance" });
  const scene = new Scene(), camera = new PerspectiveCamera(28, 1, 0.1, 40); camera.position.z = 8;

  // The sky as the phone sees it: one tall light to the left, a wide one above, a thin one on the right edge.
  const studio = new Scene(), dark = new Color(); studio.background = dark;
  const box = (x: number, y: number, z: number, w: number, h: number, d: number) => { const m = new MeshBasicMaterial(), b = new Mesh(new BoxGeometry(w, h, d), m); b.position.set(x, y, z); studio.add(b); return m.color; };
  const room = [dark, box(-6, 1, 3, 0.2, 9, 3), box(0, 7, 2, 9, 0.2, 3), box(6.5, 0, -1, 0.2, 8, 1.2), box(3.5, 2, 8, 1.6, 5, 0.2), box(-1, -7, 1, 7, 0.2, 2)];
  const pm = new PMREMGenerator(gl), sun = new DirectionalLight(); scene.add(sun);
  // Each sky's reflections are drawn once and kept. Drawing them again while the page scrolls made it stutter, and half the usual size is plenty for lights this soft.
  const kept: Partial<Record<Sky, Texture>> = {}; let shine: MeshPhysicalMaterial | undefined;
  const reflections = (s: Sky) => (kept[s] ??= (room.forEach((c, i) => { c.setRGB(...LIGHT[s].room[i]!); }), pm.fromScene(studio, 0.025, 0.1, 100, { size: 128 }).texture));
  /** Lights the phone as one sky turns into another; `mix` runs from 0 to 1. The reflections dim, change over halfway and come back. */
  function light(from: Sky, to: Sky, mix: number) {
    const a = LIGHT[from], b = LIGHT[to], at = (x: RGB, y: RGB) => x.map((v, i) => v + (y[i]! - v) * mix) as RGB, env = reflections(mix < 0.5 ? from : to), dim = from === to ? 1 : 0.35 + 0.65 * Math.abs(1 - 2 * mix);
    sun.color.setRGB(...at(a.sun, b.sun)); sun.position.set(...at(a.from, b.from)); sun.intensity = a.power + (b.power - a.power) * mix;
    scene.environment = env; scene.environmentIntensity = dim; if (shine) { shine.envMap = env; shine.envMapIntensity = 0.16 * dim; }
  }
  light("sunrise", "sunrise", 0);

  const phone = new Group(); scene.add(phone);
  const metal = new MeshPhysicalMaterial({ color: 0x4a4b50, metalness: 1, roughness: 0.3, clearcoat: 0.25, clearcoatRoughness: 0.3 });
  const bevel = 0.02, body = new ExtrudeGeometry(rounded(W - bevel * 2, H - bevel * 2, 0.2), { depth: D - bevel * 2, bevelThickness: bevel, bevelSize: bevel, bevelSegments: 6, curveSegments: 28 }); body.translate(0, 0, -(D - bevel * 2) / 2);
  phone.add(new Mesh(body, metal));
  const side = (x: number, y: number, h: number) => { const g = new ExtrudeGeometry(rounded(0.034, h, 0.016), { depth: 0.004, bevelThickness: 0.004, bevelSize: 0.004, bevelSegments: 3 }), m = new Mesh(g, metal); m.rotation.y = x > 0 ? Math.PI / 2 : -Math.PI / 2; m.position.set(x, y, 0); phone.add(m); };
  side(W / 2, 0.36, 0.31); side(-W / 2, 0.44, 0.19); side(-W / 2, 0.2, 0.19); side(-W / 2, 0.68, 0.1);
  const flat = <M extends Material>(w: number, h: number, r: number, z: number, m: M) => { const x = new Mesh(new ShapeGeometry(rounded(w, h, r), 28), m); x.position.z = D / 2 + z; phone.add(x); return x; };
  flat(W - 0.022, H - 0.022, 0.205, 0.0006, new MeshPhysicalMaterial({ color: 0x030304, roughness: 0.18, clearcoat: 1, clearcoatRoughness: 0.05 }));

  const maps = Object.fromEntries(Object.entries(bitmaps).map(([k, b]) => { const t = new Texture(b); t.colorSpace = NoColorSpace; t.flipY = false; t.generateMipmaps = true; t.minFilter = LinearMipmapLinearFilter; t.magFilter = LinearFilter; t.anisotropy = gl.capabilities.getMaxAnisotropy(); t.needsUpdate = true; gl.initTexture(t); return [k, t]; })) as Record<ScreenName, Texture>;
  const make = (w: number, h: number, r: number, z: number) => flat(w, h, r, z, new ShaderMaterial({ ...SCREEN, transparent: true, uniforms: { a: { value: maps.flights }, b: { value: maps.flights }, t: { value: 0 }, o: { value: 1 }, size: { value: new Vector2(w, h) }, at: { value: new Vector4(0, 0, 1, 1) } } }));
  const screen = make(SW, SH, 0.18, 0.0012);
  flat(0.3, 0.088, 0.044, 0.0018, new MeshBasicMaterial({ color: 0x000000 })).position.y = SH / 2 - 0.088;
  const glass = flat(W - 0.022, H - 0.022, 0.205, 0.0024, shine = new MeshPhysicalMaterial({ color: 0x000000, roughness: 0.06, clearcoat: 1, clearcoatRoughness: 0.03, envMap: scene.environment, envMapIntensity: 0.16, blending: AdditiveBlending, transparent: true, depthWrite: false }));

  // Each screen"s card, and the shade it casts when it comes up.
  const shade = flat(1, 1, 0.01, 0.003, new ShaderMaterial({ transparent: true, depthWrite: false, uniforms: { half_: { value: new Vector2() }, o: { value: 0 } }, vertexShader: "varying vec2 p; void main() { p = position.xy * 3.0; gl_Position = projectionMatrix * modelViewMatrix * vec4(position.xy * 3.0, position.z, 1.0); }", fragmentShader: "uniform vec2 half_; uniform float o; varying vec2 p; void main() { vec2 q = abs(p) - half_ + 0.05; float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.05; gl_FragColor = vec4(0.0, 0.0, 0.0, o * (1.0 - smoothstep(-0.12, 0.16, d))); }" }));
  const lifts = Object.fromEntries(SCREENS.map((k) => { const [x, y, w, h, r] = CARDS[k], m = make(w * PX, h * PX, r * PX, 0.004), u = m.material.uniforms; u.a!.value = u.b!.value = maps[k]; u.at!.value.set(x / 1320, 1 - (y + h) / 2868, w / 1320, h / 2868); m.position.x = (x + w / 2 - 660) * PX; m.position.y = SH / 2 - (y + h / 2) * PX; m.visible = false; m.userData = { x: m.position.x, y: m.position.y, w: w * PX, h: h * PX }; return [k, m]; })) as Record<ScreenName, ReturnType<typeof make>>;

  const pose = { x: 0, y: 0, s: 1, rx: 0, ry: 0, rz: 0, lift: 0 }, enter = { y: 0, ry: 0, o: 1 }, lean = { x: 0, y: 0 };
  const view: { from: ScreenName; to: ScreenName; t: number } = { from: "flights", to: "flights", t: 1 };
  // A device that takes long to draw the phone gets it with fewer dots, so the page still answers. Asked once, on its first frames.
  let asked = false, dots = 1, tries = 0, best = Infinity;
  const dot = new Uint8Array(4);
  function size() { const w = canvas.clientWidth, h = canvas.clientHeight; gl.setPixelRatio(Math.min(devicePixelRatio || 1, 2) * dots); gl.setSize(w, h, false); camera.aspect = w / h; camera.updateProjectionMatrix(); }
  function paint() {
    asked = false;
    // Keeps its place on wide and narrow windows alike.
    const fit = Math.min(1, Math.max(0.72, camera.aspect / 1.45)), px = innerWidth > 700 ? fit : innerHeight < 720 ? 0.8 : 1;
    phone.position.set(pose.x * (innerWidth > 700 ? camera.aspect / 1.6 : 1), pose.y + enter.y, 0); phone.scale.setScalar(pose.s * px);
    phone.rotation.set(pose.rx + lean.y, pose.ry + enter.ry + lean.x, pose.rz); canvas.style.opacity = String(enter.o);
    const u = screen.material.uniforms; u.a!.value = maps[view.from]; u.b!.value = maps[view.to]; u.t!.value = view.t;
    const now = view.to, up = pose.lift * view.t;
    for (const k of SCREENS) { const m = lifts[k]; m.visible = k === now && up > 0.002; if (!m.visible) continue; const { x, y, w, h } = m.userData as { x: number; y: number; w: number; h: number }; m.position.set(x * (1 - up) + 0.02 * up, y + 0.05 * up, D / 2 + 0.004 + 0.3 * up); m.scale.setScalar(1 + 0.13 * up); shade.position.set(x, y - 0.03 * up, D / 2 + 0.003); shade.material.uniforms.half_!.value.set(w / 2, h / 2); shade.material.uniforms.o!.value = up * 0.75; }
    shade.visible = up > 0.002; glass.material.opacity = 1;
    const t = performance.now(); gl.render(scene, camera);
    // The first two frames also prepare things; reading a dot back waits until the drawing is really done.
    if (tries < 5 && ++tries > 2) { const c = gl.getContext(); c.readPixels(0, 0, 1, 1, c.RGBA, c.UNSIGNED_BYTE, dot); best = Math.min(best, performance.now() - t); if (tries === 5 && best > 40) { dots = 0.55; size(); gl.render(scene, camera); } }
  }
  const draw = () => { if (!asked) { asked = true; requestAnimationFrame(paint); } };
  size();
  return { pose, view, enter, lean, draw, size, light, reflections, gl };
}
