// 서비스 검색 결과의 구성(직접 일치 → 카테고리 연결)과 안내 문구를 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";
import {
  arrangeSearchResults,
  mappedResultNote,
} from "../src/domain/search.ts";

// 실제 요청은 하지 않는다. 각 테스트가 요청 함수를 넘긴다
const { searchServices, toSearchResult } = harness({
  "../auth/http": { getJson: async () => assert.fail("요청하지 않는다") },
}).load("api/real/serviceSearchApi.ts");

const page = (ids, total, search) => ({
  items: ids.map((id) => ({ id })),
  page: 0,
  size: 100,
  total,
  search,
});

test("서버 검색 결과의 직접 일치 수와 연결 카테고리를 화면 값으로 바꾼다", () => {
  const r = toSearchResult([
    page(["1", "2", "3"], 3, {
      directTotal: 1,
      mappedCategories: ["PLAY", "LEARNING", "UTILITY"],
    }),
  ]);
  assert.deepEqual(r, {
    ids: ["1", "2", "3"],
    directCount: 1,
    mappedCats: ["play", "learn"],
  });
});

test("검색 결과 페이지를 끝까지 모으고 검색어를 주소에 담는다", async () => {
  const paths = [];
  const get = async (path) => {
    paths.push(path);
    const n = paths.length;
    if (n === 1)
      return page(
        Array.from({ length: 100 }, (_, i) => `a${i}`),
        150,
        { directTotal: 120, mappedCategories: ["TOOLS"] },
      );
    return page(
      Array.from({ length: 50 }, (_, i) => `b${i}`),
      150,
      { directTotal: 120, mappedCategories: ["TOOLS"] },
    );
  };
  const r = await searchServices("엑셀 같은 것", get);
  assert.equal(paths.length, 2);
  assert.match(paths[0], /^\/api\/services\?/);
  assert.equal(
    new URLSearchParams(paths[0].split("?")[1]).get("q"),
    "엑셀 같은 것",
  );
  assert.equal(r.ids.length, 150);
  assert.equal(r.directCount, 120);
  assert.deepEqual(r.mappedCats, ["tools"]);
});

test("필터로 빠진 서비스는 제외하고 직접 일치와 카테고리 연결을 나눈다", () => {
  const pool = [{ id: "a" }, { id: "c" }, { id: "d" }];
  const r = arrangeSearchResults(
    { ids: ["a", "b", "c", "d"], directCount: 2 },
    pool,
  );
  assert.deepEqual(r.direct, [{ id: "a" }]);
  assert.deepEqual(r.mapped, [{ id: "c" }, { id: "d" }]);
});

test("다른 정렬에서도 카테고리로만 찾은 서비스가 직접 일치보다 앞서지 않는다", () => {
  const pool = [
    { id: "a", n: 1 },
    { id: "b", n: 9 },
    { id: "c", n: 5 },
  ];
  const r = arrangeSearchResults(
    { ids: ["a", "b", "c"], directCount: 1 },
    pool,
    (x, y) => y.n - x.n,
  );
  assert.deepEqual(
    [...r.direct, ...r.mapped].map((s) => s.id),
    ["a", "b", "c"],
  );
});

test("안내 문구는 검색어와 카테고리 이름을 자연스럽게 잇는다", () => {
  assert.equal(
    mappedResultNote("심심", ["놀이"]),
    "'심심'과 관련된 놀이 서비스예요",
  );
  assert.equal(
    mappedResultNote("공부", ["학습"]),
    "'공부'와 관련된 학습 서비스예요",
  );
  assert.equal(
    mappedResultNote("영어 게임", ["놀이", "학습"]),
    "'영어 게임'과 관련된 놀이, 학습 서비스예요",
  );
  assert.equal(
    mappedResultNote("Excel", ["도구"]),
    "'Excel'와(과) 관련된 도구 서비스예요",
  );
});
