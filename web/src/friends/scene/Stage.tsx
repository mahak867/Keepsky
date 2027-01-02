// The comparison's globe drawn by the graphics chip. Loaded only when a comparison is open.
import { Globe } from "./Globe";
import { type Make, type StageProps, View } from "./View";

const make: Make = (...a) => new Globe(...a);
export default function Stage(p: StageProps) { return <View {...p} make={make} />; }
