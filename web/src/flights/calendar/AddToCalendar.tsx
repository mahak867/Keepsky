// "Add to calendar": what the event will say, then Google Calendar or a file for the others. Nothing is sent anywhere
// until the person picks one, and the file is made on the device.
import { useState, type ReactElement } from "react";
import * as fmt from "../../core/format";
import { best, type Flight, type Secs } from "../../core/models";
import { Button, Dialog, Icon, toast } from "../../ui";
import { calendarEvent, calendarFile, googleLink, keepSent } from "./event";
import "./calendar.css";

export default function AddToCalendar({ flight, t, again, onClose }: { flight: Flight; t: Secs; /** It was sent to a calendar before, with other times. */ again: boolean; onClose: () => void }): ReactElement {
  // As the flight stood when this was opened, so that what is shown is what is added.
  const [f] = useState(flight), [now] = useState(t), e = calendarEvent(f, now), d = f.departure, a = f.arrival;
  const save = () => {
    const url = URL.createObjectURL(new Blob([calendarFile(e, Date.now() / 1000)], { type: "text/calendar;charset=utf-8" })), link = document.createElement("a");
    link.href = url; link.download = `${f.number.replace(/\W+/g, "")}-${fmt.localDay(e.start, e.tz)}.ics`; link.click();
    setTimeout(() => URL.revokeObjectURL(url), 120_000);
    keepSent(e, f.id, now); toast("File saved. Open it to add the flight.");
  };
  const day = (s: Secs, tz: string, o: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat(undefined, { ...o, timeZone: tz }).format(s * 1000);
  const end = (x: typeof d) => <><b className="num">{fmt.time(best(x), x.airport.tz)}</b> <span className="muted">{fmt.day(best(x), x.airport.tz)}, {fmt.zone(best(x), x.airport.tz, x.airport.city)}</span></>;
  return (
    <Dialog title="Add to calendar" onClose={onClose}>
      <div className="cal-event">
        <div className="cal-day" aria-hidden="true"><span>{day(e.start, e.tz, { month: "short" })}</span><b className="num">{day(e.start, e.tz, { day: "numeric" })}</b><span>{day(e.start, e.tz, { weekday: "short" })}</span></div>
        <div className="cal-say">
          <h3>{e.title}</h3>
          <dl><div><dt>Leaves</dt><dd>{end(d)}</dd></div><div><dt>Arrives</dt><dd>{end(a)}</dd></div></dl>
          <p className="foot muted">{e.place}</p>
        </div>
      </div>
      {again && <p className="foot" role="note">The times have moved since you last did this. If the old event is in your calendar, take it off first, so that you don't have both.</p>}
      <div className="stack">
        <a className="btn btn-primary" href={googleLink(e)} target="_blank" rel="noopener noreferrer" onClick={() => keepSent(e, f.id, now)}><Icon name="external" size={19} stroke={2.2} />Google Calendar</a>
        <Button kind="quiet" icon="down" onClick={save}>Apple, Outlook and others</Button>
      </div>
      <ul className="cal-notes foot muted">
        <li>Google opens with the event filled in, and you press Save there. The other button saves a small file: open it, and your calendar asks to add it.</li>
        <li>{e.remind ? `The file reminds you ${fmt.duration(e.remind * 60)} before, to get to the airport. ` : "The file reminds you when it leaves. "}Google uses your own usual reminder.</li>
        <li>The event doesn't change by itself if the flight does. Your seat, booking code and notes are left out.</li>
      </ul>
    </Dialog>
  );
}
