// Two people's distance round the Earth: in 3D where the browser can, and drawn while that loads or where it can't.
import { lazy, Suspense, useState } from "react";
import { EARTH_ROUND_KM } from "../passport/stats";
import { cx } from "../ui";
import { Orbits } from "./Orbits";

const Stage = lazy(() => import("./scene/Stage").catch(() => ({ default: () => null })));
const saving = (): boolean => Boolean((navigator as { connection?: { saveData?: boolean } }).connection?.saveData);
let able: boolean | undefined;
/** Asked once: a browser gives out only so many of these. */
const canShow = (): boolean => (able ??= typeof WebGL2RenderingContext !== "undefined" && typeof createImageBitmap === "function" && typeof ResizeObserver !== "undefined" && !saving());

export function Around({ km, label }: { km: [number, number]; label: string }) {
  const [solid, setSolid] = useState(false), [flat, setFlat] = useState(!canShow());
  return (
    <div className={cx("fr-around", solid && !flat && "solid")}>
      <Orbits km={km} label={label} />
      {!flat && <Suspense fallback={null}><Stage laps={[km[0] / EARTH_ROUND_KM, km[1] / EARTH_ROUND_KM]} onShown={() => setSolid(true)} onLost={() => { setSolid(false); setFlat(true); }} /></Suspense>}
    </div>
  );
}
