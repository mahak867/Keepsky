// The download page for the Android test version (android.html). Everything on it works without this script; it only
// helps somebody who opened the page on something else than an Android phone.
import "@fontsource-variable/inter/wght.css";
import "@fontsource-variable/nunito/wght.css";
import "../styles/tokens.css";
import "../styles/base.css";
import "../styles/ui.css";
import "./android.css";
import qrcode from "qrcode-generator";
import { ADDRESS } from "../early/brand";

const agent = navigator.userAgent;
// An iPad says that it is a Mac, but a Mac has no touch screen.
const apple = /iPhone|iPad|iPod/.test(agent) || (/Macintosh/.test(agent) && navigator.maxTouchPoints > 1);
if (!/Android/.test(agent)) {
  const words = document.getElementById("elsewhere")!;
  words.hidden = false;
  words.textContent = apple
    ? "This one is for Android. An iPhone can't open it. Keepsky in the browser works on both."
    : "Open this page on your Android phone. Its camera can read this code:";
  if (!apple) {
    const code = qrcode(0, "M");
    code.addData(`${ADDRESS}/android`);
    code.make();
    const n = code.getModuleCount(), quiet = 3, ns = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(ns, "svg"), path = document.createElementNS(ns, "path");
    svg.setAttribute("viewBox", `0 0 ${n + 2 * quiet} ${n + 2 * quiet}`);
    svg.setAttribute("role", "img");
    svg.setAttribute("aria-label", "QR code with the address of this page");
    let d = "";
    for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (code.isDark(y, x)) d += `M${x + quiet} ${y + quiet}h1v1h-1z`;
    path.setAttribute("d", d);
    svg.append(path);
    const box = document.getElementById("qr")!;
    box.append(svg);
    box.hidden = false;
  }
  const button = document.getElementById("download")!;
  button.classList.replace("btn-primary", "btn-quiet");
  button.textContent = "Download the file anyway";
}
