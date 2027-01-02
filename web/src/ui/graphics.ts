let answer: boolean | null = null;
const KEPT = "keepsky.graphics";
/** Whether this device has a graphics card to draw 3D and glass with. Without one the processor does it: a frame a second, and a page that hardly answers. */
export function hasGraphicsCard(): boolean {
  // Pictures for looking at are taken on machines without one.
  if (import.meta.env.DEV) return true;
  if (answer !== null) return answer;
  try { const kept = sessionStorage.getItem(KEPT); if (kept === "yes") return (answer = true); } catch { /* asked again on the next page */ }
  answer = look();
  // A "no" is asked again on the next visit: graphics acceleration may be on by then.
  try { if (answer) sessionStorage.setItem(KEPT, "yes"); else sessionStorage.removeItem(KEPT); } catch { /* the same */ }
  return answer;
}
let any: boolean | null = null;
/** Whether this browser draws 3D at all, be it slowly. Some computers refuse it altogether, and get pictures worked out on the processor instead. */
export function drawsAny3D(): boolean {
  if (any === null) { const gl = document.createElement("canvas").getContext("webgl2"); any = gl !== null; gl?.getExtension("WEBGL_lose_context")?.loseContext(); }
  return any;
}
function look(): boolean {
  const canvas = document.createElement("canvas"); canvas.width = canvas.height = 1024;
  const gl = canvas.getContext("webgl2", { failIfMajorPerformanceCaveat: true, antialias: false, depth: false });
  if (!gl) return false;
  const info = gl.getExtension("WEBGL_debug_renderer_info"), name = String(gl.getParameter(info ? info.UNMASKED_RENDERER_WEBGL : gl.RENDERER));
  // Safari calls every device "Apple GPU", and some browsers give no name at all, so there a small drawing is timed.
  const good = /swiftshader|llvmpipe|softpipe|software|basic render/i.test(name) ? false : /^(apple gpu|webkit webgl|mozilla|)$/i.test(name.trim()) ? quick(gl) : true;
  gl.getExtension("WEBGL_lose_context")?.loseContext();
  return good;
}
/** A graphics card fills this square in a few milliseconds; a processor needs a tenth of a second. The best of three counts, since something else may be running. */
function quick(gl: WebGL2RenderingContext): boolean {
  const program = gl.createProgram();
  for (const [kind, source] of [[gl.VERTEX_SHADER, "#version 300 es\nvoid main() { gl_Position = vec4(gl_VertexID == 1 ? 3. : -1., gl_VertexID == 2 ? 3. : -1., 0., 1.); }"], [gl.FRAGMENT_SHADER, "#version 300 es\nprecision highp float; out vec4 c;\nvoid main() { vec2 p = gl_FragCoord.xy * .01; float s = 0.; for (int i = 0; i < 48; i++) { p = vec2(sin(p.y * 1.3 + s), cos(p.x * 1.7 - s)); s += p.x * p.y; } c = vec4(s); }"]] as const) {
    const shader = gl.createShader(kind); if (!shader) return true;
    gl.shaderSource(shader, source); gl.compileShader(shader); gl.attachShader(program, shader);
  }
  gl.linkProgram(program); if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return true;
  gl.useProgram(program); gl.viewport(0, 0, 1024, 1024);
  const dot = new Uint8Array(4); let best = Infinity;
  for (let i = 0; i < 4 && best > 30; i++) { const t = performance.now(); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, dot); if (i) best = Math.min(best, performance.now() - t); }
  return best <= 45;
}
