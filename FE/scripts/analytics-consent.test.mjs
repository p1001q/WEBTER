import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";
import { analyticsBrowser } from "./helpers/analyticsBrowser.mjs";
const h = harness();
const { AnalyticsConsent, ANALYTICS_DENIAL_KEY } = h.load(
  "lib/analyticsConsent.ts",
);
const { securityHeaders } = h.load("lib/securityHeaders.ts");
test("모든 저장소가 실패해도 과거 허용이 다음 문서에서 복원되지 않는다", () => {
  const b = analyticsBrowser({
    values: new Map([["webter.analytics-consent.v1", "granted"]]),
  });
  const first = new AnalyticsConsent(b.window);
  assert.equal(first.snapshot(), null);
  assert.equal(first.choose("granted"), true);
  b.values.set("webter.analytics-consent.v1", "granted");
  b.faults.write = b.faults.remove = true;
  assert.equal(first.choose("denied"), false);
  assert.equal(first.snapshot(), "denied");
  b.faults.write = b.faults.remove = false;
  assert.notEqual(new AnalyticsConsent(b.window).snapshot(), "granted");
});
test("저장 불가 시 새 허용을 수집 권한으로 사용하지 않는다", () => {
  const b = analyticsBrowser();
  b.faults.read = b.faults.write = b.faults.remove = true;
  const c = new AnalyticsConsent(b.window);
  assert.equal(c.choose("granted"), false);
  assert.equal(c.canCollect(), false);
});
test("한 탭의 철회는 다른 탭이 다음 이벤트를 보내기 전에 공유 저장소에서도 확인된다", () => {
  const values = new Map(),
    a = new AnalyticsConsent(analyticsBrowser({ values }).window),
    b = new AnalyticsConsent(analyticsBrowser({ values }).window);
  a.choose("granted");
  b.choose("granted");
  a.choose("denied");
  assert.equal(values.get(ANALYTICS_DENIAL_KEY), "denied");
  assert.equal(b.canCollect(), false);
});
test("문서 종료/bfcache 복원에는 새 명시적 선택이 필요하다", () => {
  const c = new AnalyticsConsent(analyticsBrowser().window);
  c.choose("granted");
  c.endDocumentGrant();
  assert.equal(c.canCollect(), false);
  assert.equal(c.snapshot(), null);
});
test("본문 CSP는 vendor 통신을 허용하지 않으며 외부 실행은 자체 프레임으로 제한한다", () => {
  const headers = securityHeaders({
    nonce: Buffer.alloc(16, 1).toString("base64"),
    development: false,
    analytics: { enabled: true, gaId: "G-TEST", clarityId: "abcde" },
  });
  assert.doesNotMatch(
    headers["Content-Security-Policy"],
    /google-analytics|clarity\.ms|googletagmanager/,
  );
  assert.match(headers["Content-Security-Policy"], /frame-src 'self'/);
  assert.equal(headers["X-Frame-Options"], "DENY");
});
