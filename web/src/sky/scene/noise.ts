/** A small picture of soft noise that repeats, four different ones in its four channels. Made here so nothing has to be downloaded. */
export function softNoise(n = 256): Uint8Array<ArrayBuffer> {
  let seed = 7; const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647, out = new Uint8Array(n * n * 4);
  for (let c = 0; c < 4; c++) {
    const sum = new Float32Array(n * n);
    for (let o = 0, cells = 4, amp = 1; o < 6; o++, cells *= 2, amp *= 0.52) {
      const g = Array.from({ length: cells * cells }, rnd), s = (t: number) => t * t * (3 - 2 * t), cell = new Uint16Array(n), part = new Float64Array(n); for (let x = 0; x < n; x++) { const f = (x / n) * cells; cell[x] = Math.floor(f); part[x] = s(f - cell[x]!); }
      for (let y = 0; y < n; y++) {
        const v = part[y]!, a = cell[y]! * cells, b = ((cell[y]! + 1) % cells) * cells;
        for (let x = 0; x < n; x++) { const u = part[x]!, i = cell[x]!, k = (i + 1) % cells; sum[y * n + x]! += amp * ((g[a + i]! * (1 - u) + g[a + k]! * u) * (1 - v) + (g[b + i]! * (1 - u) + g[b + k]! * u) * v); }
      }
    }
    let lo = Infinity, hi = -Infinity; for (const s of sum) { lo = Math.min(lo, s); hi = Math.max(hi, s); }
    for (let i = 0; i < sum.length; i++) out[i * 4 + c] = ((sum[i]! - lo) / (hi - lo)) * 255;
  }
  return out;
}
