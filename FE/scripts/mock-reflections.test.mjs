import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const store = new Map();
globalThis.localStorage = {
  get length() {
    return store.size;
  },
  key: (i) => [...store.keys()][i] ?? null,
  getItem: (k) => store.get(k) ?? null,
  setItem: (k, v) => store.set(k, String(v)),
};
const { serviceReflectionApi } = h.load("api/real/reflectionApi.ts");

const note = (id, serviceId, visibility, at) => ({
  id,
  serviceId,
  serviceName: "서비스",
  title: `제목 ${id}`,
  body: "본문",
  visibility,
  revision: "r",
  createdAt: at,
  updatedAt: at,
});
store.set(
  "webter:reflections:u_a",
  JSON.stringify([
    note("n1", "s1", "PUBLIC", "2026-12-01"),
    note("n2", "s1", "PRIVATE", "2026-12-02"),
  ]),
);
store.set(
  "webter:reflections:u_b",
  JSON.stringify([
    note("n3", "s1", "PUBLIC", "2026-12-03"),
    note("n4", "s2", "PUBLIC", "2026-12-04"),
  ]),
);
const authors = (id) => ({
  id,
  nickname: `닉-${id}`,
  username: id,
  avatarUrl: null,
});

test("공개 일지는 로그인 여부와 무관하게 모든 작성자의 것이 서비스별로 나온다", async () => {
  const page = await serviceReflectionApi.list("s1", 0, undefined, authors);
  assert.deepEqual(
    page.items.map((n) => n.id),
    ["n3", "n1"],
  );
  assert.equal(page.items[0].author.nickname, "닉-u_b");
  assert.equal(page.canWrite, false);
});

test("본문 조회도 같은 공개 범위이고 비공개·다른 서비스 일지는 열리지 않는다", async () => {
  const e = await serviceReflectionApi.get("s1", "n1", { id: "u_b" }, authors);
  assert.equal(e.author.id, "u_a");
  assert.equal(e.canManage, false);
  assert.equal(
    (await serviceReflectionApi.get("s1", "n1", { id: "u_a" }, authors))
      .canManage,
    true,
  );
  await assert.rejects(
    serviceReflectionApi.get("s1", "n2", { id: "u_a" }, authors),
  );
  await assert.rejects(
    serviceReflectionApi.get("s1", "n4", undefined, authors),
  );
});
