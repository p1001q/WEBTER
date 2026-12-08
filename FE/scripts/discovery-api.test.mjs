// 탐색 API 요청 경로와 응답 변환을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness({
  "../auth/http": { getJson: async () => assert.fail("요청하지 않는다") },
});
const api = h.load("api/real/discoveryApi.ts");
const { searchParams } = h.load("api/real/serviceSearchApi.ts");

const filter = {
  cats: ["play"],
  type: [],
  devices: [],
  price: [],
  owner: [],
  langs: [],
  use: ["live"],
};
const query = (f) => ({ q: "", filter: f, mobileOnly: false, sort: "new" });

test("태그 목록 요청은 카테고리 코드와 서비스 수 하한·개수를 보낸다", () => {
  assert.equal(
    api.popularTagsPath([], 1, 10),
    "/api/services/tags/popular?minServices=1&limit=10",
  );
  assert.equal(
    decodeURIComponent(api.popularTagsPath(["play", "learn"], 2, 10)),
    "/api/services/tags/popular?minServices=2&limit=10&category=PLAY,LEARNING",
  );
});

test("랜덤 요청은 카테고리·모바일·최근 목록을 보내고 없는 값은 생략한다", () => {
  assert.equal(api.randomPath([], false, []), "/api/services/random");
  assert.equal(
    decodeURIComponent(api.randomPath(["tools"], true, ["3", "2"])),
    "/api/services/random?category=TOOLS&mobile=true&exclude=3,2",
  );
});

test("정확한 태그 필터는 검색어 q와 별개의 tag 파라미터로 보낸다", () => {
  const withTag = searchParams(query({ ...filter, tag: "퍼즐" }), 0);
  assert.equal(withTag.get("tag"), "퍼즐");
  assert.equal(withTag.get("q"), "");
  assert.equal(withTag.get("category"), "PLAY");
  assert.equal(
    searchParams(query({ ...filter, tag: null }), 0).has("tag"),
    false,
  );
  assert.equal(searchParams(query(filter), 0).has("tag"), false);
});

test("순위 목록 요청은 정렬·기간·방향·관심 카테고리·등록 주체를 서버 조건으로 보낸다", () => {
  const p = (extra, f = filter) => searchParams({ ...query(f), ...extra }, 0);
  assert.equal(p({ sort: "trend" }).get("sort"), "TRENDING");
  const pop = p({ sort: "pop", period: "w" });
  assert.deepEqual([pop.get("sort"), pop.get("period")], ["POPULAR", "WEEK"]);
  // 인기순이 아니면 기간을 보내지 않고, 방향·관심 카테고리는 있을 때만 보낸다
  assert.equal(p({ sort: "new", period: "w" }).has("period"), false);
  assert.equal(p({}).has("reverse"), false);
  assert.equal(p({ reverse: true }).get("reverse"), "true");
  assert.equal(p({ prefer: ["play"] }).get("preferCategory"), "PLAY");
  // 개인·팀 중 하나만 고르면 서버가 거르고, 둘 다거나 아무것도 없으면 조건이 아니다
  assert.equal(p({}, { ...filter, owner: ["team"] }).get("ownerKind"), "TEAM");
  assert.equal(p({}, { ...filter, owner: ["solo"] }).get("ownerKind"), "SOLO");
  assert.equal(
    p({}, { ...filter, owner: ["solo", "team"] }).has("ownerKind"),
    false,
  );
});
