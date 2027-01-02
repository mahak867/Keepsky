import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "@fontsource-variable/inter/wght.css";
import "./styles/fonts.css";
import "./styles/tokens.css";
import "./styles/base.css";
import "./styles/ui.css";
import "./styles/shell.css";
import "./store/settings";
import { App } from "./app/App";
import { fitApp, IN_APP } from "./app/inApp";
import { checkUnread } from "./feed/unread";
import { bringOver } from "./move/bring";
import { onFlightsEdited, refresh, start } from "./store/flights";
import { readJSON } from "./store/store";
import { loadPlan } from "./premium/plan";
import { syncNow } from "./sync/sync";
import { hasGraphicsCard } from "./ui/graphics";

// Glass blurs what is behind it again for every frame, so a device that has to do that by hand gets plain panels.
if (!hasGraphicsCard()) document.documentElement.dataset["plain"] = "";

fitApp();

createRoot(document.getElementById("root")!).render(<StrictMode><App /></StrictMode>);

if (IN_APP) {
  // The app keeps the flights, the friends and the plan itself. All this page needs is the list of airports.
  void start();
} else {
  void bringOver();
  // Only someone who compares with a friend has this key; everyone else never loads the code behind it.
  const shareTotals = () => { try { if (localStorage.getItem("contrail.card") === null) return; } catch { return; } void import("./friends/store").then((m) => m.keepFresh()).catch(() => undefined); };
  let edited: ReturnType<typeof setTimeout> | undefined;
  onFlightsEdited(() => { clearTimeout(edited); edited = setTimeout(shareTotals, 5_000); });
  void start().then(() => {
    void syncNow(); void refresh(); shareTotals();
    // A link whose flight was removed goes with it. The code for it loads only where a link was made.
    if (Object.keys(readJSON<object>("contrail.links", {})).length) void import("./flights/share/link").then((m) => m.tidyLinks(Date.now() / 1000)).catch(() => undefined);
  });
  void loadPlan();
  void checkUnread();
  // Check again when the page comes back into view, and every minute while it is showing.
  const tick = () => { if (!document.hidden) { void refresh(); void syncNow(); void loadPlan(); void checkUnread(); shareTotals(); } };
  setInterval(tick, 60_000);
  document.addEventListener("visibilitychange", tick);
  addEventListener("online", () => { void refresh(); void syncNow(true); });
  if ("serviceWorker" in navigator && import.meta.env.PROD) addEventListener("load", () => void navigator.serviceWorker.register("/sw.js").catch(() => undefined));
}
