/** Keepsky's Android app shows the Sky page inside itself: `/sky?in=app&top=32&bottom=100&at=MAA&miles=1`. The app draws its own bars, so the page leaves ours out and keeps clear of theirs. */
const asked = new URLSearchParams(location.search);
export const IN_APP = location.pathname === "/sky" && asked.get("in") === "app";

const px = (name: string): string => `${Math.max(0, Math.min(400, Number(asked.get(name)) || 0))}px`;
/** The airport to look up from, until another one is picked. */
export const APP_AIRPORT = IN_APP ? (asked.get("at") ?? "").slice(0, 4).toUpperCase() : "";
export const APP_MILES = IN_APP && asked.get("miles") === "1";

/** What the app offers the page. Nothing but telling it that there is something for Back to close. */
interface Host { covers(something: boolean): void }
declare global { interface Window { KeepskyApp?: Host; keepskyBack?: () => void } }

export function fitApp(): void {
  if (!IN_APP) return;
  const root = document.documentElement; root.dataset["inApp"] = "";
  root.style.setProperty("--in-top", px("top")); root.style.setProperty("--in-bottom", px("bottom"));
}
