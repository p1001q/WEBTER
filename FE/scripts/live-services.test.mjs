import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const { liveServices } = harness().load("lib/liveServices.ts");

test("서버에서 받아 둔 목록은 전역 서비스 상태의 최신 값으로 바뀐다", () => {
  const received = [
    { id: "a", likes: 1, saves: 2 },
    { id: "b", likes: 5, saves: 0 },
  ];
  const global = new Map([["a", { id: "a", likes: 2, saves: 3 }]]);
  const live = liveServices(received, (id) => global.get(id));
  // 전역에 있는 서비스는 최신 값(좋아요·저장 수 갱신), 없는 서비스는 받은 값 그대로
  assert.deepEqual(live, [
    { id: "a", likes: 2, saves: 3 },
    { id: "b", likes: 5, saves: 0 },
  ]);
  // 받은 목록 자체는 바뀌지 않는다
  assert.equal(received[0].likes, 1);
});

test("목록 순서와 개수는 그대로다", () => {
  const items = [{ id: "x" }, { id: "y" }, { id: "z" }];
  assert.deepEqual(
    liveServices(items, () => undefined).map((s) => s.id),
    ["x", "y", "z"],
  );
});
