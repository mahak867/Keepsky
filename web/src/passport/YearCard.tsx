// "Your year in one picture": a small copy of the card on the logbook, and the whole of it to save or share.
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";
import { go } from "../app/router";
import { ADDRESS, NAME } from "../early/brand";
import * as fmt from "../core/format";
import type { Flight } from "../core/models";
import { land, loadLand } from "../map/land";
import { globeStill, type StillGlobe } from "../map/still";
import { isSample } from "../store/flights";
import { Button, Dialog, Segmented, toast, useScheme } from "../ui";
import { flownRoutes, yearOf, yearRecap, type FlownRoute, type YearRecap } from "./stats";
import { CARD, cardFonts, cardView, drawYear, SCENE, type Look } from "./draw";

const LOOKS = [{ id: "dark", label: "Dark" }, { id: "light", label: "Light" }] as const;
let icon: HTMLImageElement | null = null;
/** The same object for as long as it says the same, so the clock's tick on the page behind doesn't draw it all again. */
function useSame<T>(v: T): T { const key = JSON.stringify(v), kept = useRef({ key, v }); if (kept.current.key !== key) kept.current = { key, v }; return kept.current.v; }
const globes = new Map<string, Promise<StillGlobe | null>>();
const pause = (ms: number) => new Promise<void>((ok) => { setTimeout(ok, ms); });
/** The satellite globe for these routes, or null where it can't be had. Kept for the other look of the same card; one
 *  that failed, or lacks a part, is tried again after half a minute. */
function globeFor(routes: FlownRoute[], scale: number): Promise<StillGlobe | null> {
  const v = cardView(routes), key = JSON.stringify([v, scale]), had = globes.get(key);
  if (had) return had;
  const p = globeStill({ size: SCENE, scale, ...v }).catch(() => null);
  void p.then((x) => { if (!x?.whole) setTimeout(() => { if (globes.get(key) === p) globes.delete(key); }, 30_000); });
  // A full one takes about 5 MB, so only the last few stay.
  globes.set(key, p); if (globes.size > 3) globes.delete(globes.keys().next().value!);
  return p;
}
/** Draws the card, and again as its type, the Earth and the icon arrive. `settled` gets it once they have, null when it
 *  can't be drawn, and nothing when it is being made anew. Nothing is fetched for it before it is near the screen. */
function useCard(r: YearRecap, routes: FlownRoute[], look: Look, sample: boolean, scale: number, settled?: (c: HTMLCanvasElement | null | undefined) => void) {
  const ref = useRef<HTMLCanvasElement>(null), after = useRef(settled);
  after.current = settled;
  useEffect(() => {
    const canvas = ref.current; if (!canvas) return;
    let on = true, done = false, earth: StillGlobe | null = null;
    after.current?.(undefined);
    const draw = () => {
      if (!on) return;
      try { drawYear(canvas, r, routes, { look, scale, sample, earth: earth?.picture ?? null, land: scale < 1 ? land.low : land.high ?? land.low, icon: icon?.complete && icon.naturalWidth ? icon : null, brand: NAME, site: new URL(ADDRESS).host }); if (done) after.current?.(canvas); } catch { after.current?.(null); }
    };
    if (!icon) { icon = new Image(); icon.src = "/icons/icon-192.png"; }
    if (!icon.complete) icon.addEventListener("load", draw, { once: true });
    const start = async () => {
      await cardFonts(); draw();
      const saver = (navigator as { connection?: { saveData?: boolean } }).connection?.saveData;
      earth = scale < 1 && saver ? null : await globeFor(routes, scale);
      // Without it, the drawn Earth.
      // Without it, the drawn Earth. Neither that nor the icon may keep the picture waiting for long.
      if (on && !earth) await Promise.race([loadLand(draw), pause(5_000)]);
      await Promise.race([icon!.decode().catch(() => undefined), pause(1_500)]);
      canvas.dataset.earth = earth ? "satellite" : "drawn"; done = true; draw();
    };
    const near = new IntersectionObserver((seen) => { if (seen.some((x) => x.isIntersecting)) { near.disconnect(); void start(); } }, { rootMargin: "300px" });
    near.observe(canvas);
    return () => { on = false; near.disconnect(); };
  }, [r, routes, look, sample, scale]);
  return ref;
}

export function YearCard({ all, year, miles }: { all: Flight[]; year: number; miles: boolean }): ReactElement | null {
  const [open, setOpen] = useState(false);
  const r = useSame(useMemo(() => yearRecap(all, year, { km: (n) => fmt.distance(n, miles), number: (n) => fmt.number(n), delay: fmt.delay, plural: fmt.plural }), [all, year, miles]));
  const mine = useMemo(() => all.filter((f) => yearOf(f) === year), [all, year]), routes = useSame(useMemo(() => flownRoutes(mine), [mine])), sample = mine.some(isSample);
  if (!r) return null;
  return (
    <section className="year-strip card" aria-labelledby="year-strip">
      <Small r={r} routes={routes} sample={sample} />
      <div className="year-words"><h2 id="year-strip">Your {year} in one picture</h2><p className="foot muted">{sample ? "Here's how it looks with sample trips. Yours is made on this device from your own flights." : "Made from your own flights, on this device. No names, dates or booking codes on it."}</p>
        <Button kind="tint" small icon="image" onClick={() => setOpen(true)}>Open your {year} card</Button></div>
      {open && <Full r={r} routes={routes} sample={sample} onClose={() => setOpen(false)} />}
    </section>
  );
}
function Small({ r, routes, sample }: { r: YearRecap; routes: FlownRoute[]; sample: boolean }): ReactElement {
  const look = useScheme();
  return <canvas ref={useCard(r, routes, look, sample, 0.28)} width={CARD.w * 0.28} height={CARD.h * 0.28} className="year-small" aria-hidden="true" />;
}
function Full({ r, routes, sample, onClose }: { r: YearRecap; routes: FlownRoute[]; sample: boolean; onClose: () => void }): ReactElement {
  const [look, setLook] = useState<Look>("dark"), [file, setFile] = useState<File | null>(null), [busy, setBusy] = useState(false), [failed, setFailed] = useState(false), turn = useRef(0);
  const ref = useCard(r, routes, look, sample, 1, (c) => {
    // Ready before the tap, because a share sheet only opens straight from one.
    const mine = ++turn.current;
    if (c === undefined) { setFile(null); setFailed(false); return; }
    if (!c) { setFailed(true); return; }
    if (!sample) c.toBlob((b) => { if (mine !== turn.current) return; setFailed(!b); setFile(b && new File([b], `${NAME.toLowerCase()}-${r.year}.png`, { type: "image/png" })); }, "image/png");
  });
  const pick = (l: Look) => { if (l === look) return; turn.current++; setFile(null); setLook(l); };
  useEffect(() => () => { turn.current = -1; }, []);
  const canShare = Boolean(file && navigator.canShare?.({ files: [file] }));
  const save = () => {
    if (!file) return;
    const a = document.createElement("a"); a.href = URL.createObjectURL(file); a.download = file.name; a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 120_000);
  };
  const share = async () => {
    if (!file) return;
    setBusy(true);
    try { await navigator.share({ files: [file] }); } catch (e) { if ((e as Error).name !== "AbortError") toast("Couldn't share it. Save the picture instead."); }
    setBusy(false);
  };
  return (
    <Dialog title={`Your ${r.year} card`} onClose={onClose} wide>
      <div className="year-full">
        <canvas ref={ref} width={CARD.w} height={CARD.h} role="img" aria-label={r.words} aria-busy={!sample && !file && !failed} />
        <div className="year-do">
          <Segmented label="Look of the card" options={LOOKS} value={look} onChange={pick} />
          {sample ? (
            <><p className="foot muted">This one shows sample trips. Add a flight you've taken and the card is yours to save.</p><Button icon="plus" onClick={() => { onClose(); go("/passport?add=1"); }}>Add a flight</Button></>
          ) : (
            <>{canShare && <Button icon="share" busy={busy} onClick={() => void share()}>Share</Button>}<Button kind={canShare ? "quiet" : "primary"} icon="down" disabled={!file} onClick={save}>{file || failed ? "Save picture" : "Making your picture"}</Button>{failed && <p className="foot" role="alert">The picture couldn't be made in this browser. A screenshot of it works too.</p>}<p className="foot muted">Sized for a phone screen or a story. Sharing is up to you: nothing leaves this device until you do.</p></>
          )}
        </div>
      </div>
    </Dialog>
  );
}
