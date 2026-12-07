// 올리기 전 이미지 압축 계획을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import {
  MAX_EDGE,
  SKIP_BYTES,
  planCompression,
} from "../src/lib/imageCompress.ts";

test("긴 변이 한도를 넘으면 비율을 유지해 줄인다", () => {
  const p = planCompression(4000, 3000, 4_000_000, "image/jpeg");
  assert.equal(p.skip, false);
  assert.equal(p.width, MAX_EDGE);
  assert.equal(p.height, 1440);
  const tall = planCompression(3000, 6000, 5_000_000, "image/png");
  assert.equal(tall.height, MAX_EDGE);
  assert.equal(tall.width, 960);
});

test("한도 이하의 큰 파일은 크기는 그대로 두고 WebP 로 다시 저장한다", () => {
  const p = planCompression(1600, 1200, SKIP_BYTES + 1, "image/png");
  assert.equal(p.skip, false);
  assert.equal(p.width, 1600);
  assert.equal(p.height, 1200);
});

test("이미 작은 파일·WebP·읽지 못한 크기는 원본을 그대로 쓴다", () => {
  assert.equal(planCompression(800, 600, SKIP_BYTES, "image/jpeg").skip, true);
  assert.equal(planCompression(6000, 4000, 9_000_000, "image/webp").skip, true);
  assert.equal(planCompression(0, 0, 100, "image/png").skip, true);
});

test("줄인 크기는 1픽셀 미만이 되지 않는다", () => {
  const p = planCompression(100000, 10, 1_000_000, "image/png");
  assert.equal(p.width, MAX_EDGE);
  assert.equal(p.height, 1);
});
