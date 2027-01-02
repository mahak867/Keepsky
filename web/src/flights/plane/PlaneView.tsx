import { useRef, useState, type KeyboardEvent, type PointerEvent, type ReactElement } from "react";
import { airlineColour } from "../../core/airlines";
import { cx, useCalm, useScheme } from "../../ui";
import type { Stage } from "./stage";
import { useStage } from "./useStage";
import "./plane.css";

const SIDES = ["the left side", "the front left", "the front", "the front right", "the right side", "the back right", "the back", "the back left"];
const side = (yaw: number) => SIDES[Math.round(yaw / 45) % 8]!;

/** The plane itself, to turn with a finger, a mouse or the arrow keys. It loads when it comes near the screen, and the
 *  card simply does without it where data is short. */
export function PlaneView({ type, name, airline }: { type: string; name: string; airline: string }): ReactElement | null {
  const box = useRef<HTMLDivElement>(null), drag = useRef<{ x: number; y: number; at: number; speed: number } | null>(null), look = useScheme(), calm = useCalm(), [yaw, setYaw] = useState(38);
  const [stage, state] = useStage<Stage>(box, [type, airline, look, calm].join(), (canvas, lost, soft) => {
    const o = { look, calm, tail: airlineColour(airline), lost };
    return soft ? import("./soft").then((m) => m.softStage(canvas, type, o)) : import("./stage").then((m) => m.createStage(canvas, type, o));
  });
  if (state === "off") return null;
  const move = (e: PointerEvent) => {
    const d = drag.current; if (!d) return;
    const by = (e.clientX - d.x) * 0.55, dt = Math.max(1, e.timeStamp - d.at) / 1000;
    stage.current?.turn(by); if (e.pointerType === "mouse") stage.current?.tip((e.clientY - d.y) * 0.25);
    drag.current = { x: e.clientX, y: e.clientY, at: e.timeStamp, speed: d.speed * 0.6 + (by / dt) * 0.4 };
  };
  const up = (e: PointerEvent) => { const d = drag.current; drag.current = null; if (d && e.type === "pointerup" && e.timeStamp - d.at < 90) stage.current?.let(d.speed); setYaw(Math.round(stage.current?.yaw ?? 38)); };
  const key = (e: KeyboardEvent) => {
    const by = e.key === "ArrowLeft" ? -15 : e.key === "ArrowRight" ? 15 : 0, tip = e.key === "ArrowUp" ? 8 : e.key === "ArrowDown" ? -8 : 0;
    if (!by && !tip) return;
    e.preventDefault(); if (by) stage.current?.turn(by); if (tip) stage.current?.tip(tip); setYaw(Math.round(stage.current?.yaw ?? 38));
  };
  return (
    <div ref={box} className={cx("plane-stage", state)} role="slider" tabIndex={0} aria-label={`${name} in 3D. Arrow keys turn it`} aria-valuemin={0} aria-valuemax={359} aria-valuenow={yaw} aria-valuetext={`Seen from ${side(yaw)}`}
      onKeyDown={key} onPointerDown={(e) => { try { e.currentTarget.setPointerCapture(e.pointerId); } catch { /* gone */ } drag.current = { x: e.clientX, y: e.clientY, at: e.timeStamp, speed: 0 }; }} onPointerMove={move} onPointerUp={up} onPointerCancel={up}>
      <span className="plane-hint" aria-hidden="true">Drag to turn</span>
    </div>
  );
}
