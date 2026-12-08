import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, settle } from "./helpers/uiHarness.mjs";

test("홈 순위 조회는 adoptServices 가 렌더마다 새로 만들어져도 다시 요청하지 않는다", async (t) => {
  const calls = [];
  let wt;
  const h = harness({
    "@/api/auth/config": { realAuth: true },
    "@/api/auth/http": { getJson: async () => ({}) },
    "@/api/real/serviceSearchApi": {
      fetchSearchPage: async (q) => {
        calls.push(q.sort);
        return { direct: [], makers: [] };
      },
    },
    "@/providers/context": { useWt: () => wt },
  });
  t.after(() => h.dispose());
  const { useHomeRankings } = h.load("lib/useHomeRankings.ts");
  const adopted = [];
  const render = () => {
    // 렌더마다 새 함수를 만들어 넘겨 실제 WtProvider 의 동작을 흉내 낸다
    wt = {
      me: { id: "u1", interests: [] },
      adoptServices: (found) => adopted.push(found),
    };
    return h.render(() => useHomeRankings(["PLAY"]));
  };
  render();
  await settle();
  render();
  await settle();
  render();
  await settle();
  assert.deepEqual(calls, ["trend", "pop", "new"]);
  assert.equal(adopted.length, 3);
});

test("홈 반응 수는 순위를 다시 요청하지 않고 최신 서비스 상태를 반영한다", async (t) => {
  let calls = 0;
  const initial = { id: "s1", likes: 2, saves: 3 };
  let current = initial;
  const h = harness({
    "@/api/auth/config": { realAuth: true },
    "@/api/auth/http": { getJson: async () => ({}) },
    "@/api/real/serviceSearchApi": {
      fetchSearchPage: async () => {
        calls++;
        return { direct: [initial], makers: [] };
      },
    },
    "@/providers/context": {
      useWt: () => ({
        me: { id: "u1", interests: [] },
        adoptServices: () => {},
        svc: () => current,
      }),
    },
  });
  t.after(() => h.dispose());
  const { useHomeRankings } = h.load("lib/useHomeRankings.ts");
  const render = () => h.render(() => useHomeRankings([]));
  render();
  await settle();
  assert.equal(render().data.trending[0].likes, 2);
  current = { ...initial, likes: 3, saves: 4 };
  const updated = render();
  assert.equal(updated.data.trending[0].likes, 3);
  assert.equal(updated.data.latest[0].saves, 4);
  assert.equal(calls, 3);
});
