import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { toast, Toasts } from "../src/ui";

beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => { act(() => { vi.runAllTimers(); }); cleanup(); vi.useRealTimers(); });

it("never shows the same message twice, and keeps it as long as the last time it was said", () => {
  render(<Toasts />);
  act(() => { toast("No connection"); toast("No connection"); });
  expect(screen.getAllByText("No connection")).toHaveLength(1);
  act(() => { vi.advanceTimersByTime(3000); toast("No connection"); vi.advanceTimersByTime(3000); });
  expect(screen.getAllByText("No connection")).toHaveLength(1);
  act(() => { vi.advanceTimersByTime(2000); });
  expect(screen.queryByText("No connection")).toBeNull();
});
it("still shows two different ones together", () => {
  render(<Toasts />);
  act(() => { toast("Saved"); toast("No connection"); });
  expect(screen.getByText("Saved")).toBeTruthy(); expect(screen.getByText("No connection")).toBeTruthy();
});
