// "Share flight": the flight as a picture to send or save, a link to its page, and its text for where neither can go. The
// picture and the text are made here, and nothing leaves the device until the person sends it or asks for the link.
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";
import * as fmt from "../../core/format";
import { now, type Flight, type Secs } from "../../core/models";
import { ADDRESS, NAME } from "../../early/brand";
import { land, loadLand } from "../../map/land";
import { globeStill } from "../../map/still";
import { Button, Dialog, toast } from "../../ui";
import { shareText } from "../logic";
import { drawPicture, EARTH, PICTURE, pictureFonts, pictureView, previewFile } from "./draw";
import { cardFacts } from "./facts";
import { linkOf, linkTooEarlyOrLate, putLink, stopLink } from "./link";
import "./share.css";

const pause = (ms: number) => new Promise<void>((ok) => { setTimeout(ok, ms); });
const quiet = (e: unknown) => (e as Error).name === "AbortError";

export default function ShareFlight({ flight, t, onClose }: { flight: Flight; t: Secs; onClose: () => void }): ReactElement {
  // As the flight stood when this was opened: a picture that changed on its own could be sent half looked at.
  const [f] = useState(flight), facts = useMemo(() => cardFacts(f, t), [f]), text = shareText(f, fmt.time, fmt.day);
  const ref = useRef<HTMLCanvasElement>(null), [file, setFile] = useState<File | null>(null), [failed, setFailed] = useState(false), [busy, setBusy] = useState(false);
  const [link, setLink] = useState(() => linkOf(f.id, t)), [linking, setLinking] = useState<"" | "on" | "off">(""), no = linkTooEarlyOrLate(f, t);
  /** The wide picture for a chat's preview, made when a link is asked for. */
  const wide = useRef<() => Promise<Blob | null>>(() => Promise.resolve(null));
  useEffect(() => {
    const canvas = ref.current; if (!canvas) return;
    let on = true, earth: HTMLCanvasElement | null = null;
    const icon = new Image(); icon.src = "/icons/icon-192.png";
    const parts = () => ({ earth, land: land.high ?? land.low, icon: icon.complete && icon.naturalWidth ? icon : null, brand: NAME, site: new URL(ADDRESS).host });
    const draw = () => { if (on) drawPicture(canvas, facts, parts()); };
    wide.current = () => previewFile(facts, parts()).catch(() => null);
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
  const copyLink = async () => {
    setLinking("on");
    const made = wide.current().then((picture) => putLink(f, now(), `${facts.sample ? "Sample flight: " : ""}${facts.number}, ${facts.from.city} to ${facts.to.city}`, picture));
    try {
      // Safari only lets a page copy straight from a tap, so it is handed the link as a promise.
      if ("ClipboardItem" in window && navigator.clipboard?.write) await navigator.clipboard.write([new ClipboardItem({ "text/plain": made.then((x) => new Blob([x], { type: "text/plain" })) })]).catch(async () => navigator.clipboard.writeText(await made));
      else await navigator.clipboard.writeText(await made);
      toast("Link copied");
    } catch { await made.then(() => toast("The link is ready. Copy it from the box."), () => toast("Couldn't make the link. Check your connection and try again.")); }
    setLink(linkOf(f.id, now())); setLinking("");
  };
  const stop = async () => { setLinking("off"); try { await stopLink(f.id); setLink(null); toast("The link is off"); } catch { toast("Couldn't switch it off. Check your connection and try again."); } setLinking(""); };
  const waiting = !file && !failed, words = link ? `${text}\n${link}` : text;
  return (
    <Dialog title="Share this flight" onClose={onClose} wide>
      <div className="share-flight">
        <canvas ref={ref} width={PICTURE.w} height={PICTURE.h} role="img" aria-label={facts.words} aria-busy={waiting} hidden={failed} />
        <div className="share-do">
          {picture && file && <Button icon="share" busy={busy} onClick={() => void share(can({ files: [file], text: words }) ? { files: [file], text: words } : { files: [file] })}>{link ? "Share picture and link" : "Share picture"}</Button>}
          {!failed && <Button kind={picture ? "quiet" : "primary"} icon="down" disabled={!file} onClick={save}>{waiting ? "Making your picture" : "Save picture"}</Button>}
          {failed && <p className="foot" role="alert">The picture couldn't be made here. The text still can go.</p>}
          {"share" in navigator && !picture && !waiting && <Button kind="quiet" icon="share" busy={busy} onClick={() => void share({ text: words })}>{link ? "Share text and link" : "Share as text"}</Button>}
          <Button kind="quiet" icon="copy" onClick={() => void copy()}>Copy as text</Button>
          <section className="share-link" aria-labelledby="share-link">
            <h3 id="share-link">{link ? "The link is on" : "Share a link"}</h3>
            {link && <input className="input" readOnly value={link} aria-label="Link to this flight" onFocus={(e) => e.currentTarget.select()} />}
            <p className="foot">{no === "late" ? "This flight landed more than 6 hours ago, so it can't have a link any more. The picture still can go." : no === "early" ? "A link can be made from 30 days before the flight lands." : <><strong>Anyone with the link can see this flight.</strong> {link ? "The page shows the times from when you last copied the link. Copy it again to bring them up to date. It ends 6 hours after landing." : "It opens a page with this picture, the times, gates and a map, and ends 6 hours after landing. You can switch it off here."}</>}</p>
            {!no && <div className="share-row"><Button kind="tint" icon="copy" busy={linking === "on"} disabled={waiting || linking !== ""} onClick={() => void copyLink()}>{linking === "on" ? "Making the link" : "Copy link"}</Button>
              {link && <Button kind="danger" busy={linking === "off"} disabled={linking !== ""} onClick={() => void stop()}>Switch off</Button>}</div>}
          </section>
          <p className="foot muted">Your seat, booking code and notes are never on any of it. {facts.cancelled ? "" : "The Earth is in the light of this flight's own hour."}</p>
        </div>
      </div>
    </Dialog>
  );
}
