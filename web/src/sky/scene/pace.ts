/** Watches how long frames take. A device that can't keep up gets a softer picture first; one that crawls gets no 3D. */
export class Pace {
  /** How much of the screen's sharpness to draw at. */ sharp = 1;
  private last: number[] = [];
  took(ms: number): "softer" | "stop" | null {
    // Longer than this and the page was away, not slow.
    if (!(ms > 0) || ms > 5000) { this.last = []; return null; }
    this.last.push(ms); const n = this.last.length;
    if (n >= 5 && middle(this.last.slice(-5)) > 300) return "stop";
    if (n < 40) return null;
    const usual = middle(this.last); this.last = [];
    if (usual < 34 || this.sharp <= 0.5) return usual > 160 ? "stop" : null;
    this.sharp = this.sharp > 0.7 ? 0.7 : 0.5; return "softer";
  }
}
const middle = (list: number[]): number => [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)]!;

/** Whether 3D would be worked out by the processor: a frame a second, and a page that hardly answers. */
export function noGraphicsCard(gl: WebGLRenderingContext | WebGL2RenderingContext): boolean {
  const info = gl.getExtension("WEBGL_debug_renderer_info"), name = String(gl.getParameter(info ? info.UNMASKED_RENDERER_WEBGL : gl.RENDERER));
  return /swiftshader|llvmpipe|softpipe|software|basic render/i.test(name);
}
