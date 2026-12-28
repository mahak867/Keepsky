// The comparison in 3D: the real Earth, and two planes that chase each other round it with their distance behind them.
import { Color, DirectionalLight, Group, HemisphereLight, Matrix4, Mesh, type MeshPhysicalMaterial, NeutralToneMapping, type Object3D, PerspectiveCamera, PMREMGenerator, Scene, Vector3, WebGLRenderer, type WebGLRenderTarget } from "three";
import { RoomEnvironment } from "three/addons/environments/RoomEnvironment.js";
import { loadModel, paintedCopy } from "../../sky/scene/planes";
import { Ground } from "./earth";
import { contrail } from "./particles";
import { lengths, placeAt, sinkFor } from "./path";

const PINK = 0xff3fae, BLUE = 0x35c8ff;
/** The longitude that faces the viewer first, and how many degrees a second the Earth turns under the planes. */
const LON = 78, DRIFT = 2.2, LEAN = (19 * Math.PI) / 180, TIP = (-10 * Math.PI) / 180, /** Where in their course they start: at the left edge, about to pass in front. */ FROM = 57.3;
/** The moment shown when nothing may move, or can: both planes in front of the Earth. */
export const STILL = 1.9;
const WHITE = new Color(0xffffff), UP = new Vector3(0, 1, 0);
/** The whole plane in its person's colour, as lacquered metal: at this size a coloured tail alone can't be told apart. */
function painted(o: Object3D, tint: number): Object3D {
  const how: Record<string, [white: number, metal: number, rough: number]> = { paint: [0.1, 0.5, 0.3], belly: [0.03, 0.6, 0.34], wing: [0.3, 0.65, 0.32], stab: [0.06, 0.55, 0.3], livery: [0, 0.5, 0.26] };
  o.traverse((x) => {
    if (!(x instanceof Mesh)) return;
    const mat = x.material as MeshPhysicalMaterial, h = how[mat.name];
    if (!h) return;
    const own = mat.clone(); own.color.setHex(tint).lerp(WHITE, h[0]); own.metalness = h[1]; own.roughness = h[2]; if (own.isMeshPhysicalMaterial) { own.clearcoat = 0.8; own.clearcoatRoughness = 0.12; } x.material = own;
  });
  return o;
}

export class Globe {
  private gl: WebGLRenderer; private scene = new Scene(); private cam = new PerspectiveCamera(22, 2, 1, 60);
  private ground: Ground; private planes: [Group, Group] = [new Group(), new Group()]; private trails: ReturnType<typeof contrail>[] = []; private small = Math.min(innerWidth, innerHeight) < 600;
  private sun = new DirectionalLight(0xfff0d8, 2.3); private env: WebGLRenderTarget; private at: [Vector3, Vector3] = [new Vector3(), new Vector3()];
  private t = 0; private was = 0; private frame = 0; private running = false; private spin = 0; private opened = 0; private big: number; private ended = false; private slow = 0; private tall = 1; private seen = 0; private share = 1; private spent = 0; private held = false;
  private a = new Vector3(); private b = new Vector3(); private f = new Vector3(); private u = new Vector3(); private r = new Vector3(); private m = new Matrix4();

  /** Throws where there is no WebGL 2; `lost` is called when the graphics chip takes it away. */
  constructor(canvas: HTMLCanvasElement, laps: [number, number], secs: number, lost: () => void) {
    this.gl = new WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "low-power" });
    canvas.addEventListener("webglcontextlost", (e) => { if (this.ended) return; e.preventDefault(); this.pause(); lost(); }, { once: true });
    this.gl.toneMapping = NeutralToneMapping; this.gl.toneMappingExposure = 1.02; this.gl.setClearColor(0, 0);
    this.big = this.small ? 0.4 : 0.34;
    this.ground = new Ground(secs, this.big);
    const pm = new PMREMGenerator(this.gl), room = new RoomEnvironment(); this.env = pm.fromScene(room, 0.03); room.dispose(); pm.dispose();
    this.scene.environment = this.env.texture; this.scene.environmentIntensity = 0.55;
    this.scene.add(this.ground.air, this.ground.body, ...this.planes, this.sun, new HemisphereLight(0xbcd6ff, 0x17335c, 0.4));
    this.fly(laps);
  }
  /** Other distances, such as one year's: the contrails grow anew, and the Earth and the planes stay as they are. */
  fly(laps: [number, number]): void {
    this.clear();
    // Enough to look like a cloud, few enough for a phone: at most 36,000 on a phone and 90,000 on a computer.
    const each = this.small ? 8_000 : 15_000, most = this.small ? 18_000 : 45_000, long = lengths(laps), sink = sinkFor(Math.max(...long));
    this.trails = long.map((l, who) => contrail(who as 0 | 1, who ? BLUE : PINK, l, sink, Math.round(Math.min(most, Math.max(700, (l / (Math.PI * 2)) * each))), this.ground.sun));
    this.scene.add(...this.trails); this.opened = this.held ? 1 : 0; this.dots();
  }
  private clear(): void { for (const p of this.trails) { p.removeFromParent(); p.geometry.dispose(); p.material.dispose(); } this.trails = []; }
  /** How large a particle is drawn, and what share of them: both follow the picture's size and what this phone can do. */
  private dots(): void {
    const px = (this.tall * this.gl.getPixelRatio()) / (2 * Math.tan((this.cam.fov * Math.PI) / 360));
    for (const p of this.trails) { p.material.uniforms["px"]!.value = px; p.geometry.setDrawRange(0, Math.round(p.geometry.getAttribute("seed").count * this.share)); }
  }
  async load(): Promise<void> {
    const [m] = await Promise.all([loadModel("B789"), this.ground.load()]);
    this.planes.forEach((g, who) => { const o = painted(paintedCopy(m, who ? BLUE : PINK), who ? BLUE : PINK); o.scale.setScalar(this.big / m.length); g.add(o); });
  }
  size(w: number, h: number): void {
    this.tall = h;
    this.gl.setPixelRatio(Math.min(this.share < 1 ? 1.25 : 2, devicePixelRatio || 1)); this.gl.setSize(w, h, false);
    // The planes' whole course fits: at the sides on a narrow card, above and below on a wide one.
    const tall = Math.tan((this.cam.fov * Math.PI) / 360), wide = tall * (w / h), far = Math.max(2.05 / wide, 1.32 / tall);
    this.cam.aspect = w / h; this.cam.position.set(0, Math.sin(LEAN) * far, Math.cos(LEAN) * far); this.cam.up.set(Math.sin(TIP), Math.cos(TIP), 0); this.cam.lookAt(0, 0, 0); this.cam.updateProjectionMatrix();
    this.dots();
    if (!this.running) this.draw();
  }
  /** Turned by a finger or the mouse, in degrees. */
  turn(by: number): void { this.spin += by; if (!this.running) this.draw(); }
  still(t: number): void { this.pause(); this.t = t; this.opened = 1; this.draw(); }
  play(): void {
    if (this.running) return;
    if (this.held) { this.opened = 1; this.draw(); return; }
    this.running = true; this.was = performance.now();
    const go = (now: number) => {
      if (!this.running) return;
      const gap = Math.max(0, now - this.was), passed = Math.min(0.05, gap / 1000); this.was = now; this.ease(gap); this.t += passed; this.opened = Math.min(1, this.opened + passed / 2.4);
      if (this.held) { this.pause(); this.opened = 1; this.t = STILL; }
      this.draw(); if (this.running) this.frame = requestAnimationFrame(go);
    };
    this.frame = requestAnimationFrame(go);
  }
  /** Too much for this phone or computer: half the particles and a coarser picture, once, then half again. Where even
   *  that crawls (3D worked out without a graphics chip) it stops as a picture, so the rest of the page stays quick. */
  private ease(gap: number): void {
    this.seen++; this.spent += gap; if (gap > 26) this.slow++;
    if (this.seen < 90 && (this.spent < 1500 || this.seen < 5)) return;
    if (this.slow > this.seen * 0.66) {
      if (this.share > 0.3) { this.share /= 2; this.gl.setPixelRatio(Math.min(1.25, this.gl.getPixelRatio())); this.dots(); }
      else if (this.spent / this.seen > 90) this.held = true;
    }
    this.seen = this.slow = this.spent = 0;
  }
  pause(): void { this.running = false; cancelAnimationFrame(this.frame); }
  private pose(who: 0 | 1): void {
    const g = this.planes[who], p = this.at[who], t = this.t + FROM, d = 0.06;
    placeAt(who, t, p); placeAt(who, t + d, this.a); placeAt(who, t - d, this.b);
    this.f.subVectors(this.a, this.b).normalize();
    // It leans into its turns: up is away from the Earth, pulled towards where the course bends.
    this.u.copy(this.a).add(this.b).addScaledVector(p, -2).divideScalar(d * d).multiplyScalar(1.5).add(this.b.copy(p).normalize().multiplyScalar(0.55)).addScaledVector(UP, 0.45);
    // The models point their nose along -x and their fin along y.
    this.r.crossVectors(this.f, this.u).normalize(); this.u.crossVectors(this.r, this.f);
    this.m.makeBasis(this.f.negate(), this.u, this.r.negate()); g.setRotationFromMatrix(this.m); g.position.copy(p);
  }
  private draw(): void {
    if (this.ended) return;
    this.pose(0); this.pose(1);
    this.ground.face(LON - this.t * DRIFT - this.spin, this.at);
    this.sun.position.copy(this.ground.sun).multiplyScalar(10).add(this.a.set(0, 4, 5));
    const grown = 1 - (1 - this.opened) ** 3;
    for (const p of this.trails) { p.material.uniforms["t"]!.value = this.t + FROM; p.material.uniforms["grow"]!.value = grown; }
    this.gl.render(this.scene, this.cam);
  }
  end(): void { this.ended = true; this.pause(); this.ground.end(); this.env.dispose(); this.clear(); this.gl.dispose(); this.gl.forceContextLoss(); }
}
