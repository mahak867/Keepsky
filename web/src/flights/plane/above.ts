// The plane from above and a little behind, nose up, with the sun on the side it shines from: for the window side card.
// Drawn over the card's own colour. It moves only while the light comes round, then it is a still picture.
import { DirectionalLight, Group, HemisphereLight, Mesh, PCFShadowMap, PerspectiveCamera, PlaneGeometry, Scene, ShadowMaterial, ACESFilmicToneMapping, Box3, WebGLRenderer } from "three";
import { modelFor } from "../../sky/scene/models";
import { loadModel, paintedCopy } from "../../sky/scene/planes";
import { rad, softBoxes, tint } from "./stage";

const LONG = 10, UP = 58 * rad;
export interface SunFrom { /** The share of the flight with sun on each side, 0 to 1. */ left: number; right: number }

export async function createAbove(canvas: HTMLCanvasElement, type: string, sun: SunFrom, o: { look: "dark" | "light"; tail: string; calm: boolean; lost: () => void }): Promise<{ end(): void }> {
  const model = await loadModel(modelFor(type)!), dark = o.look === "dark";
  const gl = new WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "low-power" });
  gl.toneMapping = ACESFilmicToneMapping; gl.shadowMap.enabled = true; gl.shadowMap.type = PCFShadowMap; gl.setClearAlpha(0);
  const scene = new Scene(), camera = new PerspectiveCamera(22, 1, 1, 80), light = softBoxes(gl, o.look);
  scene.environment = light.texture; scene.environmentIntensity = dark ? 0.32 : 0.62;

  const plane = new Group(), body = paintedCopy(model, tint(o.tail));
  body.scale.multiplyScalar(LONG / model.length); body.rotation.y -= 90 * rad; plane.add(body);
  body.traverse((x) => { if (x instanceof Mesh) { x.castShadow = true; x.receiveShadow = true; } });
  const under = new Mesh(new PlaneGeometry(60, 60), new ShadowMaterial({ opacity: dark ? 0.6 : 0.26, color: dark ? 0x000308 : 0x1a2740 }));
  under.rotation.x = -90 * rad; under.position.y = new Box3().setFromObject(body).min.y - 1.1; under.receiveShadow = true;
  scene.add(plane, under, new HemisphereLight(0xdbe8ff, 0x8a93a3, dark ? 0.35 : 0.8));

  // One sun for each side that gets any. Only the stronger one throws a shadow, away from itself.
  const most = Math.max(sun.left, sun.right), lamp = (share: number, side: -1 | 0 | 1) => {
    const l = new DirectionalLight(0xffd7a0, 4.2 * share), main = side === 0 || (side < 0 ? sun.left >= sun.right : sun.right > sun.left);
    l.userData.side = side; l.castShadow = main;
    if (main) { l.shadow.mapSize.set(1024, 1024); l.shadow.radius = 5; l.shadow.normalBias = 0.03; Object.assign(l.shadow.camera, { left: -11, right: 11, top: 9, bottom: -9, near: 1, far: 34 }); }
    scene.add(l); return l;
  };
  const lamps = most > 0 ? [lamp(sun.left / most, -1), lamp(sun.right / most, 1)] : [lamp(0.7, 0)];

  let frame = 0, start = 0, over = false;
  const draw = (now: number) => {
    frame = 0; if (over) return;
    start ||= now; const t = o.calm ? 1 : Math.min(1, (now - start) / 1500), come = 1 - (1 - t) ** 3;
    // The sun rises from under the wing to where it stands, and the plane leans a little towards it.
    for (const l of lamps) { const s = l.userData.side as number, high = (8 + 26 * come) * rad; l.position.set(s * Math.cos(high) * 16, Math.sin(high) * 16 + (s ? 0 : 8), s ? -2.5 : -6); }
    plane.rotation.z = (sun.left - sun.right) / (most || 1) * 9 * come * rad;
    gl.render(scene, camera);
    if (t < 1) frame = requestAnimationFrame(draw);
  };
  const fit = () => {
    const w = canvas.clientWidth, h = canvas.clientHeight; if (!w || !h || over) return;
    gl.setPixelRatio(Math.min(devicePixelRatio || 1, 2)); gl.setSize(w, h, false); camera.aspect = w / h;
    const far = Math.max(5.1, 5.6 / camera.aspect) / Math.tan((camera.fov / 2) * rad);
    camera.position.set(0, Math.sin(UP) * far, Math.cos(UP) * far); camera.lookAt(0, -0.2, 0.1); camera.updateProjectionMatrix();
    cancelAnimationFrame(frame); draw(performance.now());
  };
  const watch = new ResizeObserver(fit); watch.observe(canvas);
  const lost = (e: Event) => { e.preventDefault(); o.lost(); }; canvas.addEventListener("webglcontextlost", lost);
  fit();
  return { end() { over = true; cancelAnimationFrame(frame); watch.disconnect(); canvas.removeEventListener("webglcontextlost", lost); light.dispose(); gl.dispose(); } };
}
