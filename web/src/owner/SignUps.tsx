import { useState } from "react";
import { APP_NAME } from "../core/brand";
import * as fmt from "../core/format";
import { priceLabel } from "../early/prices";
import { Button, Empty } from "../ui";
import type { SignUp, SignUps as List } from "./api";

const FIRST = 20, ORDER = ["high", "mid", "low", "free", null];
const joined = (s: number) => new Date(s * 1000).toLocaleString(undefined, { day: "numeric", month: "short", year: "numeric", hour: "numeric", minute: "2-digit" });

// A server from before these two questions doesn't send them.
const USES: Record<string, string> = { yes: "Would use it", maybe: "Maybe", curious: "Just curious" };
const CHIPS: Record<string, string> = { once: "Once", monthly: "Every month" };
const planLabel = (plan: string) => (plan === "premium" ? "Early Premium" : "Free");
/** The server only takes emails that a spreadsheet can't mistake for a formula, and the answers are our own words. */
export const toCsv = (people: readonly SignUp[]): string => ["Email,Version,Would pay a month,Would use it,Would chip in,Joined", ...people.map((p) => `${p.email},${planLabel(p.plan)},"${priceLabel(p.price, p.currency)}",${USES[p.use ?? ""] ?? ""},${CHIPS[p.chip ?? ""] ?? ""},${new Date(p.joinedAt * 1000).toISOString()}`)].join("\r\n");
function download(people: readonly SignUp[]): void {
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob(["\ufeff", toCsv(people)], { type: "text/csv" }));
  a.download = `${APP_NAME.toLowerCase()}-early-access.csv`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 10_000);
}

export function SignUps({ list }: { list: List }) {
  const [all, setAll] = useState(false), { count, people } = list, shown = all ? people : people.slice(0, FIRST);
  if (count === 0) return <Empty icon="users" title="Nobody has joined yet" level={3}>People who leave their email on the early access page show up here.</Empty>;
  const answers = [...list.answers].sort((a, b) => (a.currency ?? "~").localeCompare(b.currency ?? "~") || ORDER.indexOf(a.price) - ORDER.indexOf(b.price));
  return (
    <>
      <p>{fmt.number(list.plans.free)} for the free version, {fmt.number(list.plans.premium)} for early Premium. Nobody has paid anything.</p>
      {list.uses && <p>Would use it: {fmt.number(list.uses.yes ?? 0)} yes, {fmt.number(list.uses.maybe ?? 0)} maybe, {fmt.number(list.uses.curious ?? 0)} just curious.{list.chips && ` Would chip in: ${fmt.number(list.chips.once ?? 0)} once, ${fmt.number(list.chips.monthly ?? 0)} every month.`}</p>}
      <div className="stack">
        <h3>What they'd pay a month</h3>
        <ul className="own-answers">{answers.map((a) => <li key={`${a.price}${a.currency}`}><span>{priceLabel(a.price, a.currency)}</span><span className="own-bar-track" aria-hidden="true"><span style={{ width: `${(a.people / count) * 100}%` }} /></span><b className="num">{fmt.number(a.people)}</b></li>)}</ul>
      </div>
      <div className="stack">
        <div className="own-head"><h3>Emails</h3><Button kind="quiet" icon="fall" onClick={() => download(people)}>Download for a spreadsheet</Button></div>
        {shown.length < count && <p className="foot muted">Showing the newest {fmt.number(shown.length)} of {fmt.number(count)}.{people.length < count && ` The download has the newest ${fmt.number(people.length)}.`}</p>}
        <ul className="own-people" aria-label="Emails">{shown.map((p) => <li key={p.email}><span className="own-email">{p.email}</span><span className="foot muted">{planLabel(p.plan)}, <span className="vh">would pay: </span>{priceLabel(p.price, p.currency)}{USES[p.use ?? ""] && <><span className="vh">, would use it: </span><span aria-hidden="true"> · </span>{USES[p.use!]}</>}{CHIPS[p.chip ?? ""] && <><span aria-hidden="true"> · </span>Chips in {CHIPS[p.chip!]!.toLowerCase()}</>}</span><span className="foot muted"><span className="vh">Joined </span>{joined(p.joinedAt)}</span></li>)}</ul>
        {shown.length < people.length && <Button kind="quiet" className="own-start" onClick={() => setAll(true)}>Show {people.length < count ? `the newest ${fmt.number(people.length)}` : `all ${fmt.number(count)}`}</Button>}
      </div>
    </>
  );
}
