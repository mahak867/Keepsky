// Which planes can be shown in 3D: the ones that have a model of their own.
import { modelFor } from "../../sky/scene/models";
export const hasModel = (type: string | undefined): type is string => modelFor(type) !== null;
