import { useState, type CSSProperties } from "react";
import type { Flight, Secs } from "../../core/models";
import { phase } from "../../core/clock";
import { cx } from "../../ui";
import { outside, type Sky } from "./light";
import day from "./sky-day.webp";
import dusk from "./sky-dusk.webp";
import night from "./sky-night.webp";
import sun from "./sky-sun.webp";
import shadePicture from "./shade.svg";
import rimDark from "./rim-dark.webp";
import rimLight from "./rim-light.webp";
import "./window.css";

const SKY: Record<Sky, string> = { night, dusk, sun, day };
/** Everything the window needs, to fetch before the first one opens. */
export const WINDOW_PICTURES = [shadePicture, rimLight, rimDark, night, dusk, sun, day];

/** The light of each sky, for what lies under it. */
const LIGHT: Record<Sky, string> = { night: "#33507f", dusk: "#b0668f", sun: "#eaa873", day: "#7db4ea" };
/** The colour the sky outside gives the page: `--day` on the element that holds the window and the details. */
export function dayLight(f: Flight, t: Secs): CSSProperties {
  const o = outside(f, t);
  return { "--day": `color-mix(in oklab, ${LIGHT[o.over]} ${Math.round(o.mix * 100)}%, ${LIGHT[o.under]})` } as CSSProperties;
}
/** The same sky from edge to edge, behind the window and down under the details. */
export function OpenSky({ flight: f, t }: { flight: Flight; t: Secs }) {
  const o = outside(f, t);
  return <div className="open-sky" aria-hidden="true"><img src={SKY[o.under]} alt="" draggable={false} />{o.mix > 0.02 && <img src={SKY[o.over]} alt="" draggable={false} style={{ opacity: o.mix }} />}</div>;
}
/** The sky from edge to edge is a trial, only for pictures until it is chosen (e2e/screens.spec.ts). */
export const EDGE = document.documentElement.dataset.sky === "edge";

/**
 * The cabin window over an open flight: the sky at the plane's place and time, behind glass with a shade that carries
 * the Keepsky mark. One window on a phone, a row of three on a computer. Press it to pull the shade.
 */
export function CabinWindow({ flight: f, t, count }: { flight: Flight; t: Secs; count: 1 | 3 }) {
  const cancelled = phase(f, t) === "cancelled", [down, setDown] = useState(cancelled), o = outside(f, t);
  return (
    <button type="button" className={cx("win", count === 3 && "win-row", down && "down")} aria-pressed={down} aria-label={`Window shade. Outside ${o.when}: ${o.words.toLowerCase()}`} onClick={() => setDown((x) => !x)}>
      <span className="win-wall" />
      {Array.from({ length: count }, (_, i) => (
        <span key={i} className="win-unit" data-window={count === 1 || i === 1 ? "main" : "side"} style={{ "--i": i } as CSSProperties} aria-hidden="true">
          <span className="win-pane">
            <img className="win-sky" src={SKY[o.under]} alt="" draggable={false} />
            {o.mix > 0.02 && <img className="win-sky" src={SKY[o.over]} alt="" draggable={false} style={{ opacity: o.mix }} />}
            <span className="win-glass" />
            <span className="win-shade"><img src={shadePicture} alt="" draggable={false} /></span>
          </span>
          <span className="win-rim" />
          {o.glow > 0.02 && <span className="win-sunlight" style={{ opacity: o.glow }} />}
        </span>
      ))}
    </button>
  );
}
