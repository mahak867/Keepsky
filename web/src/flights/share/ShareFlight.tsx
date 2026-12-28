// "Share flight": the flight as a picture to send or save, and its text for where a picture can't go. All of it is made
// here; nothing leaves the device until the person sends it.
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";
import * as fmt from "../../core/format";
import type { Flight, Secs } from "../../core/models";
import { ADDRESS, NAME } from "../../early/brand";
import { land, loadLand } from "../../map/land";
import { globeStill } from "../../map/still";
import { Button, Dialog, toast } from "../../ui";
import { shareText } from "../logic";
import { drawPicture, EARTH, PICTURE, pictureFonts, pictureView } from "./draw";
import { cardFacts } from "./facts";
import "./share.css";

const pause = (ms: number) => new Promise<void>((ok) => { setTimeout(ok, ms); });
const quiet = (e: unknown) => (e as Error).name === "AbortError";

export default function ShareFlight({ flight, t, onClose }: { flight: Flight; t: Secs; onClose: () => void }): ReactElement {
  // As the flight stood when this was opened: a picture that changed on its own could be sent half looked at.
  const [f] = useState(flight), facts = useMemo(() => cardFacts(f, t), [f]), text = shareText(f, fmt.time, fmt.day);
  const ref = useRef<HTMLCanvasElement>(null), [file, setFile] = useState<File | null>(null), [failed, setFailed] = useState(false), [busy, setBusy] = useState(false);
  useEffect(() => {
    const canvas = ref.current; if (!canvas) return;
    let on = true, earth: HTMLCanvasElement | null = null;
    const icon = new Image(); icon.src = "/icons/icon-192.png";
    const draw = () => { if (on) drawPicture(canvas, facts, { earth, land: land.high ?? land.low, icon: icon.complete && icon.naturalWidth ? icon : null, brand: NAME, site: new URL(ADDRESS).host }); };
    void (async () => {
      try {
        await pictureFonts(); draw();
        const saver = (navigator as { connection?: { saveData?: boolean } }).connection?.saveData;
        if (!saver) earth = await globeStill({ size: EARTH, scale: 1, ...pictureView(facts) }).then((x) => x.picture, () => null);
        // Without the satellite Earth, the drawn one. Neither it nor the icon may keep the picture waiting for long.
        if (!earth) await Promise.race([loadLand(draw), pause(5_000)]);
        await Promise.race([icon.decode().catch(() => undefined), pause(1_500)]);
        if (!on) return;
        canvas.dataset.earth = earth ? "satellite" : "drawn"; draw();
        // Ready before the tap, because a share sheet only opens straight from one.
        canvas.toBlob((b) => { if (!on) return; if (b) setFile(new File([b], `${NAME.toLowerCase()}-${f.number.replace(/\W+/g, "")}.png`, { type: "image/png" })); else setFailed(true); }, "image/png");
      } catch { if (on) setFailed(true); }
    })();
    return () => { on = false; };
  }, [f, facts]);

  const can = (data: ShareData) => Boolean(navigator.canShare?.(data)), picture = file && can({ files: [file] });
  const share = async (data: ShareData) => { setBusy(true); try { await navigator.share(data); onClose(); } catch (e) { if (!quiet(e)) toast("Couldn't share it. Try again."); } setBusy(false); };
  const save = () => {
    if (!file) return;
    const a = document.createElement("a"); a.href = URL.createObjectURL(file); a.download = file.name; a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 120_000);
  };
  const copy = async () => { try { await navigator.clipboard.writeText(text); toast("Flight copied"); } catch { toast("Couldn't copy it. Try again."); } };
  const waiting = !file && !failed;
  return (
    <Dialog title="Share this flight" onClose={onClose} wide>
      <div className="share-flight">
        <canvas ref={ref} width={PICTURE.w} height={PICTURE.h} role="img" aria-label={facts.words} aria-busy={waiting} hidden={failed} />
        <div className="share-do">
          {picture && file && <Button icon="share" busy={busy} onClick={() => void share(can({ files: [file], text }) ? { files: [file], text } : { files: [file] })}>Share picture</Button>}
          {!failed && <Button kind={picture ? "quiet" : "primary"} icon="down" disabled={!file} onClick={save}>{waiting ? "Making your picture" : "Save picture"}</Button>}
          {failed && <p className="foot" role="alert">The picture couldn't be made here. The text still can go.</p>}
          {"share" in navigator && !picture && !waiting && <Button kind="quiet" icon="share" busy={busy} onClick={() => void share({ text })}>Share as text</Button>}
          <Button kind="quiet" icon="copy" onClick={() => void copy()}>Copy as text</Button>
          <p className="foot muted">Your seat, booking code and notes are never on it. {facts.cancelled ? "" : "The Earth is in the light of this flight's own hour."}</p>
        </div>
      </div>
    </Dialog>
  );
}
