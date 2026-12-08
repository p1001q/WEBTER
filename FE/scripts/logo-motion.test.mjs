import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness({});
const m = h.load("lib/logoMotion.ts");
const shapes = h.load("lib/logoShapes.ts");

test("진입 방향: 움직임이 있으면 그 방향, 없으면 글자 중심 기준", () => {
  assert.equal(m.entryDirection(10, 30, 100), 1);
  assert.equal(m.entryDirection(30, 10, 100), -1);
  assert.equal(m.entryDirection(50, 50, 100), 1);
  assert.equal(m.entryDirection(150, 150, 100), -1);
});

test("회전은 0.5초에 한 바퀴를 돌고 끝나면 원위치", () => {
  assert.equal(m.TURN_MS, 500);
  assert.equal(m.TURN_DEPTH, 0.05);
  const s = m.createTurn();
  assert.equal(m.beginTurn(s, 1, 0), true);
  m.advanceTurn(s, 250);
  assert.ok(Math.abs(s.angle - Math.PI) < 1e-9);
  m.advanceTurn(s, 500);
  assert.equal(s.busy, false);
  assert.equal(s.angle, 0);
});

test("회전 중 추가 입력은 무시하고 방향도 바뀌지 않는다", () => {
  const s = m.createTurn();
  m.beginTurn(s, 1, 0);
  assert.equal(m.beginTurn(s, -1, 100), false);
  assert.equal(s.direction, 1);
  m.advanceTurn(s, 500);
  assert.equal(m.beginTurn(s, -1, 600), true);
  assert.equal(s.direction, -1);
});

test("반대 방향 진입은 반대로 돈다", () => {
  const a = m.createTurn();
  const b = m.createTurn();
  m.beginTurn(a, 1, 0);
  m.beginTurn(b, -1, 0);
  m.advanceTurn(a, 125);
  m.advanceTurn(b, 125);
  assert.ok(a.angle > 0 && b.angle < 0);
  assert.ok(Math.abs(a.angle + b.angle) < 1e-9);
});

test("변신은 0.7초 만에 끝나고 줄이기 설정이면 바로 끝난다", () => {
  assert.equal(m.MORPH_MS, 700);
  let p = 0;
  p = m.advanceProgress(p, 1, 350);
  assert.equal(p, 0.5);
  p = m.advanceProgress(p, 1, 350);
  assert.equal(p, 1);
  assert.equal(m.advanceProgress(0, 1, 0, true), 1);
});

test("윤곽 맞춤은 점 수를 같게 하고 마침표는 회전 대상이 아니다", () => {
  const { from, to } = m.alignContours(
    shapes.LOGO_LETTERS[0].loops[0],
    shapes.LOGO_LETTERS[1].loops[0],
    60,
  );
  assert.equal(from.length, 60);
  assert.equal(to.length, 60);
  assert.equal(shapes.LOGO_LETTERS.length, 7);
  assert.equal(shapes.LOGO_LETTERS[6].label, ".");
  assert.equal(shapes.LOGO_VIEWBOX, "170 194 1836 342");
});
