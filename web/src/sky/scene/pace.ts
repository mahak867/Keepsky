/** Watches how long drawing takes. The first frames are drawn soft and unseen, and timed: they set how sharp the picture is, or say that this device can't do it. */
export class Pace {
  /** How much of the screen's sharpness to draw at. */ sharp = 0.5;
  /** Until the first frames are timed. */ starting = true;
  private last: number[] = [];
  /** One of the first frames, timed until it was really drawn. */
  first(ms: number): "resize" | "stop" | null {
    this.last.push(ms); if (this.last.length < 4) return null;
    // The best of them, since the others may have been loading something.
    const best = Math.min(...this.last); this.starting = false; this.last = [];
    if (best > 80) return "stop";
    this.sharp = best * 4 < 40 ? 1 : best * 2 < 40 ? 0.7 : 0.5;
    return "resize";
  }
  /** The time between two later frames. */
  took(ms: number): "resize" | "stop" | null {
    // More than this and nobody was looking.
    if (!(ms > 0) || ms > 20_000) { this.last = []; return null; }
    this.last.push(ms); if (this.last.length < 40) return null;
    const usual = [...this.last].sort((a, b) => a - b)[20]!; this.last = [];
    if (usual <= 42) return null;
    if (this.sharp <= 0.5) return usual > 160 ? "stop" : null;
    this.sharp = this.sharp > 0.7 ? 0.7 : 0.5; return "resize";
  }
}
