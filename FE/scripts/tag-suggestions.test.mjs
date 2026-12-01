// 카테고리 기반 추천 태그와 태그 추가 규칙을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import {
  TAG_SUGGESTIONS,
  suggestedTags,
  withTag,
} from "../src/domain/tagSuggestions.ts";
import { CATEGORIES } from "../src/domain/options.ts";
import { POLICY } from "../src/domain/policy.ts";

test("태그는 최대 10개다", () => {
  assert.equal(POLICY.maxTags, 10);
});

test("모든 카테고리에 추천 태그가 있다", () => {
  for (const c of CATEGORIES) assert.ok(TAG_SUGGESTIONS[c.id].length > 0);
});

test("카테고리를 고르지 않으면 추천 태그가 없다", () => {
  assert.deepEqual(suggestedTags([], []), []);
});

test("한 카테고리는 목록 순서 그대로 모두 보여 준다", () => {
  assert.deepEqual(suggestedTags(["life"], []), [...TAG_SUGGESTIONS.life]);
});

test("여러 카테고리는 고른 순서대로 잇고 겹치는 태그는 한 번만 넣는다", () => {
  const r = suggestedTags(["learn", "play"], []);
  assert.deepEqual(r.slice(0, TAG_SUGGESTIONS.learn.length), [
    ...TAG_SUGGESTIONS.learn,
  ]);
  // 퀴즈는 학습·놀이 모두에 있어 학습 쪽 자리에만 남는다
  assert.equal(r.filter((t) => t === "퀴즈").length, 1);
  assert.equal(r.indexOf("퀴즈"), TAG_SUGGESTIONS.learn.indexOf("퀴즈"));
  assert.equal(r.length, new Set(r).size);
  const reversed = suggestedTags(["play", "learn"], []);
  assert.equal(reversed[0], "보드게임");
});

test("이미 추가한 태그는 대소문자와 #에 관계없이 뺀다", () => {
  const r = suggestedTags(["tools"], ["#ai", "번역"]);
  assert.ok(!r.includes("AI"));
  assert.ok(!r.includes("번역"));
  assert.equal(r[0], "생산성");
});

test("추천 태그는 직접 입력과 같은 규칙으로 더한다", () => {
  assert.deepEqual(withTag([], "#보드게임", 10), ["보드게임"]);
  assert.deepEqual(withTag(["AI"], "ai", 10), ["AI"]);
  assert.deepEqual(withTag(["a"], "   ", 10), ["a"]);
});

test("태그가 10개 차면 더 추가하지 않는다", () => {
  const full = Array.from({ length: 10 }, (_, i) => `t${i}`);
  assert.equal(withTag(full, "보드게임", POLICY.maxTags), full);
  assert.deepEqual(withTag(full.slice(0, 9), "보드게임", POLICY.maxTags), [
    ...full.slice(0, 9),
    "보드게임",
  ]);
});
