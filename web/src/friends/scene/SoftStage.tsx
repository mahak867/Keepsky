// The same globe where there is no graphics chip. Loaded only there, and without three.js.
import { SoftGlobe } from "./SoftGlobe";
import { type Make, type StageProps, View } from "./View";

const make: Make = (...a) => new SoftGlobe(...a);
export default function SoftStage(p: StageProps) { return <View {...p} make={make} />; }
