// Two people's distance round the Earth: in 3D where the browser can, and drawn while that loads or where it can't.
import { lazy, Suspense, useState, type ComponentType } from "react";
import { EARTH_ROUND_KM } from "../passport/stats";
import { cx } from "../ui";
import { Orbits } from "./Orbits";

interface StageProps { laps: [number, number]; onShown: () => void; onLost: () => void }
const Nothing: ComponentType<StageProps> = () => null;
/** When it can't be fetched the drawn one simply stays. */
const Stage = lazy<ComponentType<StageProps>>(() => import("./scene/Stage").catch(() => ({ default: Nothing })));
const saving = (): boolean => Boolean((navigator as { connection?: { saveData?: boolean } }).connection?.saveData);
/** Whether there is a graphics chip to draw it. Without one the browser works 3D out itself, and the whole page crawls. */
function chip(): boolean {
  const gl = document.createElement("canvas").getContext("webgl2", { failIfMajorPerformanceCaveat: true });
  if (!gl) return false;
  // Chrome doesn't count its own stand-in for a chip as slow, so that one is told by its name.
  let name = String(gl.getParameter(gl.RENDERER));
  if (name === "WebKit WebGL") { const more = gl.getExtension("WEBGL_debug_renderer_info"); if (more) name = String(gl.getParameter(more.UNMASKED_RENDERER_WEBGL)); }
  gl.getExtension("WEBGL_lose_context")?.loseContext();
  return !/swiftshader|llvmpipe|softpipe|software|basic render/i.test(name);
}
let able: boolean | undefined;
/** Asked once: a browser gives out only so many of these. */
const canShow = (): boolean => (able ??= typeof WebGL2RenderingContext !== "undefined" && typeof createImageBitmap === "function" && typeof ResizeObserver !== "undefined" && !saving() && chip());

export function Around({ km, label }: { km: [number, number]; label: string }) {
  const [solid, setSolid] = useState(false), [flat, setFlat] = useState(!canShow());
  return (
    <div className={cx("fr-around", solid && !flat && "solid")}>
      <Orbits km={km} label={label} />
      {!flat && <Suspense fallback={null}><Stage laps={[km[0] / EARTH_ROUND_KM, km[1] / EARTH_ROUND_KM]} onShown={() => setSolid(true)} onLost={() => { setSolid(false); setFlat(true); }} /></Suspense>}
    </div>
  );
}
