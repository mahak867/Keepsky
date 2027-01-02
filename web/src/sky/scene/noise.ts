/** A small picture of soft noise that repeats, four different ones in its four channels. Made here so nothing has to be downloaded. */
export function softNoise(n = 256): Uint8Array<ArrayBuffer> {
  let seed = 7; const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647, out = new Uint8Array(n * n * 4);
  for (let c = 0; c < 4; c++) {
    const sum = new Float32Array(n * n);
    for (let o = 0, cells = 4, amp = 1; o < 6; o++, cells *= 2, amp *= 0.52) {
      const g = Array.from({ length: cells * cells }, rnd), s = (t: number) => t * t * (3 - 2 * t);
      for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) {
        const fx = (x / n) * cells, fy = (y / n) * cells, i = Math.floor(fx), j = Math.floor(fy), u = s(fx - i), v = s(fy - j), at = (a: number, b: number) => g[(b % cells) * cells + (a % cells)]!;
        sum[y * n + x]! += amp * ((at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v);
      }
    }
    let lo = Infinity, hi = -Infinity; for (const s of sum) { lo = Math.min(lo, s); hi = Math.max(hi, s); }
    for (let i = 0; i < sum.length; i++) out[i * 4 + c] = ((sum[i]! - lo) / (hi - lo)) * 255;
  }
  return out;
}
