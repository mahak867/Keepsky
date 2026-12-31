/** Watches how long drawing takes. The first frames are drawn soft and unseen, and timed: they set how sharp the picture is, or say that this device can't keep it moving and should rest between pictures. */
export class Pace {
  /** How much of the screen's sharpness to draw at. */ sharp = 0.5;
  /** Until the first frames are timed. */ starting = true;
  private last: number[] = [];
  /** One of the first frames, timed until it was really drawn. */
  first(ms: number): "resize" | "rest" | null {
    this.last.push(ms);
    // Two pictures this slow say enough; nobody should wait for two more.
    if (this.last.length === 2 && Math.min(...this.last) > 300) { this.starting = false; this.last = []; return "rest"; }
    if (this.last.length < 4) return null;
    // The best of them, since the others may have been loading something.
    const best = Math.min(...this.last); this.starting = false; this.last = [];
    if (best > 80) return "rest";
    this.sharp = best * 4 < 40 ? 1 : best * 2 < 40 ? 0.7 : 0.5;
    return "resize";
  }
  /** The time between two later frames. */
  took(ms: number): "resize" | "rest" | null {
    // More than this and nobody was looking.
    if (!(ms > 0) || ms > 20_000) { this.last = []; return null; }
    this.last.push(ms); if (this.last.length < 40) return null;
    const usual = [...this.last].sort((a, b) => a - b)[20]!; this.last = [];
    if (usual <= 42) return null;
    if (this.sharp <= 0.5) return usual > 160 ? "rest" : null;
    this.sharp = this.sharp > 0.7 ? 0.7 : 0.5; return "resize";
  }
}

/** A picture this quick, in milliseconds, can be a moving one. */
const QUICK = 70;
/** For a device that can't keep the sky moving: a new picture now and then, with the time in between left to the page. */
export class Rest {
  /** How much of the screen's sharpness to draw at. */ sharp = 0.5;
  private tries: number[] = []; private cost = 0; private drawn = 0; private over = 0;
  /** `mayMove`: the sky was moving until now, and moves again if its slow pictures were only the loading ones. */
  constructor(private mayMove = false) {}
  /** The first two pictures are timed until they are really drawn. Slow ones may only have been getting land and planes ready, so up to four more are asked. */
  get timing(): boolean { return this.tries.length < 2 || (this.tries.length < 6 && Math.min(...this.tries) > (this.mayMove ? QUICK : 1500)); }
  /** One of them took this long. "stop" when even one picture now and then is too much. */
  timed(ms: number): "resize" | "move" | "stop" | null {
    if (!this.timing) { this.cost = Math.min(ms, 4000); return null; }
    this.tries.push(ms);
    // Once may be a laptop that was put to sleep.
    if (this.tries.filter((m) => m > 12_000).length > 1) return "stop";
    this.cost = Math.min(...this.tries); if (this.timing) return null;
    if (this.mayMove && this.cost <= QUICK) return "move";
    if (this.cost > 2500) return "stop";
    // Twice as sharp is four times the work. Half a second for a picture is fine, since they are seconds apart.
    this.sharp = Math.max(0.5, Math.min(1, 0.5 * Math.sqrt(500 / Math.max(1, this.cost)))); this.cost *= (this.sharp / 0.5) ** 2;
    return this.sharp > 0.55 ? "resize" : null;
  }
  done(t: number): void { this.drawn++; this.over = t; }
  /** How long to wait before the next picture. Something the person does comes sooner, and so do the first ones, while land and planes arrive. */
  wait(t: number, hand: boolean): number { return Math.max(0, this.over + (this.timing ? Math.min(600, this.cost) : this.cost) * 1.5 + (hand ? 0 : this.drawn < 8 ? 400 : 4000) - t); }
}
