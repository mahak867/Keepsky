// Two people's distance round the Earth: in 3D, and drawn while that loads or where data is being saved.
import { lazy, Suspense, useState, type ComponentType } from "react";
import { EARTH_ROUND_KM } from "../passport/stats";
import { cx } from "../ui";
import { hasGraphicsCard } from "../ui/graphics";
import { Orbits } from "./Orbits";

interface StageProps { laps: [number, number]; onShown: () => void; onLost: () => void }
const Nothing: ComponentType<StageProps> = () => null;
/** When one can't be fetched the drawn one simply stays. */
const Stage = lazy<ComponentType<StageProps>>(() => import("./scene/Stage").catch(() => ({ default: Nothing }))), SoftStage = lazy<ComponentType<StageProps>>(() => import("./scene/SoftStage").catch(() => ({ default: Nothing })));
const saving = (): boolean => Boolean((navigator as { connection?: { saveData?: boolean } }).connection?.saveData);
/** Drawn by the graphics chip, worked out by a worker, or the flat drawing. */
type How = "chip" | "soft" | "flat";
const soft = (): How => (typeof Worker !== "undefined" && typeof OffscreenCanvas !== "undefined" ? "soft" : "flat");
let able: How | undefined;
/** Asked once: a browser gives out only so many of these. */
const best = (): How => (able ??= typeof createImageBitmap !== "function" || typeof ResizeObserver === "undefined" || saving() ? "flat" : typeof WebGL2RenderingContext !== "undefined" && hasGraphicsCard() ? "chip" : soft());

export function Around({ km, label }: { km: [number, number]; label: string }) {
  const [solid, setSolid] = useState(false), [how, setHow] = useState(best), Globe = how === "chip" ? Stage : SoftStage;
  return (
    <div className={cx("fr-around", solid && how !== "flat" && "solid")}>
      <Orbits km={km} label={label} />
      {how !== "flat" && <Suspense fallback={null}><Globe key={how} laps={[km[0] / EARTH_ROUND_KM, km[1] / EARTH_ROUND_KM]} onShown={() => setSolid(true)} onLost={() => { setSolid(false); setHow(how === "chip" ? soft() : "flat"); }} /></Suspense>}
    </div>
  );
}
