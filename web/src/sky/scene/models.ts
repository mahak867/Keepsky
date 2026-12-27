// Which 3D plane stands for which type code. tools/planes/build.py makes the files. No three.js here.
/** Only true matches: a type that has no model of its own isn't shown as another. */
const SAME: Record<string, string> = { B789: "B789", A21N: "A21N", A321: "A321", B739: "B739", A359: "A359", B77W: "B77W", B38M: "B38M", E75L: "E75L", E75S: "E75L", AT76: "AT76", C172: "C172", EC35: "EC35" };
export const modelFor = (type: string | null | undefined): string | null => (type ? (SAME[type] ?? null) : null);
