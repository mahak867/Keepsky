import { useRef, type ReactElement } from "react";
import { airlineColour } from "../../core/airlines";
import { cx, useCalm, useScheme } from "../../ui";
import { PLANE_PATH } from "../../ui/icons";
import type { SunFrom } from "./above";
import { hasModel } from "./models";
import { useStage } from "./useStage";
import "./plane.css";

const Flat = () => <svg viewBox="0 0 24 24" width="84" height="84"><path d={PLANE_PATH} /></svg>;

/** The flight's own plane from above, in the sun of its window side card. A flat one stands in until it has loaded, and
 *  stays where there is no 3D or no model of the type. */
export function PlaneAbove({ type, airline, sun }: { type?: string; airline: string; sun: SunFrom }): ReactElement {
  return hasModel(type) ? <Solid type={type} airline={airline} sun={sun} /> : <div className="plane-above" aria-hidden="true"><Flat /></div>;
}
function Solid({ type, airline, sun }: { type: string; airline: string; sun: SunFrom }): ReactElement {
  const box = useRef<HTMLDivElement>(null), look = useScheme(), calm = useCalm();
  const [, state] = useStage(box, [type, airline, look, calm, sun.left.toFixed(2), sun.right.toFixed(2)].join(), (canvas, lost) => import("./above").then((m) => m.createAbove(canvas, type, sun, { look, calm, tail: airlineColour(airline), lost })));
  return <div ref={box} className={cx("plane-above", state)} aria-hidden="true"><Flat /></div>;
}
