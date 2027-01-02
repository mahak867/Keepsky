// The phone for a computer that can't draw the 3D one fast enough: the same pictures of the app in a plain frame. It
// stands where the 3D phone would and turns its screens the same way, so the story, its scenes and their gentle hold are
// the same; only the turning body, the lifted cards and the light on them are left out.
import type { Phone } from "./phone";
import { SCREENS, type ScreenName } from "./screens";

/** What the story needs of a phone. */
export type Stand = Pick<Phone, "pose" | "view" | "enter" | "lean" | "draw" | "size" | "light" | "reflections">;

/** The 3D camera sees this many phone widths from top to bottom; and the largest the phone gets, which the frame is drawn at so it's only ever made smaller. */
const TALL = 2 * 8 * Math.tan((14 * Math.PI) / 180), MOST = 1.6;

export function createFlatPhone(canvas: HTMLElement): Stand {
  const frame = document.createElement("div"); frame.className = "flat-phone"; frame.setAttribute("aria-hidden", "true");
  const pictures = Object.fromEntries(SCREENS.map((k) => { const i = new Image(1320, 2868); i.src = `${import.meta.env.BASE_URL}early/app-${k}.webp`; i.alt = ""; frame.append(i); return [k, i]; })) as Record<ScreenName, HTMLImageElement>;
  const pose = { x: 0, y: 0, s: 1, rx: 0, ry: 0, rz: 0, lift: 0 }, enter = { y: 0, ry: 0, o: 1 }, lean = { x: 0, y: 0 };
  const view: Stand["view"] = { from: "flights", to: "flights", t: 1 };
  let w = 1, h = 1, asked = false;
  const size = () => { w = canvas.parentElement!.clientWidth; h = canvas.parentElement!.clientHeight; frame.style.setProperty("--w", `${(h / TALL) * MOST}px`); };
  function paint() {
    asked = false;
    const wide = innerWidth > 700, shape = w / h, unit = h / TALL, px = wide ? Math.min(1, Math.max(0.72, shape / 1.45)) : innerHeight < 720 ? 0.8 : 1; // as in phone.ts
    // Turned away, the 3D phone is narrower and leaves the words room. This one can't turn, so it steps aside instead, as far as the window has room.
    const half = (pose.s * px * unit) / 2, aside = wide ? Math.max(0, -pose.ry) * 1.14 * unit : 0, at = pose.x * (wide ? shape / 1.6 : 1) * unit;
    const x = aside ? Math.max(at, Math.min(at + aside, w / 2 - half * 1.12 - 48)) : at, y = (pose.y + enter.y) * unit;
    frame.style.transform = `translate(-50%, -50%) translate(${x.toFixed(1)}px, ${(-y).toFixed(1)}px) rotate(${(-pose.rz).toFixed(4)}rad) scale(${((pose.s * px) / MOST).toFixed(4)})`;
    frame.style.opacity = String(enter.o);
    for (const k of SCREENS) { const on = k === view.to ? view.t : k === view.from ? 1 : 0, s = pictures[k].style; s.opacity = String(on); s.zIndex = k === view.to ? "1" : "0"; s.visibility = on ? "visible" : "hidden"; }
  }
  const draw = () => { if (!asked) { asked = true; requestAnimationFrame(paint); } };
  canvas.after(frame); size();
  return { pose, view, enter, lean, draw, size, light: () => undefined, reflections: () => undefined as never };
}
