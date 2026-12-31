// One post, a pane of gloss: who, which flight, the photo, then like, comment and share, their words and how far it was.
import { useRef, type CSSProperties } from "react";
import { Link } from "../app/router";
import { airports } from "../core/airports";
import * as fmt from "../core/format";
import { distanceKm } from "../core/geo";
import { cx, Icon, MenuButton, toast, type MenuItem } from "../ui";
import { flights } from "../store/flights";
import { settings } from "../store/settings";
import { useStore } from "../store/store";
import { open, withAccount } from "./overlay";
import { frame, fullFrame } from "./pages";
import { Avatar, Clamp, FollowButton, Photo, Tagged, Time } from "./parts";
import { feed, follow, toggleLike, usePost } from "./store";
import { flightDay } from "./text";
import { FlightLine } from "./FlightLine";
import { useLooking } from "./inView";
import type { Post } from "./types";

/** Shares or copies the post's own address on this site. */
export async function share(p: Post): Promise<void> {
  const url = `${location.origin}/feed/${p.id}`;
  // The system's share sheet belongs on phones and tablets; on a computer a copied link is quicker.
  if (typeof navigator.share === "function" && matchMedia("(pointer: coarse)").matches) {
    try { await navigator.share({ title: `${p.author.displayName} on Keepsky`, url }); return; } catch (e) { if ((e as DOMException).name === "AbortError") return; }
  }
  try { await navigator.clipboard.writeText(url); toast("Link copied."); } catch { toast(`Copy this link: ${url}`); }
}

export function PostCard({ id, full, eager, onGone, level = 2 }: { id: string; full?: boolean; eager?: boolean; onGone?: () => void; level?: 2 | 3 }) {
  const p = usePost(id), followed = useStore(feed, (s) => (p ? s.follows?.has(p.author.id) : false));
  // City names and distances arrive with the airport list.
  useStore(flights, (s) => s.ready);
  const miles = useStore(settings, (s) => s.miles);
  const box = useRef<HTMLElement>(null);
  useLooking(box, p ? id : "");
  if (!p) return null;
  const f = p.flight, from = f && airports?.get(f.from), to = f && airports?.get(f.to), name = p.author.displayName, H = `h${level}` as "h2", held = p.status === "held";
  const alt = f ? `Photo from ${f.number}, ${f.from} to ${f.to}` : `Photo by ${name}`;
  const items: MenuItem[] = p.mine
    ? [{ label: "Delete post", icon: "trash", danger: true, onPick: () => open({ kind: "delete", id, then: onGone }) }]
    : [
        { label: followed ? `Unfollow ${name}` : `Follow ${name}`, icon: "user", onPick: () => withAccount("follow", () => void follow(p.author.id, name, !followed)) },
        { label: "Report post", icon: "flag", onPick: () => withAccount("report", () => open({ kind: "report", what: "post", id, name })) },
        { label: `Block ${name}`, icon: "block", danger: true, onPick: () => withAccount("block", () => open({ kind: "block", id: p.author.id, name, then: onGone })) },
      ];
  const photo = p.photo && <Photo photo={p.photo} ratio={full ? fullFrame(p.photo) : frame(p.photo)} alt={alt} full={full} eager={eager} />;
  const ratio = p.photo ? (full ? fullFrame(p.photo) : frame(p.photo)) : 1;
  const comments = <><Icon name="comment" size={22} /><span className="num">{p.comments > 0 ? `${fmt.compact(p.comments)} ${p.comments === 1 ? "comment" : "comments"}` : "Comment"}</span></>;
  return (
    <article ref={box} className={cx("feed-card", full && "full", !p.photo && "words")} aria-labelledby={`post-${id}`}>
      <header className="feed-head">
        <Link to={`/people/${p.author.id}`} tabIndex={-1} aria-hidden="true"><Avatar id={p.author.id} name={name} photo={p.author.avatar} /></Link>
        <div className="feed-who">
          <div className="feed-name"><H id={`post-${id}`} className="truncate"><Link to={`/people/${p.author.id}`}>{name}</Link></H><Link to={`/feed/${id}`} className="feed-when"><Time at={p.createdAt} /></Link></div>
          {f && <p className="feed-meta truncate">{from && to ? `${from.city} to ${to.city}` : f.airline ?? f.number}</p>}
        </div>
        {full && !p.mine && <FollowButton id={p.author.id} name={name} />}
        <MenuButton label={`More about ${name}'s post`} items={items} />
      </header>
      {f && p.photo && <p className="feed-flight"><Icon name="plane" size={15} /><span className="truncate"><b className="code">{f.from}<span aria-hidden="true"> → </span><span className="vh"> to </span>{f.to}</b>{[[f.airline, f.number].filter(Boolean).join(" "), f.aircraft].filter(Boolean).map((x) => ` · ${x}`)}</span></p>}
      {p.photo && (
        <div className="feed-photo-box" style={full ? ({ "--ratio": ratio } as CSSProperties) : undefined}>
          {full ? photo : <Link to={`/feed/${id}`} className="feed-photo-link">{photo}</Link>}
        </div>
      )}
      {!p.photo && f && <FlightLine flight={f} once={id} />}
      {held && <p className="feed-held"><Icon name="lock" size={16} /><span><b>Held for review.</b> People reported this post or an automatic check stopped it. Only you can see it until someone has looked at it.</span></p>}
      <div className="feed-actions">
        <button type="button" className={cx("feed-act", p.likedByMe && "liked")} aria-pressed={p.likedByMe} aria-label={`Like, ${fmt.plural(p.likes, "like")}`} onClick={() => withAccount("like", () => void toggleLike(id))}>
          <Icon name={p.likedByMe ? "heartFill" : "heart"} size={22} /><span className="num">{p.likes > 0 ? `${fmt.compact(p.likes)} ${p.likes === 1 ? "like" : "likes"}` : "Like"}</span>
        </button>
        {full
          ? <a className="feed-act" href="#comment" aria-label={fmt.plural(p.comments, "comment")} onClick={(e) => { e.preventDefault(); document.getElementById("comment")?.focus(); }}>{comments}</a>
          : <Link className="feed-act" to={`/feed/${id}`} aria-label={p.comments ? fmt.plural(p.comments, "comment") : "Comment"}>{comments}</Link>}
        {!held && <button type="button" className="feed-act" aria-label="Share post" onClick={() => void share(p)}><Icon name="send" size={21} />Share</button>}
      </div>
      <div className="feed-body">
        {p.caption && (full ? <p className={cx("feed-caption", !p.photo && "feed-words")}><Tagged text={p.caption} /></p> : <Clamp text={p.caption} lines={p.photo ? 4 : 8} className={p.photo ? undefined : "feed-words"} />)}
        {f && <p className="feed-flown">{[`Flown ${flightDay(f.date)}`, from && to && fmt.distance(distanceKm(from, to), miles)].filter(Boolean).join(" · ")}</p>}
      </div>
    </article>
  );
}
