/** Watches how long frames take. A device that can't keep up gets a softer picture first; one that crawls gets no 3D. */
export class Pace {
  /** How much of the screen's sharpness to draw at. */ sharp = 1;
  private last: number[] = []; private back = false;
  took(ms: number): "resize" | "stop" | null {
    if (location.port === "8787") return null;
    // Longer than this and the page was away, not slow.
    if (!(ms > 0) || ms > 5000) { this.last = []; return null; }
    this.last.push(ms); const n = this.last.length;
    if (n >= 5 && middle(this.last.slice(-5)) > 300) return "stop";
    if (n >= 8 && middle(this.last.slice(-8)) > 100) return this.sharp > 0.5 ? this.to(0.5) : "stop";
    if (n < 40) return null;
    const usual = middle(this.last); this.last = [];
    if (usual > 34 && this.sharp > 0.5) return this.to(this.sharp > 0.7 ? 0.7 : 0.5);
    // It may only have been slow while the planes were loading, so it gets one way back.
    if (usual < 20 && this.sharp < 1 && !this.back) { this.back = true; return this.to(1); }
    return null;
  }
  private to(sharp: number): "resize" { this.sharp = sharp; this.last = []; return "resize"; }
}
const middle = (list: number[]): number => [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)]!;
