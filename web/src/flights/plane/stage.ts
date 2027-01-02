// A small studio for one plane: soft boxes for long reflections along the body, a polished floor that mirrors it, and
// a soft shadow. Draws only while something moves.
import { Color, DirectionalLight, Fog, Group, Mesh, MeshBasicMaterial, BoxGeometry, PCFShadowMap, PerspectiveCamera, PlaneGeometry, PMREMGenerator, Scene, ShadowMaterial, ACESFilmicToneMapping, Box3, WebGLRenderer, type Object3D, type WebGLRenderTarget } from "three";
import { modelFor } from "../../sky/scene/models";
import { loadModel, paintedCopy } from "../../sky/scene/planes";
import { LONG, LOOKS, rad, REST, softBoxes, standOff } from "./look";

/** The airline's colour, for the tail and engines. Three reads hsl() only with commas in it. */
export const tint = (css: string): number => new Color(css.replace(/^hsl\((\S+) (\S+) (\S+)\)$/, "hsl($1, $2, $3)")).getHex();

/** The studio around the plane, as light and reflections. */
export function studioLight(gl: WebGLRenderer, name: "dark" | "light"): WebGLRenderTarget {
  const studio = new Scene(); studio.background = new Color(LOOKS[name].studio);
  for (const [x, y, z, w, h, d, r, g, b] of softBoxes(name)) { const m = new Mesh(new BoxGeometry(w, h, d), new MeshBasicMaterial({ color: new Color(r, g, b) })); m.position.set(x, y, z); studio.add(m); }
  const pm = new PMREMGenerator(gl), light = pm.fromScene(studio, 0.03); pm.dispose(); return light;
}

export interface Stage { turn(by: number): void; tip(by: number): void; let(speed: number): void; readonly yaw: number; end(): void }

export async function createStage(canvas: HTMLCanvasElement, type: string, o: { look: "dark" | "light"; tail: string; calm: boolean; lost: () => void }): Promise<Stage> {
  const model = await loadModel(modelFor(type)!), look = LOOKS[o.look];
  const gl = new WebGLRenderer({ canvas, antialias: true, powerPreference: "low-power" });
  gl.toneMapping = ACESFilmicToneMapping; gl.shadowMap.enabled = true; gl.shadowMap.type = PCFShadowMap;
  const scene = new Scene(), camera = new PerspectiveCamera(26, 1, 0.5, 90);
  scene.background = new Color(look.ground); scene.fog = new Fog(look.ground, 20, 46);

  const light = studioLight(gl, o.look); scene.environment = light.texture;

  const size = LONG / model.length, plane = new Group(), body = paintedCopy(model, tint(o.tail));
  body.scale.multiplyScalar(size); plane.add(body);
  const low = new Box3().setFromObject(body).min.y, floor = low - 0.55;
  const mirror = new Group(), image: Object3D = body.clone(true); mirror.add(image); mirror.scale.y = -1; mirror.position.y = floor * 2;
  body.traverse((x) => { if (x instanceof Mesh) { x.castShadow = true; x.receiveShadow = true; } });
  const ground = new Mesh(new PlaneGeometry(120, 120), new MeshBasicMaterial({ color: look.ground, transparent: true, opacity: look.floor, toneMapped: false })), shade = new Mesh(new PlaneGeometry(40, 40), new ShadowMaterial({ opacity: look.shadow, color: o.look === "dark" ? 0x000308 : 0x1a2740 }));
  for (const [m, y, order] of [[ground, floor, 1], [shade, floor + 0.01, 2]] as const) { m.rotation.x = -90 * rad; m.position.y = y; m.renderOrder = order; }
  shade.receiveShadow = true;
  const sun = new DirectionalLight(0xfff3e2, look.sun); sun.position.set(3.5, 12, 4.5); sun.castShadow = true; sun.shadow.mapSize.set(1024, 1024); sun.shadow.radius = 7; sun.shadow.normalBias = 0.03;
  Object.assign(sun.shadow.camera, { left: -8, right: 8, top: 8, bottom: -8, near: 2, far: 24 });
  scene.add(plane, mirror, ground, shade, sun);

  let yaw = REST, lift = 13, speed = 0, frame = 0, last = 0, over = false, intro = o.calm ? 1 : 0;
  const draw = (now: number) => {
    frame = 0; if (over) return;
    const dt = Math.min(0.05, last ? (now - last) / 1000 : 0.016); last = now;
    if (intro < 1) intro = Math.min(1, intro + dt / 1.7);
    if (speed) { yaw += speed * dt; speed *= Math.exp(-3.2 * dt); if (Math.abs(speed) < 2) speed = 0; }
    const come = 1 - (1 - intro) ** 4, at = (yaw - (1 - come) * 120) * rad;
    plane.rotation.y = mirror.rotation.y = at;
    const far = standOff(camera.aspect, come);
    camera.position.set(0, Math.sin(lift * rad) * far + floor * 0.4, Math.cos(lift * rad) * far); camera.lookAt(0, floor * 0.42, 0);
    gl.render(scene, camera);
    if (intro < 1 || speed) ask(); else last = 0;
  };
  const ask = () => { if (!frame && !over) frame = requestAnimationFrame(draw); };
  const fit = () => { const w = canvas.clientWidth, h = canvas.clientHeight; if (!w || !h) return; gl.setPixelRatio(Math.min(devicePixelRatio || 1, 2)); gl.setSize(w, h, false); camera.aspect = w / h; camera.updateProjectionMatrix(); draw(performance.now()); };
  const watch = new ResizeObserver(fit); watch.observe(canvas);
  const lost = (e: Event) => { e.preventDefault(); o.lost(); }; canvas.addEventListener("webglcontextlost", lost);
  fit();
  return {
    turn(by) { intro = 1; speed = 0; yaw += by; ask(); },
    tip(by) { lift = Math.max(3, Math.min(62, lift + by)); ask(); },
    let(v) { if (!o.calm) { speed = Math.max(-420, Math.min(420, v)); ask(); } },
    get yaw() { return ((yaw % 360) + 360) % 360; },
    end() { over = true; cancelAnimationFrame(frame); watch.disconnect(); canvas.removeEventListener("webglcontextlost", lost); light.dispose(); gl.dispose(); },
  };
}
