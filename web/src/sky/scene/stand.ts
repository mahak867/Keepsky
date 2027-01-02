// Where you stand and look from in the sky, and where each plane goes on the screen. Shared by the scene a graphics card
// draws (world.ts) and the one drawn without (soft.ts), so both show the same sky.
import { PerspectiveCamera, Vector2, Vector3 } from "three";
import { DEG } from "./reach";

export interface Craft { id: string; model: string | null; accent: number; /** Kilometres east, up and north of you. */ x: number; y: number; z: number; track: number | null; /** Degrees nose up. */ pitch: number; trail: [number, number, number][]; chosen: boolean }
export interface Pack { /** The land's middle. */ lat?: number; lon?: number; far?: string; near?: string; high?: string; /** Highest ground, km. */ top: number; /** Kilometres east and north from the land's middle to where you are. */ shift?: [number, number]; /** No land of its own: a cut from the world picture round here. */ world?: { lat: number; lon: number } }
export interface Shot { sun: { bearing: number; up: number }; kind?: "clear" | "rain" | "snow" | "fog"; /** 0 to 1. */ rain: number; cloud: number; wind: { from: number; kmh: number } }
export interface Seen { id: string; x: number; y: number; /** Half its size on the screen. */ r: number; behind: boolean }
/** What the page sees of a scene, whichever way it is drawn. */
export interface Scenery extends Pick<Stand, "view" | "follow" | "frame_" | "orbit" | "onDraw" | "spot"> {
  /** Which way is down on wet glass. */ lean: { x: number; y: number };
  resize(w: number, h: number): void; set(shot: Shot): void; fly(list: Craft[]): void; /** Asks for a new picture. `hand`: for something the person does. */ ask(hand?: boolean): void; /** A finger on wet glass. */ wipe(x: number, y: number): void; end(): void;
}
/** Throws where it can't be drawn here. `stop` is called when it can't go on. */
export type Make = (canvas: HTMLCanvasElement, pack: Pack, calm: boolean, ready: () => void, stop: () => void, gentle: boolean) => Scenery;
/** Degrees of the view from top to bottom. */
export const fovOf = (w: number, h: number): number => (w < h ? 46 : 34);

export abstract class Stand {
  readonly camera = new PerspectiveCamera(38, 1, 0.5, 900);
  /** Where the camera stands: which way it faces, how steeply it looks down, and how far off. */
  view = { heading: 0, down: 27, far: 86 };
  /** Seen from close by, when someone picks a plane. */ follow: string | null = null;
  /** Where the middle of the view and a picked plane sit on the screen, and how wide the plane is, as shares of it. */
  frame_ = { x: 0.5, y: 0.5, plane: { x: 0.5, y: 0.5, wide: 0.6 } };
  /** How far a picked plane has been turned by hand. */ orbit = { by: 0, down: 0 };
  onDraw: ((seen: Seen[]) => void) | null = null;
  protected aim = new Vector3(0, 3, 0); /** 0 in the wide view, 1 beside a picked plane. */ protected near = 0; protected size = new Vector2(1, 1);
  /** Which way a picked plane is from you. */ private side = 0;
  /** No moving pictures, only still ones. */ protected abstract calm: boolean;
  protected abstract specOf(id: string): Craft | undefined;
  /** Moves the camera on by `dt` seconds. */
  protected look(dt: number): void {
    const portrait = this.size.x < this.size.y, f = this.follow ? this.specOf(this.follow) : undefined, to = f ? new Vector3(f.x, f.y, -f.z) : new Vector3(0, portrait ? 3 : 5, 0), by = this.calm ? 1 : 1 - Math.exp(-dt * 2.4);
    // It glides to a picked plane and back.
    this.aim.lerp(to, by); this.near += ((f ? 1 : 0) - this.near) * by; if (this.near < 0.002) this.near = 0;
    if (f) this.side = Math.atan2(f.x, f.z) / DEG;
    const { heading, down } = this.view, n = this.near, far = Math.exp(Math.log(this.view.far) * (1 - n) + Math.log(7.5) * n), way = ((this.side + this.orbit.by - heading + 540) % 360) - 180;
    const a = (heading + way * n) * DEG, d = (down * (1 - n) + Math.max(3, Math.min(60, 13 + this.orbit.down)) * n) * DEG, c = this.camera, { x: w, y: h } = this.size, p = this.frame_;
    c.position.set(this.aim.x - Math.sin(a) * Math.cos(d) * far, Math.max(0.5, this.aim.y + Math.sin(d) * far), this.aim.z + Math.cos(a) * Math.cos(d) * far); c.up.set(0, 1, 0); c.lookAt(this.aim);
    c.setViewOffset(w, h, (0.5 - (p.x + (p.plane.x - p.x) * n)) * w, (0.5 - (p.y + (p.plane.y - p.y) * n)) * h, w, h); c.updateMatrixWorld();
  }
  /** How big a plane `away` kilometres off is drawn: in pixels, and in kilometres to one of its metres. It keeps its size on the screen, and big types stay bigger than small ones. */
  protected sizeOf(c: Craft, length: number, away: number): { px: number; k: number } {
    const perPixel = (2 * Math.tan((this.camera.fov * DEG) / 2)) / this.size.y, big = Math.min(this.size.x, 620) / 390;
    const usual = (28 + length * 0.78) * (0.8 + 0.2 * big) * Math.max(0.72, Math.min(1.25, 80 / away)), hero = this.size.x * this.frame_.plane.wide * Math.min(1, 0.62 + length / 120), px = c.chosen ? usual + (hero - usual) * this.near : usual * (1 - 0.6 * this.near);
    return { px, k: (px * perPixel * away) / length };
  }
  /** Which way a plane is turned: its nose is at -x. */
  protected turnOf(c: Craft): { y: number; z: number } { const a = (c.track ?? 0) * DEG; return { y: Math.atan2(-Math.cos(a), -Math.sin(a)), z: -c.pitch * DEG }; }
  /** Where its shadow falls: its middle, and how far down the sun's rays it is carried. */
  protected shadeAt(c: Craft, sun: Vector3): { x: number; z: number } { const lift = c.y / Math.max(sun.y, 0.34); return { x: c.x - sun.x * lift, z: -c.z - sun.z * lift }; }
  protected seenAt(id: string, at: Vector3, px: number): Seen { const v = at.clone().project(this.camera); return { id, x: (v.x * 0.5 + 0.5) * this.size.x, y: (0.5 - v.y * 0.5) * this.size.y, r: px / 2, behind: v.z > 1 }; }
  /** Where a place on the ground is on the screen; for the compass letters and you. */
  spot(x: number, north: number, up = 0): { x: number; y: number } | null { const v = new Vector3(x, up, -north).project(this.camera); return v.z > 1 ? null : { x: (v.x * 0.5 + 0.5) * this.size.x, y: (0.5 - v.y * 0.5) * this.size.y }; }
}
