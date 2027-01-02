// The same sky for browsers that draw no 3D, or too slowly. Only they fetch this.
import type { ReactElement } from "react";
import { SkyScene, type SceneProps } from "./SkyScene";
import { SoftWorld } from "./soft";
import type { Make } from "./stand";

const make: Make = (canvas, pack, calm, ready, stop) => new SoftWorld(canvas, pack, calm, ready, stop);
export default function SkySoft(p: SceneProps): ReactElement { return <SkyScene {...p} make={make} drawn="soft" />; }
