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

test("정사각형 이미지는 가운데를 1:1로 잘라 최대 512px로 줄인다", () => {
  const wide = planCompression(1600, 400, 200_000, "image/png", true);
  assert.equal(wide.skip, false);
  assert.deepEqual(wide.crop, { x: 600, y: 0, w: 400, h: 400 });
  assert.equal(wide.width, 400);
  assert.equal(wide.height, 400);
  const tall = planCompression(800, 2000, 3_000_000, "image/jpeg", true);
  assert.deepEqual(tall.crop, { x: 0, y: 600, w: 800, h: 800 });
  assert.equal(tall.width, 512);
  assert.equal(tall.height, 512);
});

test("이미 작은 정사각형이면 그대로 쓰고, WebP여도 비율이 다르면 자른다", () => {
  assert.equal(planCompression(300, 300, 50_000, "image/png", true).skip, true);
  assert.equal(
    planCompression(1600, 400, 50_000, "image/webp", true).skip,
    false,
  );
  assert.equal(planCompression(1600, 400, 50_000, "image/webp").skip, true);
});
