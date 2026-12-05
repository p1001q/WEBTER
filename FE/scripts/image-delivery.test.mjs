import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";
const { optimizableImage } = harness().load("lib/imageDelivery.ts");

test("이미지 최적화는 지정한 공개 CDN 업로드만 허용한다", () => {
  const base = "https://d3ajke6npyg3fa.cloudfront.net";
  assert.equal(optimizableImage(`${base}/uploads/demo/budget-1.jpg`), true);
  for (const url of [
    "data:image/png;base64,a",
    "http://127.0.0.1/uploads/a",
    `${base}/private/inquiries/a.png`,
    `${base}/uploads/a?token=x`,
    `${base}/uploads/a#x`,
    "https://other.cloudfront.net/uploads/a",
    "https://u:p@d3ajke6npyg3fa.cloudfront.net/uploads/a",
  ])
    assert.equal(optimizableImage(url), false, url);
});
