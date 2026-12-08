import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const require = createRequire(import.meta.url);
const { default: loader } = require("next/dist/shared/lib/image-loader");
const { imageConfigDefault } = require("next/dist/shared/lib/image-config");
const config = {
  ...imageConfigDefault,
  ...harness().load("../next.config.ts").default("phase-development-server")
    .images,
};

test("공통 로고의 버전 쿼리는 허용하고 다른 로컬 이미지의 쿼리는 허용하지 않는다", () => {
  for (const src of [
    "/brand/webter-wordmark.png?v=nubi-colors-20261208",
    "/brand/webter-mini.png?v=next-brand",
    "/icon.png",
  ]) {
    assert.match(
      loader({ config, src, width: 256, quality: 75 }),
      /^\/_next\/image\?/,
    );
  }
  assert.throws(
    () => loader({ config, src: "/other.png?v=test", width: 256, quality: 75 }),
    /localPatterns/,
  );
});
