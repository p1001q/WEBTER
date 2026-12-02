// 서비스 검색 결과의 구성(직접 일치 → 카테고리 연결)과 안내 문구를 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";
import {
  arrangeSearchResults,
  mappedResultNote,
} from "../src/domain/search.ts";

// 실제 요청은 하지 않는다. 각 테스트가 요청 함수를 넘긴다
const {
  SEARCH_PAGE_SIZE,
  appendResults,
  fetchSearchPage,
  hasMoreResults,
  searchParams,
  shownCount,
  startResults,
  toSearchPage,
} = harness({
  "../auth/http": { getJson: async () => assert.fail("요청하지 않는다") },
}).load("api/real/serviceSearchApi.ts");

const backend = (id, extra = {}) => ({
  id,
  name: `서비스 ${id}`,
  tagline: "",
  description: null,
  url: "https://example.com",
  githubUrl: null,
  owner: { id: "u1", username: "maker", nickname: "제작자" },
  members: [],
  createdAt: "2026-11-01T00:00:00Z",
  categories: ["PLAY"],
  tags: [],
  projectType: "SIDE",
  devices: ["PC", "MOBILE"],
  priceType: "FREE",
  registrantType: "INDIVIDUAL",
  teamName: null,
  languages: ["KO"],
  availability: "AVAILABLE",
  unavailableReason: null,
  visibility: "PUBLIC",
  hiddenReason: null,
  iconUrl: null,
  thumbnailUrl: null,
  previewRatio: "LANDSCAPE",
  previewFit: "COVER",
  previewImages: [],
  allowGuestReviews: true,
  allowAnonymousReviews: true,
  allowAnonymousComments: true,
  views: 0,
  clicks: 0,
  likes: 0,
  saves: 0,
  reviews: { up: 0, down: 0, none: 0 },
  scores: { threeDays: 0, week: 0, month: 0 },
  versions: [],
  ...extra,
});

const filter = {
  cats: [],
  type: [],
  devices: [],
  price: [],
  owner: [],
  langs: [],
  use: ["live"],
};
const query = (over = {}) => ({
  q: "엑셀",
  filter,
  mobileOnly: false,
  sort: "rel",
  ...over,
});

/** 서버처럼 전체 목록에서 요청한 페이지만 돌려주는 가짜 */
const fakeServer = (all, directTotal, calls = []) => {
  return async (path) => {
    calls.push(path);
    const p = new URLSearchParams(path.split("?")[1]);
    const page = Number(p.get("page"));
    const size = Number(p.get("size"));
    return {
      items: all.slice(page * size, (page + 1) * size).map((id) => backend(id)),
      page,
      size,
      total: all.length,
      search: {
        directTotal,
        mappedCategories: ["PLAY", "LEARNING", "UTILITY"],
      },
    };
  };
};

test("검색어·필터·정렬·페이지를 서버 쿼리로 보낸다", () => {
  const p = searchParams(
    query({
      q: "엑셀 같은 것",
      sort: "pop",
      filter: {
        cats: ["play", "learn"],
        type: ["pro"],
        devices: ["pc"],
        price: ["free", "partial"],
        owner: ["team"],
        langs: ["ko"],
        use: ["live", "stop"],
      },
    }),
    3,
  );
  assert.equal(p.get("q"), "엑셀 같은 것");
  assert.equal(p.get("sort"), "POPULAR");
  assert.equal(p.get("page"), "3");
  assert.equal(p.get("size"), String(SEARCH_PAGE_SIZE));
  assert.equal(p.get("category"), "PLAY,LEARNING");
  assert.equal(p.get("type"), "COMMERCIAL");
  assert.equal(p.get("device"), "PC");
  assert.equal(p.get("price"), "FREE,FREEMIUM");
  assert.equal(p.get("registrant"), null);
  assert.equal(p.get("language"), "KO");
  assert.equal(p.get("availability"), "AVAILABLE,UNAVAILABLE");
  assert.equal(searchParams(query({ sort: "new" }), 0).get("sort"), "LATEST");
  assert.equal(searchParams(query(), 0).get("sort"), "RELEVANCE");
  assert.equal(searchParams(query(), 0).get("category"), null);
});

test("모바일 지원만 보기는 모바일 기기 조건으로 보낸다", () => {
  const f = (devices, mobileOnly) =>
    searchParams(query({ mobileOnly, filter: { ...filter, devices } }), 0).get(
      "device",
    );
  assert.equal(f([], true), "MOBILE");
  assert.equal(f(["pc", "mobile"], true), "MOBILE");
  assert.equal(f(["pc"], true), "PC");
  assert.equal(f(["pc"], false), "PC");
  assert.equal(f([], false), null);
});

test("모바일만 보기에서 PC 조건만 고르면 받은 결과에서 모바일 지원 서비스만 남긴다", async () => {
  const get = async () => ({
    items: [
      backend("1", { devices: ["PC"] }),
      backend("2", { devices: ["PC", "MOBILE"] }),
    ],
    page: 0,
    size: 20,
    total: 2,
    search: { directTotal: 2, mappedCategories: [] },
  });
  const page = await fetchSearchPage(
    query({ mobileOnly: true, filter: { ...filter, devices: ["pc"] } }),
    0,
    get,
  );
  assert.deepEqual(
    page.direct.map((s) => s.id),
    ["2"],
  );
  assert.equal(page.filtered, true);
});

test("모바일 필터는 직접 일치와 표현 연결로 먼저 나눈 뒤 각각 적용한다", async () => {
  // 직접 일치 A(PC 전용)가 걸러져도 표현 연결 B가 직접 일치로 바뀌지 않는다
  const get = async () => ({
    items: [
      backend("A", { devices: ["PC"] }),
      backend("B", { devices: ["PC", "MOBILE"] }),
      backend("C", { devices: ["MOBILE"] }),
    ],
    page: 0,
    size: 20,
    total: 3,
    search: { directTotal: 1, mappedCategories: ["PLAY"] },
  });
  const page = await fetchSearchPage(
    query({ mobileOnly: true, filter: { ...filter, devices: ["pc"] } }),
    0,
    get,
  );
  assert.deepEqual(
    page.direct.map((s) => s.id),
    [],
  );
  assert.deepEqual(
    page.mapped.map((s) => s.id),
    ["B", "C"],
  );
  // 둘째 페이지는 앞 페이지까지의 순번으로 직접 일치를 가른다
  const second = toSearchPage(
    {
      items: [backend("D"), backend("E")],
      page: 1,
      size: 2,
      total: 6,
      search: { directTotal: 3, mappedCategories: [] },
    },
    false,
  );
  assert.deepEqual(
    second.direct.map((s) => s.id),
    ["D"],
  );
  assert.deepEqual(
    second.mapped.map((s) => s.id),
    ["E"],
  );
});

test("화면에서 걸러낸 결과 수는 서버 전체 수와 구분한다", () => {
  const r = (over) => ({
    direct: [{ id: "a" }],
    mapped: [],
    total: 45,
    mappedCats: [],
    page: 0,
    filtered: true,
    ...over,
  });
  // 걸렀고 더 받을 페이지가 있으면 아직 알 수 없다
  assert.equal(shownCount(r()), null);
  // 마지막 페이지까지 받았으면 보이는 개수다(서버 total 이 아니다)
  assert.equal(shownCount(r({ page: 2 })), 1);
  // 거르지 않았으면 서버 전체 수다
  assert.equal(shownCount(r({ filtered: false })), 45);
});

test("서버 검색 결과의 직접 일치 수와 연결 카테고리를 화면 값으로 바꾼다", async () => {
  const page = await fetchSearchPage(
    query(),
    0,
    fakeServer(["1", "2", "3"], 1),
  );
  assert.deepEqual(
    page.direct.map((s) => s.id),
    ["1"],
  );
  assert.deepEqual(
    page.mapped.map((s) => s.id),
    ["2", "3"],
  );
  assert.equal(page.total, 3);
  assert.deepEqual(page.mappedCats, ["play", "learn"]);
  assert.deepEqual(
    page.makers.map((m) => m.id),
    ["u1", "u1", "u1"],
  );
});

test("1001개 이상의 검색 결과도 상한 없이 끝까지 이어 받고 누락·중복이 없다", async () => {
  const all = Array.from({ length: 1503 }, (_, i) => `s${i}`);
  const calls = [];
  const get = fakeServer(all, 1200, calls);
  let results = startResults(await fetchSearchPage(query(), 0, get));
  assert.equal(results.direct.length + results.mapped.length, SEARCH_PAGE_SIZE);
  while (hasMoreResults(results))
    results = appendResults(
      results,
      await fetchSearchPage(query(), results.page + 1, get),
    );
  const shown = [...results.direct, ...results.mapped].map((s) => s.id);
  assert.deepEqual(shown, all);
  assert.equal(new Set(shown).size, 1503);
  assert.equal(results.total, 1503);
  assert.equal(results.direct.length, 1200);
  assert.equal(calls.length, Math.ceil(1503 / SEARCH_PAGE_SIZE));
  // 1001번째 이후(초기 목록 상한 밖)도 서버 응답 그대로 포함한다
  assert.ok(
    results.mapped.some((s) => s.id === "s1002") ||
      results.direct.some((s) => s.id === "s1002"),
  );
  assert.equal(hasMoreResults(results), false);
});

test("페이지 사이에 순서가 밀려 겹친 서비스는 한 번만 둔다", () => {
  const page = (ids, n) => ({
    direct: [],
    mapped: ids.map((id) => ({ id })),
    makers: [],
    page: n,
    total: 40,
    mappedCats: [],
    filtered: false,
  });
  const r = appendResults(
    startResults(page(["a", "b", "c"], 0)),
    page(["c", "d"], 1),
  );
  assert.deepEqual(
    r.mapped.map((s) => s.id),
    ["a", "b", "c", "d"],
  );
  assert.equal(r.page, 1);
});

test("결과가 없으면 무관한 서비스로 채우지 않고 더 받을 것도 없다", async () => {
  const get = async () => ({
    items: [],
    page: 0,
    size: 20,
    total: 0,
    search: { directTotal: 0, mappedCategories: [] },
  });
  const r = startResults(
    await fetchSearchPage(query({ q: "없는검색어" }), 0, get),
  );
  assert.deepEqual([...r.direct, ...r.mapped], []);
  assert.equal(hasMoreResults(r), false);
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

test("등록 주체 필터는 서버에 보내지 않고 받은 결과에서 개인·팀만 남긴다", async () => {
  const team = {
    id: "5",
    publicId: "t",
    name: "팀",
    avatarUrl: null,
    moderated: false,
  };
  const get = async () => ({
    items: [
      backend("p1", {
        owner: { id: "u1", username: "m", nickname: "n" },
        team: null,
      }),
      backend("t1", { owner: null, team }),
    ],
    page: 0,
    size: 20,
    total: 2,
    search: { directTotal: 2, mappedCategories: [] },
  });
  const only = async (owner) =>
    (
      await fetchSearchPage(query({ filter: { ...filter, owner } }), 0, get)
    ).direct.map((s) => s.id);
  assert.deepEqual(await only(["team"]), ["t1"]);
  assert.deepEqual(await only(["solo"]), ["p1"]);
  assert.deepEqual(await only(["solo", "team"]), ["p1", "t1"]);
  assert.deepEqual(await only([]), ["p1", "t1"]);
});
