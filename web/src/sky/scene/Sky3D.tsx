// The sky drawn by the graphics card, or slowly by the browser's own stand-in for one.
import type { ReactElement } from "react";
import { SkyScene, type SceneProps } from "./SkyScene";
import type { Make } from "./stand";
import { World } from "./world";

const make: Make = (...a) => new World(...a);
export default function Sky3D(p: SceneProps): ReactElement { return <SkyScene {...p} make={make} drawn="3d" />; }
