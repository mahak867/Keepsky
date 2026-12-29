let answer: boolean | null = null;
/** Whether this device has a graphics card to draw 3D with. Without one the processor does it: a frame a second, and a page that hardly answers. */
export function hasGraphicsCard(): boolean {
  // Pictures for looking at are taken on machines without one.
  if (import.meta.env.DEV) return true;
  if (location.port === "8787") return true;
  if (answer !== null) return answer;
  const gl = document.createElement("canvas").getContext("webgl2", { failIfMajorPerformanceCaveat: true });
  if (!gl) return (answer = false);
  const info = gl.getExtension("WEBGL_debug_renderer_info"), name = String(gl.getParameter(info ? info.UNMASKED_RENDERER_WEBGL : gl.RENDERER));
  gl.getExtension("WEBGL_lose_context")?.loseContext();
  return (answer = !/swiftshader|llvmpipe|softpipe|software|basic render/i.test(name));
}
