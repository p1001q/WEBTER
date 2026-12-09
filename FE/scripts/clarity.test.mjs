import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";
import { analyticsBrowser } from "./helpers/analyticsBrowser.mjs";

const h = harness();
const { ClarityRuntime, CLARITY_ENDPOINT } = h.load("lib/clarityRuntime.ts");
const { clarityPage, analyticsSettings } = h.load("lib/analyticsPolicy.ts");
const { securityHeaders } = h.load("lib/securityHeaders.ts");
const enabled = {
  enabled: true,
  gaId: "",
  clarityId: "abc123def",
  clarityEnabled: true,
};

function setup({
  settings = enabled,
  path = "/",
  consent = true,
  masked = true,
  referrer = "",
  deferred = false,
} = {}) {
  const b = analyticsBrowser({ path });
  b.document.referrer = referrer;
  b.document.body.getAttribute = () => (masked ? "true" : null);
  const state = {
    consent,
    loads: 0,
    starts: [],
    stops: 0,
    signals: [],
    requests: [],
    resolve: null,
  };
  b.window.fetch = async (url, options) => {
    state.requests.push({ url, ...options });
    return { ok: true };
  };
  const sdk = {
    start: (config) => state.starts.push(config),
    consentv2: (value) => state.signals.push(value),
    stop: () => {
      state.stops++;
      state.starts.at(-1)?.upload("FLUSH_AFTER_STOP");
    },
  };
  const load = () => {
    state.loads++;
    return deferred
      ? new Promise((resolve) => (state.resolve = resolve))
      : Promise.resolve({ clarity: sdk });
  };
  const runtime = new ClarityRuntime(
    settings,
    b.window,
    b.document,
    () => state.consent,
    load,
  );
  return { ...b, state, sdk, runtime };
}
const settle = async () => {
  await Promise.resolve();
  await Promise.resolve();
};

test("Clarity는 GA ID와 별개이며 명시적 스위치·마스킹·동의를 모두 요구한다", async () => {
  const settings = analyticsSettings({
    enabled: "true",
    production: true,
    vercelEnv: "production",
    siteUrl: "https://app.webter.store",
    clarityId: "abc123def",
    clarityEnabled: "true",
  });
  assert.equal(settings.gaId, "");
  assert.equal(settings.clarityEnabled, true);
  for (const option of [
    { settings: { ...enabled, enabled: false } },
    { settings: { ...enabled, clarityEnabled: false } },
    { settings: { ...enabled, clarityEnabled: undefined } },
    { settings: { ...enabled, clarityId: "bad/identifier" } },
    { consent: false },
    { masked: false },
  ]) {
    const b = setup(option);
    b.runtime.start(b.window.location);
    await settle();
    assert.equal(b.state.loads, 0);
  }
});
for (const path of [
  "/search?q=private",
  "/?q=private",
  "/#private",
  "/services/123",
  "/users/123",
  "/collections/1",
  "/admin",
  "/manage",
  "/login",
]) {
  test(`Clarity는 개인 경로·식별자·쿼리·해시를 받지 않는다: ${path}`, async () => {
    const b = setup({ path });
    b.runtime.start(b.window.location);
    await settle();
    assert.equal(clarityPage(b.window.location), false);
    assert.equal(b.state.loads, 0);
  });
}
test("공개 탐색 화면은 한 번만 시작하고 본문 전체 마스킹·광고 거부를 설정한다", async () => {
  const b = setup({ path: "/random" });
  b.runtime.start(b.window.location);
  b.runtime.start(b.window.location);
  await settle();
  assert.equal(b.state.loads, 1);
  assert.equal(b.state.starts.length, 1);
  assert.deepEqual(b.state.starts[0].mask, ["body"]);
  assert.ok(b.state.starts[0].drop.includes("header"));
  assert.ok(b.state.starts[0].drop.includes("form"));
  assert.deepEqual(b.state.signals, [
    { analytics_Storage: "granted", ad_Storage: "denied" },
  ]);
  b.state.starts[0].upload("MASKED_PUBLIC_PAYLOAD");
  assert.equal(b.state.requests.length, 1);
  assert.equal(b.state.requests[0].url, CLARITY_ENDPOINT);
  assert.equal(b.state.requests[0].credentials, "omit");
  assert.equal(b.state.requests[0].referrerPolicy, "no-referrer");
});
test("비공개 경로나 검색어가 포함된 referrer에서는 Clarity를 시작하지 않는다", async () => {
  for (const referrer of [
    "https://app.webter.store/users/private",
    "https://app.webter.store/?q=private",
    "https://example.com/private",
    "not a URL",
  ]) {
    const b = setup({ referrer });
    b.runtime.start(b.window.location);
    await settle();
    assert.equal(b.state.loads, 0);
  }
});
test("철회 뒤 늦게 로드된 SDK는 시작하지 않는다", async () => {
  const b = setup({ deferred: true });
  b.runtime.start(b.window.location);
  b.runtime.stop();
  b.state.resolve({ clarity: b.sdk });
  await settle();
  assert.equal(b.state.starts.length, 0);
  assert.equal(b.state.requests.length, 0);
});
test("SDK의 종료 flush와 종료 뒤 업로드도 차단하고 진행 중 요청을 취소한다", async () => {
  const b = setup();
  b.runtime.start(b.window.location);
  await settle();
  const upload = b.state.starts[0].upload;
  upload("BEFORE_STOP");
  const signal = b.state.requests[0].signal;
  b.runtime.stop();
  b.runtime.stop();
  upload("AFTER_STOP");
  assert.equal(b.state.stops, 1);
  assert.equal(signal.aborted, true);
  assert.equal(b.state.requests.length, 1);
});
test("이동·다른 탭의 철회는 SDK가 전송하려는 시점에도 재검증한다", async () => {
  for (const change of [
    (b) => (b.state.consent = false),
    (b) =>
      (b.window.location = new URL("https://app.webter.store/users/private")),
  ]) {
    const b = setup();
    b.runtime.start(b.window.location);
    await settle();
    change(b);
    b.state.starts[0].upload("MUST_NOT_SEND");
    assert.equal(b.state.requests.length, 0);
  }
});
test("CSP는 별도 활성화와 유효한 프로젝트 ID가 있을 때만 정확한 Clarity 수집 주소를 연다", () => {
  for (const [analytics, expected] of [
    [enabled, true],
    [{ ...enabled, clarityEnabled: false }, false],
    [{ ...enabled, clarityId: "abc;unsafe" }, false],
    [{ ...enabled, enabled: false }, false],
  ]) {
    const csp = securityHeaders({
      nonce: Buffer.alloc(16, 1).toString("base64"),
      development: false,
      analytics,
    })["Content-Security-Policy"];
    assert.equal(csp.includes("https://www.clarity.ms"), expected);
    assert.doesNotMatch(csp, /googletagmanager|google-analytics/);
  }
});
