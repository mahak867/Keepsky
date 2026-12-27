// Which 3D plane stands for which type code. tools/planes/build.py makes the files. No three.js here.
/** Only true matches: a type that has no model of its own isn't shown as another. */
const OWN = new Set(["A20N", "A21N", "A319", "A320", "A321", "A359", "A35K", "AT76", "B38M", "B738", "B739", "B77L", "B77W", "B788", "B789", "B78X", "C17", "C172", "C30J", "E75L", "EC35", "GLF6"]), SAME: Record<string, string> = { E75S: "E75L", AT75: "AT76" };
export const modelFor = (type: string | null | undefined): string | null => (type ? (OWN.has(type) ? type : (SAME[type] ?? null)) : null);
