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

/**
 * The cabin window over an open flight: the sky at the plane's place and time, behind glass with a shade that carries
 * the Keepsky mark, in front of the same sky from edge to edge (OpenSky). Press it to pull the shade.
 */
export function CabinWindow({ flight: f, t }: { flight: Flight; t: Secs }) {
  const cancelled = phase(f, t) === "cancelled", [down, setDown] = useState(cancelled), o = outside(f, t);
  return (
    <button type="button" className={cx("win", down && "down")} aria-pressed={down} aria-label={`Window shade. Outside ${o.when}: ${o.words.toLowerCase()}`} onClick={() => setDown((x) => !x)}>
      <span className="win-unit" aria-hidden="true">
        <span className="win-cast" />
        <span className="win-pane">
          <img className="win-sky" src={SKY[o.under]} alt="" draggable={false} />
          {o.mix > 0.02 && <img className="win-sky" src={SKY[o.over]} alt="" draggable={false} style={{ opacity: o.mix }} />}
          <span className="win-glass" />
          <span className="win-shade"><img src={shadePicture} alt="" draggable={false} /></span>
        </span>
        <span className="win-rim" />
        {o.glow > 0.02 && <span className="win-sunlight" style={{ opacity: o.glow }} />}
      </span>
    </button>
  );
}

/** A window to look at, with no flight behind it: for a page that has nothing on it yet. */
export function StillWindow({ sky }: { sky: Sky }) {
  return <span className="win-still" aria-hidden="true"><img className="win-still-sky" src={SKY[sky]} alt="" /><span className="win-unit"><span className="win-cast" /><span className="win-pane"><img className="win-sky" src={SKY[sky]} alt="" /><span className="win-glass" /></span><span className="win-rim" /></span></span>;
}
