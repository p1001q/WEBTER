import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { useStableActions, dataOf, UI_VALUES, SESSION_VALUES } = h.load(
  "providers/slices.ts",
);

test("고정된 동작은 렌더가 바뀌어도 같은 함수이고 항상 최신 구현을 부른다", () => {
  const calls = [];
  const keys = ["login"];
  const render = (tag) =>
    h.render(() => useStableActions({ login: () => calls.push(tag) }, keys));
  const first = render("a");
  const second = render("b");
  assert.equal(first.login, second.login);
  second.login();
  assert.deepEqual(calls, ["b"]);
});

test("data 에는 ui·session 항목이 들어가지 않는다", () => {
  const store = Object.fromEntries(
    [...UI_VALUES, ...SESSION_VALUES, "services", "reviews"].map((k) => [k, 1]),
  );
  assert.deepEqual(Object.keys(dataOf(store)).sort(), ["reviews", "services"]);
});
