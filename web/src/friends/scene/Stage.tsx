// Shows the 3D globe over the drawn one once everything it needs is there. Loaded only when a comparison is open.
import { useEffect, useRef, useState } from "react";
import { cx } from "../../ui";
import { Globe } from "./Globe";

/** The moment shown when nothing may move: both planes in front of the Earth. */
const STILL = 1.9;
export default function Stage({ laps, onShown, onLost }: { laps: [number, number]; onShown: () => void; onLost: () => void }) {
  const ref = useRef<HTMLCanvasElement>(null), [shown, setShown] = useState(false), [a, b] = laps, flown = useRef(laps), other = useRef<() => void>(undefined);
  // One globe for as long as the comparison is open: a canvas can't be used again once its 3D has ended.
  useEffect(() => {
    const canvas = ref.current!, box = canvas.parentElement!, calm = matchMedia("(prefers-reduced-motion: reduce)");
    let globe: Globe, ready = false, seen = true, over = false, drag: number | null = null;
    const lost = () => { if (!over) onLost(); };
    try { globe = new Globe(canvas, flown.current, Date.now() / 1000, lost); } catch { lost(); return; }
    const go = () => { if (!ready || over) return; if (calm.matches) globe.still(STILL); else if (seen && !document.hidden) globe.play(); else globe.pause(); };
    other.current = () => { globe.fly(flown.current); go(); };
    const sized = new ResizeObserver(() => { if (box.clientWidth) globe.size(box.clientWidth, box.clientHeight); }), watched = new IntersectionObserver(([e]) => { seen = e!.isIntersecting; go(); });
    sized.observe(box); watched.observe(box); document.addEventListener("visibilitychange", go); calm.addEventListener("change", go);
    // A sideways drag turns the Earth; up and down still scrolls the page.
    const down = (e: PointerEvent) => { drag = e.clientX; canvas.setPointerCapture(e.pointerId); }, move = (e: PointerEvent) => { if (drag === null) return; globe.turn(((e.clientX - drag) / box.clientWidth) * 140); drag = e.clientX; }, up = () => { drag = null; };
    canvas.addEventListener("pointerdown", down); canvas.addEventListener("pointermove", move); canvas.addEventListener("pointerup", up); canvas.addEventListener("pointercancel", up);
    // For the pictures and clips taken by e2e/screens.spec.ts: one exact moment.
    const moment = (e: Event) => globe.still((e as CustomEvent<number>).detail);
    canvas.addEventListener("moment", moment);
    globe.load().then(() => { if (over) return; ready = true; globe.size(box.clientWidth, box.clientHeight); go(); setShown(true); onShown(); }, lost);
    return () => { over = true; other.current = undefined; sized.disconnect(); watched.disconnect(); document.removeEventListener("visibilitychange", go); calm.removeEventListener("change", go); globe.end(); };
  }, []);
  useEffect(() => { if (flown.current[0] === a && flown.current[1] === b) return; flown.current = [a, b]; other.current?.(); }, [a, b]);
  return <canvas ref={ref} className={cx("fr-stage", shown && "shown")} aria-hidden="true" />;
}
