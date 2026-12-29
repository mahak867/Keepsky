// Airport weather reports from this app's own server. Nothing about the person or the flight is sent, only airport codes.
import { useEffect, useMemo, useState } from "react";
import { now, type Secs } from "../core/models";
import { readReport, type RawReport, type Report } from "../core/weather";
import { ensureSession } from "./api";
import { liveConfig } from "./provider";

const kept = new Map<string, { asked: Secs; report: Report | null }>();
const FRESH = 600;

async function ask(codes: string[]): Promise<void> {
  if (!(await liveConfig()).weather) return;
  const t = now(), missing = codes.filter((c) => t - (kept.get(c)?.asked ?? 0) > FRESH);
  if (!missing.length) return;
  await ensureSession();
  const r = await fetch(`/data/live/weather?airports=${missing.join()}`);
  if (!r.ok) return;
  const { reports } = (await r.json()) as { reports: RawReport[] };
  for (const c of missing) { const raw = reports.find((x) => x.icao === c); kept.set(c, { asked: t, report: raw ? readReport(raw, t) : null }); }
}

/** The latest reports for some airports (four-letter codes), checked every ten minutes while the page shows. */
export function useReports(codes: string[]): Map<string, Report> {
  const key = [...new Set(codes.filter((c) => /^[A-Z][A-Z0-9]{3}$/.test(c)))].sort().slice(0, 4).join(), [turn, setTurn] = useState(0);
  useEffect(() => {
    if (!key) return;
    let on = true;
    // Weather is an extra: without an answer nothing is said about it.
    const go = () => { if (!document.hidden) ask(key.split(",")).then(() => { if (on) setTurn((n) => n + 1); }, () => undefined); };
    go(); const every = setInterval(go, FRESH * 1000);
    return () => { on = false; clearInterval(every); };
  }, [key]);
  return useMemo(() => new Map(key.split(",").flatMap((c) => { const r = kept.get(c)?.report; return r ? [[c, r] as const] : []; })), [key, turn]);
}
