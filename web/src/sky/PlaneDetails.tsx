// One plane: its name over the picture of it, where to look for it, and what it is doing.
import type { ReactElement, ReactNode } from "react";
import { airProgress } from "../core/clock";
import { compassWords, type Coord } from "../core/geo";
import * as fmt from "../core/format";
import { code, type Secs } from "../core/models";
import { Link } from "../app/router";
import { RouteMap } from "../map/RouteMap";
import { cx, Icon, SampleTag } from "../ui";
import { fists, relative, roundFeet, sortOf, upWords, type Sighting } from "./logic";
import { typeName } from "./types";
import { PLANE_PATH } from "../ui/icons";

export const feet = (ft: number | null): string => (ft === null ? "Unknown" : `${fmt.number(roundFeet(ft))} ft`);
/** Close by, a decimal matters: "2.3 km". */
export function near(km: number, miles: boolean): string {
  const v = miles ? km / 1.609344 : km;
  return v < 10 ? `${fmt.number(v, 1)} ${miles ? "mi" : "km"}` : fmt.distance(km, miles);
}
export const speed = (kt: number | null, miles: boolean): string => (kt === null ? "Unknown" : miles ? `${fmt.number(kt * 1.150779)} mph` : `${fmt.number(kt * 1.852)} km/h`);

const mod = (a: number, n: number) => ((a % n) + n) % n;
const WAYS = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"];
/** A fist held out, seen from behind: four knuckles and a thumb. */
const Fist = ({ x, y, h }: { x: number; y: number; h: number }) => {
  const w = h * 1.3, k = w / 8;
  return <g className="fist" transform={`translate(${x - w / 2} ${y})`}><path d={`M${h * 0.18} ${h}H${w - h * 0.2}Q${w} ${h} ${w} ${h * 0.8}V${h * 0.3}${`q0-${h * 0.28}-${k}-${h * 0.28}t-${k} ${h * 0.28}`.repeat(4)}V${h * 0.8}Q0 ${h} ${h * 0.18} ${h}Z`} /><path className="thumb" d={`M${w * 0.1} ${h * 0.58}H${w * 0.55}q${h * 0.14} 0 ${h * 0.14} ${h * 0.14}t-${h * 0.14} ${h * 0.14}H${w * 0.34}`} /></g>;
};
/** The horizon ahead of you with the plane over it, and as many fists as it is up. */
function LookStrip({ s }: { s: Sighting }): ReactElement {
  const W = 340, H = 112, ground = H - 24, top = Math.max(38, Math.min(90, s.up + 14)), x = (b: number) => W / 2 + relative(b, s.bearing) * (W / 106), y = (up: number) => ground - ((ground - 8) * Math.max(0, up)) / top;
  const n = fists(s.up) ? Math.round(s.up / 10) : 0, ticks = Array.from({ length: 21 }, (_, i) => (Math.round(s.bearing / 5) - 10 + i) * 5).filter((b) => Math.abs(b - s.bearing) < 50), nearest = Math.round(s.bearing / 45) * 45;
  return (
    <svg className="sky-strip" viewBox={`0 0 ${W} ${H}`} aria-hidden="true">
      {[15, 30, 60].filter((u) => u < top).map((u) => <path key={u} className="level" d={`M12 ${y(u)}H${W - 12}`} />)}
      <path className="ground" d={`M4 ${ground}H${W - 4}`} />
      {/* A mark and its letters move as one. */}
      {ticks.map((b) => { const main = mod(b, 45) === 0; return <g key={b} transform={`translate(${x(b).toFixed(1)} 0)`}><path className={cx("tick", main && "main")} d={`M0 ${ground}v${main ? 8 : 4}`} />{main && <text className={cx(b === nearest && "on")} y={H - 2}>{WAYS[mod(b, 360) / 45]}</text>}</g>; })}
      {Array.from({ length: n }, (_, i) => <Fist key={i} x={W / 2} y={y((i + 1) * (s.up / n)) + 1} h={Math.max(4, y(0) - y(s.up / n) - 2)} />)}
      <g transform={`translate(${W / 2} ${Math.max(11, y(s.up) - (n ? 9 : 4))}) rotate(${s.plane.track !== null && Math.sin(((s.plane.track - s.bearing) * Math.PI) / 180) < 0 ? -90 : 90})`}><path className="there" transform="scale(.98) translate(-12 -12)" d={PLANE_PATH} /></g>
    </svg>
  );
}
/** "Climbing through 13,700 ft at 611 km/h, flying west." */
function Doing({ s, miles }: { s: Sighting; miles: boolean }): ReactElement {
  const p = s.plane, fpm = s.estimated ? null : p.climbFpm, bits: ReactNode[] = [], height = p.altitudeFt === null ? null : <b className="num">{feet(p.altitudeFt)}</b>;
  if (height && fpm !== null && Math.abs(fpm) > 200) bits.push(<><b>{fpm > 0 ? "Climbing" : "Descending"}</b> through {height}</>); else if (height) bits.push(fpm === null ? <>At {height}</> : <><b>Level</b> at {height}</>); else bits.push("Height not reported");
  if (p.speedKt !== null) bits.push(<>{height && fpm !== null && Math.abs(fpm) > 200 ? " at " : ", "}<b className="num">{speed(p.speedKt, miles).replace(" ", "\u00a0")}</b></>);
  if (p.track !== null) bits.push(<>, flying <b>{compassWords(p.track)}</b></>);
  return <p className="sky-doing">{bits.map((b, i) => <span key={i}>{b}</span>)}.</p>;
}

export function PlaneDetails({ s, from, t, miles, sample, onClose }: { s: Sighting; from: Coord & { name: string }; t: Secs; miles: boolean; sample: boolean; /** Where the plane fills the screen, its name and the way back stand over the picture. */ onClose?: () => void }): ReactElement {
  const p = s.plane, f = s.own, words = fists(s.up), made = f ? f.source === "demo" : sample, type = f?.aircraft?.model ?? typeName(p.type);
  return (
    <div className={cx("sky-one", f && "own")}>
      <header className="sky-name">
        <h2>{s.name}</h2>
        <p>{[s.airline, type ?? sortOf(s), p.military && "military", f && "your flight"].filter(Boolean).join(", ")}{made && <> <SampleTag /></>}</p>
      </header>
      <div className="sky-panes">
        <section className="glass sky-look" aria-label="Where to look">
          <div className="sky-look-head"><h3>Look {compassWords(s.bearing)}</h3><span className="num">{near(s.km, miles)}</span></div>
          <p>{upWords(s.up)}{words && <>, {words}</>}</p>
          <LookStrip s={s} />
        </section>
        <section className="glass sky-now" aria-label="What it is doing">
          <Doing s={s} miles={miles} />
          <p className="num">{[p.track !== null && `${Math.round(p.track)}°`, `${Math.round(s.up)}° up`, type && sortOf(s).toLowerCase(), p.registration ? `registration ${p.registration}` : "registration not reported"].filter(Boolean).join(", ")}</p>
          {f && <Link className="sky-route" to={`/flights/${f.id}`}><span className="code">{code(f.departure.airport)}<Icon name="next" size={16} />{code(f.arrival.airport)}</span><span>Open {f.number}</span></Link>}
          {f && (
            <RouteMap className="sky-map" label={`Map of ${f.number}`} controls={false} routes={[{
              id: f.id, from: f.departure.airport, to: f.arrival.airport, style: "active", progress: airProgress(f, t), plane: { at: p, track: p.track ?? 0, live: !s.estimated },
            }]} />
          )}
          <p className="caption">
            {made ? "This plane is made up, to show how the sky view works."
              : s.estimated ? "Placed from this flight's times, because it isn't sending a position we can see. It may be some way off."
              : `Position ${fmt.ago(p.seenAt, t)}, seen from ${from.name}.`}{words && " A fist at arm's length covers about 10° of sky."}
          </p>
        </section>
      </div>
      {onClose && <button type="button" className="glass sky-back" onClick={onClose}><Icon name="close" size={20} /><span className="vh">Close {s.name}</span></button>}
    </div>
  );
}
