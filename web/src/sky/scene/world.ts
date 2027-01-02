// The sky over a place as you would see it from high up: real satellite land, and each plane at its true height above it,
// lit by the real sun. Drawn only when something changes.
import { Pace, Rest } from "./pace";
import {
  AdditiveBlending, CanvasTexture, Points, NeutralToneMapping, AmbientLight, BufferAttribute, BufferGeometry, ClampToEdgeWrapping, Color, DataTexture, DirectionalLight, DoubleSide, FrontSide, Group, HemisphereLight, InstancedMesh, LinearFilter, LinearMipmapLinearFilter,
  LinearSRGBColorSpace, Matrix4, Mesh, MeshBasicMaterial, OrthographicCamera, PerspectiveCamera, PlaneGeometry, PMREMGenerator, RepeatWrapping, RGBAFormat, Scene, ShaderMaterial, SphereGeometry, SRGBColorSpace, TextureLoader, UnsignedByteType, Vector2, Vector3, WebGLRenderer, WebGLRenderTarget, type Object3D, type Texture,
} from "three";
import { cloud, curtain, dome, lamp, land, ribbon, shadow } from "./glsl";
import { lightFor } from "./light";
import { cutOut, lampsOut } from "./anywhere";
import { softNoise } from "./noise";
import { Pane } from "./pane";
import { pictures, pose } from "./pictures";
import { loadModel, paintedCopy, type Model } from "./planes";
import { CLOUDS, DEG, HALF, INNER } from "./reach";
import { fovOf, Stand, type Craft, type Pack, type Seen, type Shot } from "./stand";

export type { Craft, Pack, Seen, Shot } from "./stand";
const pixel = (t: Texture, srgb: boolean, fine = 8) => { t.colorSpace = srgb ? SRGBColorSpace : LinearSRGBColorSpace; t.wrapS = t.wrapT = ClampToEdgeWrapping; t.anisotropy = fine; t.generateMipmaps = true; t.minFilter = LinearMipmapLinearFilter; return t; };

/** The soft noise as a picture for the graphics card. */
function noisePicture(n = 256): DataTexture {
  const t = new DataTexture(softNoise(n), n, n, RGBAFormat, UnsignedByteType); t.wrapS = t.wrapT = RepeatWrapping; t.minFilter = LinearMipmapLinearFilter; t.magFilter = LinearFilter; t.generateMipmaps = true; t.needsUpdate = true;
  return t;
}
interface Line { mesh: Mesh; mat: ShaderMaterial }
interface Flying { spec: Craft; body: Group; shade: Mesh; shadeMat: ShaderMaterial; trail: Line; drop: Line; model: string | null; length: number; reach: number; loaded: boolean; lamps?: Points }

export class World extends Stand {
  private small = new Scene(); private smallCam = new PerspectiveCamera(14, 300 / 176, 1, 9000); private smallSun = new DirectionalLight(0xfff1e0, 2.6); private smallSky = new HemisphereLight(0xffffff, 0x8a93a6, 1.5);
  private gl: WebGLRenderer; private scene = new Scene(); private crafts = new Map<string, Flying>(); private shapes = new Map<string, Texture>();
  private u; private sun = new DirectionalLight(0xffffff, 3); private sky = new HemisphereLight(0xffffff, 0x334433, 1); private clouds: Mesh; private curtains: InstancedMesh; private dome: Mesh; private pm: PMREMGenerator; private env: WebGLRenderTarget | null = null; private envFor = "";
  private shot: Shot = { sun: { bearing: 180, up: 45 }, rain: 0, cloud: 0.3, wind: { from: 240, kmh: 18 } }; private frame = 0; private last = 0; private ended = false;
  // Rain only: the picture goes to `whole` first, then through the glass.
  private whole: WebGLRenderTarget | null = null; private pane: Pane;
  /** Which way is down on the glass. */ get lean() { return this.pane.lean; } set lean(to) { this.pane.lean = to; }
  constructor(canvas: HTMLCanvasElement, private pack: Pack, protected override calm: boolean, private ready: () => void, private tooSlow: () => void = () => {}, /** Starts with a picture now and then, not a moving one. */ gentle = false, /** The person asked for it, however slow. */ private insist = false) {
    super(); this.gl = new WebGLRenderer({ canvas, antialias: !gentle, alpha: true, powerPreference: "high-performance" });
    // Asking whether each shader is right holds the whole page up until it is made.
    this.gl.debug.checkShaderErrors = import.meta.env.DEV;
    this.gl.toneMapping = NeutralToneMapping; this.gl.toneMappingExposure = 1.02; this.pm = new PMREMGenerator(this.gl);
    const noise = noisePicture(), blank = new DataTexture(new Uint8Array([60, 66, 62, 255]), 1, 1); blank.needsUpdate = true; const flat0 = new DataTexture(new Uint8Array([0, 0, 0, 255]), 1, 1); flat0.needsUpdate = true;
    this.u = {
      noise: { value: noise as Texture }, zenith: { value: new Color() }, horizon: { value: new Color() }, sunColour: { value: new Color() }, sunAt: { value: new Vector3(0, 1, 0) }, power: { value: 1 }, rain: { value: 0 }, fog: { value: 0 }, fill: { value: 1 }, ground: { value: 1 }, cover: { value: 0.3 }, time: { value: 0 }, wind: { value: new Vector2() },
      far_: { value: blank as Texture }, near_: { value: blank as Texture }, high: { value: flat0 as Texture }, half_: { value: HALF }, inner: { value: INNER }, top: { value: pack.top }, shift: { value: new Vector2(...(pack.shift ?? [0, 0])) }, soft: { value: pack.world ? 1 : 0 }, lamps: { value: flat0 as Texture }, night: { value: 0 }, dpr: { value: 1 },
    };
    const u = this.u; this.smallSun.position.set(-0.7, 0.9, 0.8); this.small.add(this.smallSun, this.smallSky);
    this.dome = new Mesh(new SphereGeometry(1, 40, 24), new ShaderMaterial({ vertexShader: dome.vertex, fragmentShader: dome.fragment, uniforms: u, side: DoubleSide, depthWrite: false })); this.dome.frustumCulled = false; this.dome.renderOrder = -9;
    const floor = new PlaneGeometry(HALF * 2, HALF * 2, 200, 200).rotateX(-Math.PI / 2), ground = new Mesh(floor, new ShaderMaterial({ vertexShader: land.vertex, fragmentShader: land.fragment, uniforms: u })); ground.frustumCulled = false;
    this.clouds = new Mesh(this.sheets(), new ShaderMaterial({ vertexShader: cloud.vertex, fragmentShader: cloud.fragment, uniforms: { ...u, half_: { value: CLOUDS }, base: { value: 1.5 }, thick: { value: 1.9 } }, transparent: true, depthWrite: false, side: DoubleSide })); this.clouds.frustumCulled = false; this.clouds.renderOrder = 4;
    const n = 90, c = new PlaneGeometry(1, 1), cm = new ShaderMaterial({ vertexShader: curtain.vertex, fragmentShader: curtain.fragment, uniforms: { ...u, half_: { value: CLOUDS } }, transparent: true, depthWrite: false, side: DoubleSide });
    this.curtains = new InstancedMesh(c, cm, n); this.curtains.frustumCulled = false; this.curtains.renderOrder = 3; this.curtains.visible = false;
    this.scene.add(this.dome, ground, this.clouds, this.curtains, this.sun, this.sky, new AmbientLight(0xffffff, 0.05));
    this.pane = new Pane(this.gl, false); this.pane.u.time = u.time; this.pane.u.rain = u.rain; if (gentle) this.settle(); this.pane.u.still.value = this.calm ? 1 : 0;
    const load = new TextureLoader(), get = (url: string, put: (t: Texture) => void) => load.loadAsync(url).then((t) => { put(t); this.ask(); });
    const { far, near, high, world } = pack;
    void Promise.all(world ? [cutOut(world, HALF).then((c) => { if (this.ended) return; u.far_.value = u.near_.value = pixel(new CanvasTexture(c), true); u.inner.value = 0.001; this.ask(); })]
      : far && near && high ? [get(far, (t) => { u.far_.value = pixel(t, true, this.rest ? 1 : 8); }), get(near, (t) => { u.near_.value = pixel(t, true, this.rest ? 1 : 8); }), get(high, (t) => { u.high.value = pixel(t, false); })] : []).then(() => this.ready(), () => this.ready());
    canvas.addEventListener("webglcontextrestored", () => this.ask());
  }
  private sheets(count = 11): BufferGeometry {
    const at: number[] = [], layer: number[] = [], ix: number[] = [];
    for (let i = 0; i < count; i++) { const o = at.length / 3; for (const [x, z] of [[-1, -1], [1, -1], [1, 1], [-1, 1]] as const) { at.push(x * CLOUDS, 0, z * CLOUDS); layer.push(i / (count - 1)); } ix.push(o, o + 1, o + 2, o, o + 2, o + 3); }
    const g = new BufferGeometry(); g.setAttribute("position", new BufferAttribute(new Float32Array(at), 3)); g.setAttribute("layer", new BufferAttribute(new Float32Array(layer), 1)); g.setIndex(ix); return g;
  }
  private line(colour: number, width: number, order: number): Line {
    const mat = new ShaderMaterial({ vertexShader: ribbon.vertex, fragmentShader: ribbon.fragment, uniforms: { colour: { value: new Color(colour) }, strength: { value: 1 }, width: { value: width }, screen: { value: this.size } }, transparent: true, depthWrite: false, side: DoubleSide });
    const mesh = new Mesh(new BufferGeometry(), mat); mesh.frustumCulled = false; mesh.renderOrder = order; this.scene.add(mesh); return { mesh, mat };
  }
  private draw(l: Line, pts: [number, number, number][], shade: (t: number) => number): void {
    const n = pts.length, g = l.mesh.geometry; l.mesh.visible = n > 1; if (n < 2) return;
    const p = new Float32Array(n * 6), x = new Float32Array(n * 6), e = new Float32Array(n * 4), s = new Float32Array(n * 2), ix: number[] = [];
    for (let i = 0; i < n; i++) { const a = pts[i]!, last = i === n - 1, b = last ? pts[i - 1]! : pts[i + 1]!; for (const k of [0, 1]) { p.set(a, (i * 2 + k) * 3); x.set(b, (i * 2 + k) * 3); e.set([k ? 1 : -1, last ? -1 : 1], (i * 2 + k) * 2); s[i * 2 + k] = shade(i / (n - 1)); } if (!last) ix.push(i * 2, i * 2 + 1, i * 2 + 2, i * 2 + 1, i * 2 + 3, i * 2 + 2); }
    g.setAttribute("position", new BufferAttribute(p, 3)); g.setAttribute("next", new BufferAttribute(x, 3)); g.setAttribute("edge", new BufferAttribute(e, 2)); g.setAttribute("shade", new BufferAttribute(s, 1)); g.setIndex(ix);
  }
  resize(w: number, h: number): void {
    if (!w || !h) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1) * (this.rest ? this.rest.sharp : this.calm ? 1 : this.pace.sharp); this.gl.setPixelRatio(dpr); this.gl.setSize(w, h, false); this.size.set(w, h); this.u.dpr.value = dpr;
    this.camera.aspect = w / h; this.camera.fov = fovOf(w, h); this.whole?.dispose(); this.whole = null; this.pane.resize(w, h); if (this.waiting) this.missed = "blank"; else this.now();
  }
  set(shot: Shot): void {
    const s = this.shot = shot, a = s.sun.bearing * DEG, e = Math.max(s.sun.up, 1.5) * DEG, fog = s.kind === "fog" ? 1 : 0, l = lightFor(s.sun.up, Math.max(s.rain, fog * 0.45)), u = this.u; u.fog.value = fog; this.pane.u.flakes.value = s.kind === "snow" ? 1 : 0;
    u.sunAt.value.set(Math.sin(a) * Math.cos(e), Math.sin(e), -Math.cos(a) * Math.cos(e));
    u.zenith.value.setRGB(...l.zenith); u.horizon.value.setRGB(...l.horizon); u.sunColour.value.setRGB(...l.sun); u.power.value = l.power; u.fill.value = l.fill; u.ground.value = l.ground; u.rain.value = s.rain;
    u.cover.value = Math.max(s.cloud * 0.52, s.rain * 0.66); this.clouds.visible = u.cover.value > 0.08; this.curtains.visible = s.rain > 0.05;
    const to = (s.wind.from + 180) * DEG, k = s.wind.kmh / 3600; u.wind.value.set(-Math.sin(to) * k, -Math.cos(to) * k);
    this.sun.position.copy(u.sunAt.value).multiplyScalar(100); this.sun.color.setRGB(...l.sun); this.sun.intensity = l.power; this.sky.color.setRGB(...l.zenith).lerp(new Color().setRGB(...l.horizon), 0.6); this.sky.groundColor.set(0x3b3a30); this.sky.intensity = l.fill * 0.9;
    const t = this.pane.u; t.tint.value.setRGB(...l.horizon).multiplyScalar(0.75).convertLinearToSRGB(); t.lean.value.set(Math.max(-0.5, Math.min(0.5, 0.08 + s.wind.kmh / 220)), 1);
    this.hang(); const key = `${Math.round(s.sun.up)}|${Math.round(s.sun.bearing / 4)}|${s.rain.toFixed(1)}|${fog}`;
    if (key !== this.envFor) { this.envFor = key; const air = new Scene(), d = new Mesh(this.dome.geometry, this.dome.material); d.frustumCulled = false; air.add(d); this.env?.dispose(); this.env = this.pm.fromScene(air, 0.01, 0.1, 900, { size: this.rest ? 64 : 256 }); this.scene.environment = this.env.texture; this.scene.environmentIntensity = 0.9 + 0.5 * l.fill; }
    // By night a plane still catches a little moonlight, or nobody could see it.
    const dark = 1 - Math.min(1, l.power / 0.7); this.sun.intensity += dark * 0.9; if (dark > 0) this.sun.color.lerp(new Color(0xbfd2ff), dark); this.sky.intensity += dark * 0.55; this.scene.environmentIntensity = 0.9 + 0.5 * l.fill + dark * 0.9;
    // The lights come on as the sun goes. Their picture is fetched the first time it is dark.
    this.dark = Math.max(0, Math.min(1, (3 - s.sun.up) / 8)); u.night.value = this.dark * (1 - 0.35 * s.rain) * (1 - 0.8 * fog); this.shine.strength.value = Math.max(0, Math.min(1, (8 - s.sun.up) / 9));
    if (this.dark > 0) { this.sky.color.lerp(new Color(0xb9c9ea), this.dark * 0.85); this.sky.groundColor.lerp(new Color(0x8a6a48), this.dark * 0.7); this.sun.intensity += this.dark * 1.3; this.sky.intensity += this.dark * 1.2; }
    const { lat, lon } = this.pack.world ?? this.pack;
    if (this.dark > 0 && !this.lit && lat !== undefined && lon !== undefined) { this.lit = true; void lampsOut({ lat, lon }, HALF).then((c) => { if (this.ended) return; u.lamps.value = pixel(new CanvasTexture(c), false); this.ask(); }, () => { this.lit = false; }); }
    this.ask();
  }
  /** 0 by day, 1 by night. */ private dark = 0; private lit = false;
  private shine = { size: { value: 20 }, strength: { value: 0 }, time: { value: 0 } };
  private lampsOn(m: Model): Points {
    const g = new BufferGeometry(); g.setAttribute("position", new BufferAttribute(new Float32Array(m.lamps.flat()), 3)); g.setAttribute("which", new BufferAttribute(new Float32Array([0, 1, 2, 3]), 1));
    const p = new Points(g, new ShaderMaterial({ vertexShader: lamp.vertex, fragmentShader: lamp.fragment, uniforms: { ...this.shine, size: { value: 20 } }, transparent: true, depthWrite: false, blending: AdditiveBlending })); p.frustumCulled = false; p.renderOrder = 7; return p;
  }
  /** Hangs the rain under the thickest cloud. */
  private hang(): void {
    if (!this.curtains.visible) return;
    let s = 11; const r = () => (s = (s * 48271) % 2147483647) / 2147483647, m = new Matrix4(), turn = new Matrix4();
    for (let i = 0; i < this.curtains.count; i++) { const a = r() * Math.PI * 2, d = Math.sqrt(r()) * CLOUDS * 0.7; m.makeTranslation(Math.cos(a) * d, 0.9, Math.sin(a) * d); turn.makeRotationY(this.view.heading * -DEG + (r() - 0.5) * 1.2); m.multiply(turn).multiply(new Matrix4().makeScale(9 + r() * 13, 2.1, 1)); this.curtains.setMatrixAt(i, m); }
    this.curtains.instanceMatrix.needsUpdate = true;
  }
  fly(list: Craft[]): void {
    const seen = new Set(list.map((c) => c.id));
    for (const [id, f] of this.crafts) if (!seen.has(id)) { this.scene.remove(f.body, f.shade, f.trail.mesh, f.drop.mesh); this.crafts.delete(id); }
    for (const c of list) {
      let f = this.crafts.get(c.id);
      if (!f) {
        const shadeMat = new ShaderMaterial({ vertexShader: shadow.vertex, fragmentShader: shadow.fragment, uniforms: { shape: { value: null }, soft: { value: 0 }, strength: { value: 0 } }, transparent: true, depthWrite: false, polygonOffset: true, polygonOffsetFactor: -8, polygonOffsetUnits: -8 });
        const shade = new Mesh(new PlaneGeometry(1, 1).rotateX(-Math.PI / 2), shadeMat); shade.visible = false; shade.renderOrder = 1;
        f = { spec: c, body: new Group(), shade, shadeMat, trail: this.line(0xffffff, 1.5, 6), drop: this.line(0xffffff, 0.8, 5), model: null, length: 60, reach: 60, loaded: false };
        this.crafts.set(c.id, f); this.scene.add(f.body, shade);
      }
      f.spec = c;
      if (c.model && f.model !== c.model) {
        const mine = f; mine.model = c.model;
        void loadModel(c.model).then((m) => { if (mine.model !== c.model || this.ended) return; const o = paintedCopy(m, c.accent); mine.body.clear(); mine.lamps = this.lampsOn(m); mine.body.add(o, mine.lamps); mine.length = m.length; mine.reach = m.reach; mine.loaded = true; mine.shadeMat.uniforms["shape"]!.value = this.shapeOf(c.model!, m.root); this.ask(); }, () => undefined);
      }
      f.body.rotation.set(0, 0, 0); f.body.rotation.order = "YXZ"; const turn = this.turnOf(c); f.body.rotation.y = turn.y; f.body.rotation.z = turn.z;
      this.draw(f.trail, [...c.trail.map(([x, y, z]): [number, number, number] => [x, y, -z]), [c.x, c.y, -c.z]], (t) => t * t * 0.9);
      (f.trail.mat.uniforms["width"]!.value as number) = c.chosen ? 2.6 : c.y > 7.5 ? 2.2 : 1.3; f.trail.mat.uniforms["strength"]!.value = c.chosen ? 1 : 0.62;
      (f.trail.mat.uniforms["colour"]!.value as Color).set(c.chosen ? 0x8fd0ff : 0xffffff);
      this.draw(f.drop, [[c.x, 0, -c.z], [c.x, c.y, -c.z]], () => 1); f.drop.mat.uniforms["strength"]!.value = c.chosen ? 0.85 : 0.2;
    }
    this.ask();
  }
  /** The plane's outline from above, for its shadow. */
  private shapeOf(id: string, root: Object3D): Texture {
    const old = this.shapes.get(id); if (old) return old;
    const t = new WebGLRenderTarget(256, 256, { generateMipmaps: true, minFilter: LinearMipmapLinearFilter }), s = new Scene(), o = root.clone(true), r = 44, cam = new OrthographicCamera(-r, r, r, -r, 0, 200);
    s.overrideMaterial = new MeshBasicMaterial({ color: 0, side: DoubleSide }); s.add(o); cam.position.set(0, 100, 0); cam.up.set(0, 0, -1); cam.lookAt(0, 0, 0);
    const was = this.gl.getClearAlpha(); this.gl.setClearAlpha(0); this.gl.setRenderTarget(t); this.gl.clear(); this.gl.render(s, cam); this.gl.setRenderTarget(null); this.gl.setClearAlpha(was);
    this.shapes.set(id, t.texture); return t.texture;
  }
  /** Asks for a new picture. `hand` is for what the person does, which can't wait long. */
  ask(hand = false): void {
    if (this.ended || this.frame) return;
    if (this.waiting) { if (this.missed !== "blank") this.missed = hand || this.missed === "hand" ? "hand" : "ask"; return; }
    const wait = this.rest?.wait(performance.now(), hand) ?? 0;
    if (hand) { clearTimeout(this.later); this.later = undefined; }
    if (wait > 0) this.later ??= setTimeout(() => { this.later = undefined; if (!this.ended) this.frame ||= requestAnimationFrame(this.now); }, wait);
    else this.frame = requestAnimationFrame(this.now);
  }
  private rest: Rest | null = null; private later: ReturnType<typeof setTimeout> | undefined;
  /** `once`: it may start moving again, one time. */
  private settle(once = false): void { this.rest = new Rest(once); this.calm = true; const all = this.clouds.geometry; this.clouds.geometry = this.sheets(5); all.dispose(); }
  wipe(x: number, y: number): void { this.pane.wet?.wipe(x, y); this.ask(true); }
  private pace = new Pace(); private again = false;
  /** Does what the pace asks for. True when this frame is over. */
  private heed(say: "resize" | "rest" | "move" | "stop" | null, t: number): boolean {
    // Pictures for looking at are taken on machines that crawl.
    if (say === "stop") { if (this.insist || import.meta.env.DEV) return false; this.tooSlow(); return true; }
    if (say === "rest") { if (import.meta.env.DEV) return false; this.settle(!this.again); this.again = true; this.pane.u.still.value = 1; this.resize(this.size.x, this.size.y); return true; }
    if (say === "move") { this.rest = null; this.calm = false; this.pace = new Pace(); const few = this.clouds.geometry; this.clouds.geometry = this.sheets(); few.dispose(); for (const t of [this.u.far_.value, this.u.near_.value] as Texture[]) { t.anisotropy = 8; t.needsUpdate = true; } this.pane.u.still.value = 0; this.last = performance.now(); this.resize(this.size.x, this.size.y); this.ask(); return true; }
    if (say === "resize") { this.last = t; this.resize(this.size.x, this.size.y); return true; }
    return false;
  }
  private now = (): void => {
    cancelAnimationFrame(this.frame); this.frame = 0; if (this.ended || this.waiting) return;
    const t = performance.now();
    if (!this.calm && !this.pace.starting && this.heed(this.pace.took(t - this.last), t)) return;
    const dt = Math.min(0.06, (t - this.last) / 1000 || 0); this.last = t;
    if (!this.calm) this.u.time.value += dt; this.shine.time.value = this.u.time.value;
    this.portrait(); this.look(dt); const seen = this.place(), rain = this.shot.rain > 0.02;
    if (rain) this.throughGlass(this.calm ? 0 : dt); else this.gl.render(this.scene, this.camera);
    if (!this.calm && this.pace.starting) {
      // Reading a dot back waits until the frame is really drawn; without it a slow device looks quick and then stands still.
      this.wholeFrame(); if (this.heed(this.pace.first(performance.now() - t), t)) return;
    }
    this.onDraw?.(seen);
    if (this.rest) { this.timeIt(this.rest, t); return; }
    if (!this.calm && !document.hidden) this.ask();
  };
  /** Waits for a picture to be really drawn without holding up the page, then asks for the next one. */
  private timeIt(rest: Rest, from: number): void {
    const gl = this.gl.getContext() as WebGL2RenderingContext, sign = gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0); gl.flush(); const timing = rest.timing; this.waiting = true; this.missed = null;
    const look = () => {
      if (this.ended) return;
      if (sign && !gl.isContextLost() && gl.getSyncParameter(sign, gl.SYNC_STATUS) !== gl.SIGNALED && performance.now() - from < 15_000) { this.later = setTimeout(look, 30); return; }
      if (sign) gl.deleteSync(sign);
      this.waiting = false; this.later = undefined; const missed = this.missed; this.missed = null;
      // A lost picture says nothing about speed. When it is back, a new one is asked for.
      if (gl.isContextLost()) return;
      if (this.heed(rest.timed(performance.now() - from), from)) return;
      rest.done(performance.now());
      // A new size empties the canvas, so that can't wait.
      if (missed === "blank") this.now(); else if (timing || missed) this.ask(missed === "hand");
    };
    this.later = setTimeout(look, 30);
  }
  /** A picture is being timed, and nothing else is asked for until it is there. */ private waiting = false; /** What came up meanwhile. */ private missed: "ask" | "hand" | "blank" | null = null;
  private wholeFrame(): void { const gl = this.gl.getContext(); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array(4)); }
  /** One picture for the list, drawn in a corner of the canvas and copied out before the sky is drawn over it. */
  private portrait(): void {
    if (this.pace.starting && !this.calm) return;
    for (const [id, p] of pictures) {
      const f = this.crafts.get(id); if (!f?.loaded || !p.el.isConnected) continue;
      const c = f.spec, { key, turn, over } = pose(f.model!, c.accent, c.x, c.y, c.z, c.track); if (key === p.done) continue;
      const w = 150, h = 88, dpr = Math.min(2, window.devicePixelRatio || 1), k = dpr / this.gl.getPixelRatio(), W = w * k, H = h * k; if (this.size.x < W || this.size.y < H) return;
      const o = f.body.children.find((x) => x !== f.lamps)!; f.body.remove(o); this.small.add(o);
      // The nose is at -x: turned so that 0 flies away from you and 90 to the right.
      const a = turn * DEG, e = Math.max(-2, Math.min(38, over)) * DEG, far = f.reach * 2.72; o.rotation.set(0, -Math.PI / 2 - a, 0);
      this.smallCam.position.set(0, -Math.sin(e) * far, Math.cos(e) * far); this.smallCam.lookAt(0, 0, 0); this.small.environment = this.scene.environment; this.small.environmentIntensity = 0.55;
      this.gl.setClearColor(0, 0); this.gl.setViewport(0, this.size.y - H, W, H); this.gl.setScissor(0, this.size.y - H, W, H); this.gl.setScissorTest(true); this.gl.clear(); this.gl.render(this.small, this.smallCam); this.gl.setScissorTest(false); this.gl.setViewport(0, 0, this.size.x, this.size.y);
      o.rotation.set(0, 0, 0); this.small.remove(o); f.body.add(o);
      p.el.width = w * dpr; p.el.height = h * dpr; p.el.getContext("2d")?.drawImage(this.gl.domElement, 0, 0, w * dpr, h * dpr, 0, 0, w * dpr, h * dpr); p.done = key; p.el.dataset["ready"] = "";
      // Where pictures are far apart, the whole list goes along with one of them.
      if (this.rest) continue;
      if (this.calm) this.ask();
      return;
    }
  }
  protected override specOf(id: string): Craft | undefined { return this.crafts.get(id)?.spec; }
  /** Puts each plane and its shadow in place. */
  private place(): Seen[] {
    const out: Seen[] = [], s = this.u.sunAt.value;
    for (const [id, f] of this.crafts) {
      const c = f.spec; f.body.position.set(c.x, c.y, -c.z);
      const { px, k } = this.sizeOf(c, f.length, f.body.position.distanceTo(this.camera.position));
      f.body.scale.setScalar(k);
      const day = Math.min(1, this.u.power.value / 2); f.shade.visible = f.loaded && day > 0.05;
      const under = this.shadeAt(c, s); f.shade.position.set(under.x, 0.05, under.z); f.shade.scale.setScalar(k * 88); f.shade.rotation.y = f.body.rotation.y; f.shade.renderOrder = 1;
      f.shadeMat.uniforms["soft"]!.value = Math.min(4, 1 + c.y * 0.28); f.shadeMat.uniforms["strength"]!.value = 0.46 * day;
      f.trail.mat.uniforms["strength"]!.value = c.chosen ? 1 : 0.62 + 0.3 * this.dark; if (f.lamps) (f.lamps.material as ShaderMaterial).uniforms["size"]!.value = Math.max(12, Math.min(64, px * 0.24)) * this.u.dpr.value;
      out.push(this.seenAt(id, f.body.position, px));
    }
    return out;
  }
  private throughGlass(dt: number): void {
    const { x: w, y: h } = this.size, dpr = this.gl.getPixelRatio();
    if (!this.whole) { this.whole = new WebGLRenderTarget(w * dpr, h * dpr, { samples: this.rest ? 0 : 4 }); this.whole.texture.colorSpace = SRGBColorSpace; }
    this.gl.setRenderTarget(this.whole); this.gl.render(this.scene, this.camera);
    this.pane.draw(this.whole.texture, dt, this.shot.kind === "snow" ? 0 : this.shot.rain);
  }
  end(): void { this.ended = true; cancelAnimationFrame(this.frame); clearTimeout(this.later); this.whole?.dispose(); this.pane.end(); this.env?.dispose(); this.pm.dispose(); this.scene.traverse((o) => { if (o instanceof Mesh) { o.geometry.dispose(); } }); this.gl.dispose(); }
}
void FrontSide;
