import assert from "node:assert/strict";
import { test } from "node:test";
import { movePos } from "../src/lib/coverAdjust.ts";

const box = { w: 320, h: 140 };

test("가로로 긴 이미지는 좌우로만 움직인다", () => {
  const p = movePos({ x: 0.5, y: 0.5 }, -50, 30, { w: 2000, h: 700 }, box);
  assert.ok(p.x > 0.5);
  assert.equal(p.y, 0.5);
});

test("세로로 긴 이미지는 위아래로만 움직이고 범위를 넘지 않는다", () => {
  const p = movePos({ x: 0.5, y: 0.9 }, 40, -9999, { w: 700, h: 2000 }, box);
  assert.equal(p.x, 0.5);
  assert.equal(p.y, 1);
});
