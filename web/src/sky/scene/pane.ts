// Wet glass: drops that sit, join and run, mist, and rain falling in front. Drawn over a picture it is given: the 3D sky
// (which it replaces with what you'd see through the glass) or the map (which stays, with only the wet parts laid over it).
import { Color, DataTexture, DynamicDrawUsage, InstancedBufferAttribute, InstancedBufferGeometry, LinearFilter, Mesh, OrthographicCamera, PlaneGeometry, RedFormat, Scene, ShaderMaterial, UnsignedByteType, Vector2, WebGLRenderTarget, type Texture, type WebGLRenderer } from "three";
import { glass } from "./glsl";
import { Wet } from "./wet";

const MOST = 260;
export class Pane {
  wet: Wet | null = null; /** Which way is down on the glass. */ lean = { x: 0.05, y: 1 };
  readonly u = { scene: { value: null as Texture | null }, drops: { value: null as Texture | null }, mist: { value: null as Texture | null }, screen: { value: new Vector2(1, 1) }, lean: { value: new Vector2(0.1, 1) }, time: { value: 0 }, rain: { value: 0 }, flakes: { value: 0 }, still: { value: 0 }, tint: { value: new Color(0.6, 0.66, 0.72) } };
  private map: WebGLRenderTarget | null = null; private mist: DataTexture | null = null;
  private pane = new Scene(); private beads = new Scene(); private bead: Mesh<InstancedBufferGeometry, ShaderMaterial>; private flat = new OrthographicCamera(-1, 1, 1, -1, 0, 1);
  constructor(private gl: WebGLRenderer, over: boolean) {
    const mat = new ShaderMaterial({ vertexShader: glass.vertex, fragmentShader: glass.fragment, uniforms: this.u, defines: over ? { OVER: 1 } : {}, depthTest: false, depthWrite: false, toneMapped: false, transparent: over, premultipliedAlpha: true });
    const quad = new Mesh(new PlaneGeometry(2, 2), mat); quad.frustumCulled = false; this.pane.add(quad);
    const g = new InstancedBufferGeometry(), q = new PlaneGeometry(2, 2); g.index = q.index; g.setAttribute("position", q.getAttribute("position")); g.setAttribute("drop", new InstancedBufferAttribute(new Float32Array(MOST * 4), 4).setUsage(DynamicDrawUsage)); g.instanceCount = 0;
    this.bead = new Mesh(g, new ShaderMaterial({ depthTest: false, depthWrite: false, transparent: true, toneMapped: false, uniforms: { screen: this.u.screen },
      vertexShader: `attribute vec4 drop; uniform vec2 screen; varying vec2 v; varying float k; void main() { v = position.xy; k = drop.w; vec2 p = drop.xy + position.xy * drop.z * vec2(1., 1.12) * vec2(1., -1.) ; gl_Position = vec4(p.x / screen.x * 2. - 1., 1. - p.y / screen.y * 2., 0., 1.); }`,
      // Not quite round, and flatter in the middle than at the edge.
      fragmentShader: `varying vec2 v; varying float k; void main() { float a = atan(v.y, v.x), r = length(v) * (1. + .1 * sin(a * 2. + k * 20.) + .06 * sin(a * 3. + k * 50.)); if (r > 1.) discard; vec2 n = v * (.35 + .65 * r * r); gl_FragColor = vec4(n * .5 + .5, 0., smoothstep(1., .7, r)); }` }));
    this.bead.frustumCulled = false; this.beads.add(this.bead);
  }
  resize(w: number, h: number): void { this.u.screen.value.set(w, h); this.map?.dispose(); this.mist?.dispose(); this.map = this.mist = null; this.wet = null; }
  /** Draws what is seen through the glass of `behind`. `dt` 0 keeps the drops where they are. */
  draw(behind: Texture | null, dt: number, falling: number): void {
    const { x: w, y: h } = this.u.screen.value;
    if (!this.map || !this.mist || !this.wet) {
      this.map = new WebGLRenderTarget(w, h); this.wet = new Wet(w, h); this.wet.soak(falling);
      this.mist = new DataTexture(new Uint8Array(this.wet.cols * this.wet.rows), this.wet.cols, this.wet.rows, RedFormat, UnsignedByteType); this.mist.minFilter = this.mist.magFilter = LinearFilter; this.mist.unpackAlignment = 1;
    }
    const wet = this.wet; if (dt) wet.step(dt, falling, this.lean);
    const g = this.bead.geometry, at = g.getAttribute("drop") as InstancedBufferAttribute; wet.drops.slice(0, MOST).forEach((d, i) => at.setXYZW(i, d.x, d.y, d.r, d.seed)); at.needsUpdate = true; g.instanceCount = Math.min(MOST, wet.drops.length);
    const m = this.mist.image.data as Uint8Array; for (let j = 0; j < wet.rows; j++) for (let i = 0; i < wet.cols; i++) m[(wet.rows - 1 - j) * wet.cols + i] = wet.mist[j * wet.cols + i]! * 255; this.mist.needsUpdate = true;
    this.gl.setRenderTarget(this.map); this.gl.setClearColor(0, 0); this.gl.clear(); this.gl.render(this.beads, this.flat); this.gl.setRenderTarget(null);
    this.u.scene.value = behind; this.u.drops.value = this.map.texture; this.u.mist.value = this.mist; this.gl.render(this.pane, this.flat);
  }
  end(): void { this.map?.dispose(); this.mist?.dispose(); for (const s of [this.pane, this.beads]) s.traverse((o) => { if (o instanceof Mesh) { o.geometry.dispose(); (o.material as ShaderMaterial).dispose(); } }); }
}
