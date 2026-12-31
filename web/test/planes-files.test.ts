// Every type the apps say they have in 3D has its files, for the web and for iPhone.
import { expect, it } from "vitest";
import { modelFor } from "../src/sky/scene/models";

const names = (files: Record<string, unknown>, end: string) => Object.keys(files).map((f) => f.split("/").pop()!.replace(end, "")).sort();
it("has a file for every plane it can show, on the web and on iPhone", () => {
  const web = names(import.meta.glob("../public/planes/*.glb", { query: "?url" }), ".glb");
  expect(web.length).toBeGreaterThan(20);
  expect(names(import.meta.glob("../../Keepsky/Resources/Planes/*.usdz", { query: "?url" }), ".usdz")).toEqual(web);
  expect(names(import.meta.glob("../../Keepsky/Resources/Planes/*-shadow.png", { query: "?url" }), "-shadow.png")).toEqual(web);
  for (const type of web) expect(modelFor(type), type).toBe(type);
});
it("has the ground for every airport it says it has", async () => {
  const { landNear, PACKS } = await import("../src/sky/scene/packs"), files = Object.keys(import.meta.glob("../public/sky/*.webp", { query: "?url" })).map((f) => f.replace("../public", ""));
  for (const p of PACKS) { for (const f of [p.far, p.near, p.high]) expect(files).toContain(f); expect(landNear(p)).toBe(p); }
  expect(landNear({ lat: 0, lon: 0 })).toBeNull();
});
