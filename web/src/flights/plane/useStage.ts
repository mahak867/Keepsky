import { useEffect, useRef, useState, type RefObject } from "react";
import { hasGraphicsCard } from "../../ui/graphics";

/** A 3D drawing in its own canvas, put first in `box`. Nothing loads until the box comes near the screen, and "off"
 *  means that it can't be shown here: data is being saved, there is no graphics card, or the drawing was lost. `key` starts it afresh. */
export function useStage<T extends { end(): void }>(box: RefObject<HTMLElement | null>, key: string, make: (canvas: HTMLCanvasElement, lost: () => void) => Promise<T>): [RefObject<T | null>, "wait" | "ready" | "off"] {
  const stage = useRef<T | null>(null), latest = useRef(make), [near, setNear] = useState(false), [state, setState] = useState<"wait" | "ready" | "off">("wait");
  latest.current = make;
  useEffect(() => {
    if ((navigator as { connection?: { saveData?: boolean } }).connection?.saveData || !hasGraphicsCard()) { setState("off"); return; }
    const el = box.current; if (!el) return;
    const o = new IntersectionObserver((e) => { if (e.some((x) => x.isIntersecting)) { setNear(true); o.disconnect(); } }, { rootMargin: "240px" });
    o.observe(el); return () => o.disconnect();
  }, [box]);
  useEffect(() => {
    if (!near) return;
    // A canvas keeps its first drawing context for good, so each stage gets one of its own.
    let on = true; const canvas = document.createElement("canvas"); canvas.setAttribute("aria-hidden", "true"); box.current?.prepend(canvas);
    latest.current(canvas, () => { if (on) setState("off"); }).then((s) => { if (!on) return s.end(); stage.current = s; setState("ready"); }).catch(() => { if (on) setState("off"); });
    return () => { on = false; stage.current?.end(); stage.current = null; canvas.remove(); };
  }, [near, key, box]);
  return [stage, state];
}
