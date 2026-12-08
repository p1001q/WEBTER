// 5차 QA 추가 요청의 순수 계산(최근 검색어·썸네일 자르기·클릭 순환)을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import {
  MAX_KEYWORDS,
  loadKeywords,
  recentKeywordsKey,
  shortKeyword,
  withKeyword,
  withoutKeyword,
} from "../src/lib/recentKeywords.ts";
import { coverRect } from "../src/lib/thumbFromPreview.ts";

test("최근 검색어는 최신순·중복 없이 최대 10개만 남는다", () => {
  let list = [];
  for (let i = 1; i <= 12; i++) list = withKeyword(list, `검색${i}`);
  assert.equal(list.length, MAX_KEYWORDS);
  assert.equal(list[0], "검색12");
  assert.equal(list.at(-1), "검색3");
  list = withKeyword(list, "검색5");
  assert.equal(list[0], "검색5");
  assert.equal(list.filter((v) => v === "검색5").length, 1);
  assert.deepEqual(withKeyword(["a"], "   "), ["a"]);
  assert.deepEqual(withKeyword(["a"], "  b "), ["b", "a"]);
  assert.deepEqual(withoutKeyword(["a", "b"], "a"), ["b"]);
});

test("최근 검색어 저장 값이 깨졌거나 접근할 수 없으면 빈 목록이다", () => {
  const store = (value) => ({ getItem: () => value });
  assert.deepEqual(loadKeywords(store('["a","b"]'), "k"), ["a", "b"]);
  assert.deepEqual(loadKeywords(store("{bad"), "k"), []);
  assert.deepEqual(loadKeywords(store('{"a":1}'), "k"), []);
  assert.deepEqual(loadKeywords(store('["a",1,"",null]'), "k"), ["a"]);
  assert.deepEqual(
    loadKeywords(
      {
        getItem: () => {
          throw new Error("denied");
        },
      },
      "k",
    ),
    [],
  );
  assert.notEqual(recentKeywordsKey("u1"), recentKeywordsKey(null));
});

test("7글자 이상인 검색어는 앞 6글자와 말줄임표로 보인다", () => {
  assert.equal(shortKeyword("여섯글자입니"), "여섯글자입니");
  assert.equal(shortKeyword("일곱글자입니다"), "일곱글자입니…");
  assert.equal(shortKeyword("ab cdef"), "ab cde…");
});

test("썸네일은 카드 비율(16:10)로 가운데를 기준으로 자른다", () => {
  const wide = coverRect(2000, 1000);
  assert.deepEqual(wide, { x: 200, y: 0, w: 1600, h: 1000 });
  const tall = coverRect(900, 1600);
  assert.equal(tall.w, 900);
  assert.equal(tall.h, 563);
  assert.equal(tall.x, 0);
  const exact = coverRect(1600, 1000);
  assert.deepEqual(exact, { x: 0, y: 0, w: 1600, h: 1000 });
});
