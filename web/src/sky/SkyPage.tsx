// "What's that plane?": the sky over a place, with every plane in it. While live positions are switched off on the
// server the planes are made up and say so.
import { hasGraphicsCard } from "../ui/graphics";
import { APP_AIRPORT, APP_MILES, IN_APP } from "../app/inApp";
import { lazy, Suspense, useEffect, useMemo, useRef, useState, type ReactElement } from "react";
import { SettingsButton } from "../app/App";
import { useScreen } from "../app/router";
import { airports, loadAirports } from "../core/airports";
import { featured } from "../core/clock";
import { compassWords, type Coord } from "../core/geo";
import * as fmt from "../core/format";
import { code, type AirportRef } from "../core/models";
import { liveConfig, type LiveConfig } from "../data/provider";
import { flights, visible } from "../store/flights";
import { settings } from "../store/settings";
import { readJSON, useStore, writeJSON } from "../store/store";
import { Button, Chip, cx, Dialog, Empty, Field, Icon, IconButton, Notice, SampleTag, Skeleton, useNow, useOnline, useWide } from "../ui";
import { findMe, mayHaveCompass, SPOT_PROBLEM, useCompass, usePlanes, type SpotProblem } from "./live";
import { BAND_LABEL, kindChips, KIND_LABEL, LIGHT_LABEL, lightAt, overhead, passingSoon, RANGE_KM, relative, SAMPLE_AIRLINES, sampleSky, SIZE_LABEL, sortOf, type Band, type Kind, type Sighting, type Size } from "./logic";
import { feet, near, PlaneDetails, speed } from "./PlaneDetails";
import { BandMark, PlaneShape, SkyChart } from "./SkyChart";
import { isWet } from "../core/weather";
import { useReports } from "../data/weather";
import { groundAt, reporterFor, skyWeather } from "./scene/packs";
import { modelFor } from "./scene/models";
import { pictures } from "./scene/pictures";
import { typeName } from "./types";
import "./sky.css";

const modelled = (s: Sighting) => modelFor(s.plane.type) !== null;
const SkyScene = lazy(() => import("./scene/SkyScene"));

interface Spot extends Coord { name: string; here?: boolean }
const KEY = "contrail.sky.airport";
const FIRST: Spot = { lat: 51.4706, lon: -0.4619, name: "London Heathrow" };
const spotOf = (a: AirportRef): Spot => ({ lat: a.lat, lon: a.lon, name: `${a.city || a.name} (${code(a)})` });

/** Why this device got the round chart. "slow" is kept until the tab is closed; "none" is not, since graphics acceleration may be on by the next visit. */
type Why = "slow" | "none";
/** Chrome and its relatives draw 3D in a process of their own, so a slow picture leaves the page free. Elsewhere, without a graphics card, the page would stand still. */
const drawsApart = (): boolean => /Chrome\//.test(navigator.userAgent);
const KEPT_WHY = "keepsky.sky.chart", whyKept = (): Why | null => { try { const w = sessionStorage.getItem(KEPT_WHY); return w === "slow" ? w : null; } catch { return null; } }, keepWhy = (w: Why | null): void => { try { if (w) sessionStorage.setItem(KEPT_WHY, w); else sessionStorage.removeItem(KEPT_WHY); } catch { /* it is tried again next time */ } };

export default function SkyPage(): ReactElement {
  useScreen("Sky");
  const wide = useWide(), online = useOnline(), t = useNow(1), miles = useStore(settings, (s) => s.miles) || APP_MILES, hidden = useStore(settings, (s) => s.samplesHidden) || IN_APP;
  const state = useStore(flights, (s) => s), mine = visible(state, hidden);
  const [picked, setPicked] = useState<Spot | null>(null), [picking, setPicking] = useState(false), [finding, setFinding] = useState(false), [problem, setProblem] = useState<SpotProblem | null>(null);
  const [config, setConfig] = useState<LiveConfig | null>(null), [kind, setKind] = useState<Kind | null>(null), [chosen, setChosen] = useState<string>(), [putAway, setPutAway] = useState<string>();
  const compass = useCompass();
  useEffect(() => { let here = true; void liveConfig().then((c) => { if (here) setConfig(c); }); return () => { here = false; }; }, [online]);

  // Your spot this visit, else the airport picked last time, else where your next flight leaves from.
  const usual = useMemo(() => {
    const saved = airports?.get(readJSON<string>(KEY, "")) ?? (APP_AIRPORT ? airports?.get(APP_AIRPORT) : undefined), next = featured(mine)?.departure.airport;
    return saved ? spotOf(saved) : next ? spotOf(next) : FIRST;
  }, [state.ready, state.own, hidden]); // Not on every refresh: the sky shouldn't move to another city by itself.
  const spot = picked ?? usual, ready = config !== null && (state.ready || state.failed);

  const source = config?.planes ?? null, feed = usePlanes(ready && source ? spot : null);
  const live = Boolean(source) && !feed.off;
  const all = useMemo((): Sighting[] => {
    if (!ready) return [];
    if (live) return overhead(spot, feed.planes, t, mine.filter((f) => f.source !== "demo"), feed.trails);
    const made = sampleSky(spot, t);
    return overhead(spot, made.planes, t, mine, made.trails, SAMPLE_AIRLINES);
  }, [ready, live, spot, feed.planes, feed.trails, t, mine]);
  const chips = kindChips(all), filter = chips.some((c) => c.kind === kind) ? kind : null, list = filter ? all.filter((s) => s.kind === filter) : all;
  const open = all.find((s) => s.id === chosen);
  const heading = compass.heading ?? 0, facing = compass.heading !== null, light = lightAt(spot, t);
  const soon = passingSoon(spot, all), soonPlane = soon && all.find((s) => s.id === soon.id);
  const pack = useMemo(() => groundAt(spot), [spot]), [chart, setChart] = useState(() => whyKept() ?? (hasGraphicsCard() || drawsApart() ? null : "slow")), [insist, setInsist] = useState(false), reporter = useMemo(() => reporterFor(spot, airports?.all ?? []), [spot, state.ready]), reports = useReports(reporter ? [reporter.icao] : []), report = reporter && reports.get(reporter.icao), weather = useMemo(() => skyWeather(report, Boolean(pack.world)), [report, pack]);
  const scene = chart === null;
  const waiting = live && feed.answeredAt === null && !feed.problem, stale = live && feed.problem !== null && feed.answeredAt !== null && t - feed.answeredAt > 15;

  const here = async () => {
    setFinding(true); setProblem(null);
    try { setPicked({ ...(await findMe()), name: "your location", here: true }); setChosen(undefined); } catch (e) { setProblem(e as SpotProblem); }
    setFinding(false);
  };
  const pickAirport = (a: AirportRef) => { writeJSON(KEY, code(a)); setPicked(spotOf(a)); setProblem(null); setPicking(false); setChosen(undefined); };

  const close = () => { const id = chosen; setChosen(undefined); if (id) requestAnimationFrame(() => document.querySelector<HTMLElement>(`[data-plane="${CSS.escape(id)}"]`)?.focus({ preventScroll: true })); };
  const pick = (id: string) => { setChosen(id); if (scene) scrollTo({ top: 0, behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" }); };
  useEffect(() => { if (!open || !scene) return; const key = (e: KeyboardEvent) => { if (e.key === "Escape" && !document.querySelector("dialog[open]")) close(); }; addEventListener("keydown", key); return () => removeEventListener("keydown", key); });

  // The app's Back closes what is open here before it leaves the sky.
  useEffect(() => {
    if (!IN_APP) return;
    window.keepskyBack = () => { if (picking) setPicking(false); else if (open) close(); };
    window.KeepskyApp?.covers(picking || Boolean(open));
  });

  const notice = !live && <Notice icon={online ? "info" : "offline"}><p><SampleTag /> <b>{online ? "Live positions aren't switched on yet." : "You're offline."}</b> {online ? "The planes here are made up, to show how it works." : "Live positions need a connection. The planes here are made up."}{all.some((s) => s.own && s.own.source !== "demo") && " Your own flights are real, placed from their times."}</p></Notice>;
  const place = (
    <section className="sky-place" aria-label="Where you're looking from">
      <p><Icon name={spot.here ? "locate" : "target"} size={18} /><span>Looking up from <b>{spot.name}</b></span></p>
      <div className="row">
        {/* The app asks for no location, so it has none to give. */}
        {!IN_APP && <Button kind="tint" small icon="locate" busy={finding} onClick={() => void here()}>{finding ? "Finding you" : spot.here ? "Find me again" : "Use my location"}</Button>}
        <Button kind="quiet" small icon="search" onClick={() => setPicking(true)}>Pick an airport</Button>
      </div>
      {!IN_APP && <p className="muted caption">{live ? `Your location stays in this browser. Only a spot rounded to about a kilometre is sent, to look up the planes there.` : "Your location stays in this browser and isn't saved or sent."}</p>}
    </section>
  );
  const alerts = <>
    {problem && <Notice icon="locate" tone="warn" action={<IconButton icon="close" label="Dismiss" size={18} onClick={() => setProblem(null)} />}><p role="alert">{SPOT_PROBLEM[problem]}</p></Notice>}
    {live && feed.problem && (stale || feed.answeredAt === null) && (
      <Notice icon={feed.problem === "offline" ? "offline" : "clock"} tone="warn" action={<Button kind="plain" small onClick={feed.retry}>Try again</Button>}>
        <p role="status">{feed.problem === "offline" ? "Can't reach the live positions. Check your connection." : "The live positions are busy. They'll be asked again shortly."}{feed.answeredAt !== null && ` These planes are where they were seen ${fmt.ago(feed.answeredAt, t)}.`}</p>
      </Notice>
    )}
    {soonPlane && soonPlane.id !== putAway && !open && (
      <div className="sky-soon"><Icon name="up" size={20} /><button type="button" onClick={() => pick(soonPlane.id)}>Look up: <b>{soonPlane.name}</b> passes nearly overhead in about <span className="num">{soon!.seconds}</span> seconds{!live && " (sample)"}</button><IconButton icon="close" label="Dismiss" size={18} onClick={() => setPutAway(soonPlane.id)} /></div>
    )}
  </>;
  const kinds = chips.length > 0 && <div className="chips sky-chips" role="group" aria-label="Kinds of plane"><Chip on={!filter} count={all.length} onClick={() => setKind(null)}>All</Chip>{chips.map((c) => <Chip key={c.kind} on={filter === c.kind} count={c.count} onClick={() => setKind(filter === c.kind ? null : c.kind)}>{KIND_LABEL[c.kind]}</Chip>)}</div>;
  const turn = mayHaveCompass() && (
    <div className="sky-compass">
      <Button kind={facing ? "tint" : "quiet"} small icon="locate" aria-pressed={facing} busy={compass.state === "waiting"} onClick={facing ? compass.stop : compass.start}>{facing ? "Turning with your phone" : "Turn with my phone"}</Button>
      <p className="muted caption" role="status">{compass.state === "denied" ? "Your phone said no to motion access, so north stays at the top." : compass.state === "none" ? "No compass reading arrived, so north stays at the top." : facing ? `Facing ${compassWords(heading)}. Hold the phone flat.` : ""}</p>
    </div>
  );
  const planes = (
    <section className={cx("sky-list", scene ? "glass" : "card")} aria-label="Planes, nearest first">
      <h2>Nearest first {!live && <SampleTag />}</h2>
      {waiting ? <div className="stack" aria-busy="true"><span className="vh" role="status">Looking for planes</span><Skeleton h={56} /><Skeleton h={56} /><Skeleton h={56} /></div>
        : list.length ? <ul>{list.map((s) => <Row key={s.id} s={s} heading={heading} miles={miles} pictured={scene && modelled(s)} on={s.id === chosen} onPick={() => (s.id === chosen ? close() : pick(s.id))} />)}</ul>
        : feed.problem && live ? <Empty icon="clock" level={3} title="No answer yet">Planes will show here as soon as one comes.</Empty>
        : <Empty icon="sky" level={3} title="No planes up there right now" actions={<Button kind="quiet" onClick={() => setPicking(true)}>Try a busier place</Button>}>Nothing is flying within {fmt.distance(RANGE_KM, miles)} of {spot.name}. This keeps looking.</Empty>}
    </section>
  );
  const credit = live && source && <p className="muted caption">Positions from <a href={source.credit} rel="noreferrer" target="_blank">{source.name}</a>{feed.answeredAt !== null && `, updated ${fmt.ago(feed.answeredAt, t)}`}.</p>;
  const details = open && <PlaneDetails s={open} from={spot} t={t} miles={miles} sample={!live} onClose={scene || wide ? close : undefined} />;
  const said = `${live ? "" : "Sample. "}The sky from above, ${facing ? "facing the way you face" : "facing north"}. ${fmt.plural(list.length, "plane")}, also in the list.`;

  // With land to show, the sky fills the window and everything else is glass on top of it.
  if (ready && scene) return (
    <div className={cx("page sky sky-full", open && "close")}>
      <Suspense fallback={<div className="sky3" aria-busy="true" />}>
        <SkyScene at={spot} pack={pack} list={list} t={t} heading={heading} facing={facing} weather={weather} selected={open?.id} onPick={pick} gentle={insist || !hasGraphicsCard()} insist={insist} onTrouble={(w) => { if (w === "slow") keepWhy(w); setChart(w); }} keep={wide ? KEEP_WIDE : KEEP_PHONE} label={said} />
      </Suspense>
      <div className="page-inner">
        <div className="sky-front">
          {!open && <><header className="page-head"><h1>What's that plane?</h1><SettingsButton /></header>
            <p className="sky-air"><Icon name={weather.kind !== "clear" ? "rain" : light === "night" || light === "twilight" ? "moon" : "sun"} size={16} />{report && isWet(report) ? report.words : LIGHT_LABEL[light]}, within {fmt.distance(RANGE_KM, miles)} of {spot.name}{!live && <SampleTag />}</p>{kinds}</>}
          {open && <h1 className="vh">What's that plane?</h1>}
          {alerts}
          {details}
          {!open && <div className="sky-gap">{turn}</div>}
        </div>
        <div className="sky-side">{planes}<div className="glass sky-more">{place}{notice}{credit}<p className="muted caption">Land: contains modified Copernicus Sentinel data 2025 and 2026. Heights: Mapzen terrain tiles.</p></div></div>
      </div>
      {picking && <AirportPicker onPick={pickAirport} onClose={() => setPicking(false)} />}
    </div>
  );
  return (
    <div className="page sky"><div className="page-inner">
      <header className="page-head"><h1>What's that plane?</h1><SettingsButton /></header>
      {!ready ? <div className="sky-grid" aria-busy="true"><span className="vh" role="status">Loading the sky</span><Skeleton h={360} r="50%" /><div className="stack"><Skeleton h={80} r={18} /><Skeleton h={80} r={18} /><Skeleton h={80} r={18} /></div></div> : <>
        {notice}{place}{alerts}{kinds}
        <div className="sky-grid">
          <section className="sky-left" aria-label="Sky chart">
            <div className="sky-caption"><span><Icon name={light === "night" || light === "twilight" ? "moon" : "sun"} size={16} />{LIGHT_LABEL[light]}</span>{!live && <SampleTag />}<span><Icon name="target" size={16} />Within {fmt.distance(RANGE_KM, miles)}</span></div>
            <SkyChart at={spot} list={list} t={t} heading={heading} facing={facing} wide={wide} selected={chosen} onPick={setChosen}
              label={`${live ? "" : "Sample. "}Round chart of the sky with ${facing ? "the way you face" : "north"} at the top. ${fmt.plural(list.length, "plane")}, also in the list.`} />
            {chart === "slow" ? <div className="sky-why"><p className="muted caption">The 3D sky draws slowly on this device, so here is the chart.</p><Button kind="quiet" small onClick={() => { keepWhy(null); setInsist(true); setChart(null); }}>Show the 3D sky</Button></div>
              : <p className="muted caption">This browser isn't drawing 3D, so here is the chart. On a computer, turning on graphics acceleration in the browser's settings usually brings the 3D sky back.</p>}
            {turn}
            <Key />
          </section>
          <div className="stack">
            {wide && open && <section className="card sky-panel" aria-label={`Details of ${open.name}`}>{details}</section>}
            {planes}{credit}
          </div>
        </div>
      </>}
      {!wide && open && <Dialog title={open.name} onClose={() => setChosen(undefined)}>{details}</Dialog>}
      {picking && <AirportPicker onPick={pickAirport} onClose={() => setPicking(false)} />}
    </div></div>
  );
}
/** What the bars, the list and the panels cover, so the sky sits in the open part. */
const KEEP_WIDE = { left: 24, right: 424, top: 180, bottom: 96 }, KEEP_PHONE = { left: 0, right: 0, top: 178, bottom: 250 };

/** A plane's own picture, drawn by the 3D sky as you would see it from here. */
function Picture({ id }: { id: string }): ReactElement {
  const el = useRef<HTMLCanvasElement>(null);
  useEffect(() => { const mine = { el: el.current!, done: "" }; pictures.set(id, mine); return () => { if (pictures.get(id) === mine) pictures.delete(id); }; }, [id]);
  return <canvas ref={el} className="sky-pic" aria-hidden="true" />;
}

function Row({ s, heading, miles, on, pictured, onPick }: { s: Sighting; heading: number; miles: boolean; on: boolean; pictured: boolean; onPick: () => void }): ReactElement {
  const p = s.plane, fpm = p.climbFpm ?? 0;
  return (
    <li><button type="button" data-plane={s.id} className={cx("sky-row", s.own && "own")} aria-pressed={on} onClick={onPick}>
      <span className="sky-shape">{pictured ? <Picture id={s.id} /> : <PlaneShape size={s.size} px={{ light: 34, regional: 46, narrow: 54, wide: 66 }[s.size]} turn={p.track === null ? 0 : relative(p.track, heading)} />}</span>
      <span className="sky-who">
        <span><b className="truncate">{s.name}</b><b className="num">{near(s.km, miles)}</b></span>
        <span><span className="truncate">{s.own ? `Your flight ${s.own.number}` : (s.airline ?? sortOf(s))}</span><span>{compassWords(s.bearing)}</span></span>
        <span className="quiet num">{[s.own ? `${code(s.own.departure.airport)} to ${code(s.own.arrival.airport)}` : (typeName(p.type) ?? (s.airline ? sortOf(s) : "Type not reported")), `${Math.round(s.up)}° up`, s.estimated && "estimated"].filter(Boolean).join(", ")}</span>
        <span className="quiet num">{feet(p.altitudeFt)}{Math.abs(fpm) > 200 && <> <Icon name={fpm > 0 ? "up" : "fall"} size={12} stroke={2.6} /><span className="vh">{fpm > 0 ? "climbing" : "descending"}</span></>}, {speed(p.speedKt, miles)}</span>
      </span>
    </button></li>
  );
}

function Key(): ReactElement {
  return (
    <section className="card sky-key" aria-label="Key">
      <div><h2 className="card-title">Height</h2><ul>{(["low", "mid", "high"] as Band[]).map((b) => <li key={b} className={`band-${b}`}><svg width={18} height={18} viewBox="-6 -6 12 12" aria-hidden="true"><BandMark band={b} /></svg>{BAND_LABEL[b]}</li>)}<li><i><Icon name="up" size={13} stroke={2.4} /><Icon name="fall" size={13} stroke={2.4} /></i>Climbing, descending</li></ul></div>
      <div><h2 className="card-title">Size</h2><ul>{(["light", "regional", "narrow", "wide"] as Size[]).map((x, i) => <li key={x}><i><PlaneShape size={x} px={15 + i * 2} /></i>{SIZE_LABEL[x]}</li>)}</ul></div>
    </section>
  );
}

function AirportPicker({ onPick, onClose }: { onPick: (a: AirportRef) => void; onClose: () => void }): ReactElement {
  const [q, setQ] = useState(""), [db, setDb] = useState(airports), [failed, setFailed] = useState(false);
  const load = () => { setFailed(false); loadAirports().then(setDb, () => setFailed(true)); };
  useEffect(load, []);
  const found = q.trim() && db ? db.search(q, 12) : [];
  return (
    <Dialog title="Pick an airport" onClose={onClose}>
      <Field label="City, airport or code">{(f) => <input {...f} className="input" type="search" value={q} onChange={(e) => setQ(e.target.value)} autoFocus autoComplete="off" spellCheck={false} placeholder="Tokyo or HND" enterKeyHint="search" onKeyDown={(e) => { if (e.key === "Enter" && found[0]) onPick(found[0]); }} />}</Field>
      <p className="vh" role="status">{q.trim() && db ? fmt.plural(found.length, "airport") : ""}</p>
      {failed ? <Notice icon="offline" tone="warn" action={<Button kind="plain" small onClick={load}>Try again</Button>}>The airport list didn't load.</Notice>
        : found.length ? <ul className="sky-airports">{found.map((a) => <li key={a.icao || a.iata}><button type="button" onClick={() => onPick(a)}><b className="code">{code(a)}</b><span className="truncate"><span className="truncate">{a.city || a.name}</span><small className="muted truncate">{a.name}, {a.country}</small></span></button></li>)}</ul>
        : <p className="muted foot">{q.trim() ? (db ? "No airport matches that. Try the city or its three-letter code." : "Loading the airport list.") : "The sky over it is what you'll see."}</p>}
    </Dialog>
  );
}
