// 카테고리 6개 개편과 예전 카테고리 id 변환을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import {
  CATEGORIES,
  categoryIdOf,
  normalizeCategoryIds,
} from "../src/domain/options.ts";
import { CODE_BY_ID, ID_BY_CODE } from "../src/api/real/codes.ts";

test("카테고리는 놀이·창작·생활·학습·도구·기타 순서다", () => {
  assert.deepEqual(
    CATEGORIES.map((c) => c.label),
    ["놀이", "창작", "생활", "학습", "도구", "기타"],
  );
  assert.deepEqual(
    CATEGORIES.map((c) => CODE_BY_ID[c.id]),
    ["PLAY", "CREATIVE", "LIFE", "LEARNING", "TOOLS", "ETC"],
  );
  assert.equal(ID_BY_CODE.TOOLS, "tools");
  assert.equal(ID_BY_CODE.UTILITY, undefined);
});

test("예전 카테고리 id는 새 id로 바꾸고 모르는 값은 버린다", () => {
  assert.equal(categoryIdOf("prod"), "tools");
  assert.equal(categoryIdOf("util"), "tools");
  assert.equal(categoryIdOf("design"), "creative");
  assert.equal(categoryIdOf("dev"), "etc");
  assert.equal(categoryIdOf("play"), "play");
  assert.equal(categoryIdOf("nope"), undefined);
  assert.equal(categoryIdOf("toString"), undefined);
  assert.equal(categoryIdOf(undefined), undefined);
});

test("목록을 바꿀 때 겹치는 카테고리는 처음 것만 남긴다", () => {
  assert.deepEqual(normalizeCategoryIds(["util", "design", "prod"]), [
    "tools",
    "creative",
  ]);
  assert.deepEqual(normalizeCategoryIds(["dev", "etc", "x"]), ["etc"]);
});
