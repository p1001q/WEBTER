import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, button, settle } from "./helpers/uiHarness.mjs";
import { analyticsBrowser } from "./helpers/analyticsBrowser.mjs";

function setup(
  t,
  {
    path = "/",
    admin = false,
    verified = true,
    ready = true,
    pub = "public",
    values = new Map(),
  } = {},
) {
  const b = analyticsBrowser({ path, values });
  const previousWindow = Object.getOwnPropertyDescriptor(globalThis, "window"),
    previousDocument = Object.getOwnPropertyDescriptor(globalThis, "document");
  Object.defineProperty(globalThis, "window", {
    configurable: true,
    value: b.window,
  });
  Object.defineProperty(globalThis, "document", {
    configurable: true,
    value: b.document,
  });
  const h = harness(
    {
      "@/api/auth/config": { realAuth: true },
      "@/api/auth/http": {
        getJson: async () => ({ id: "123", visibility: "PUBLIC" }),
      },
      "next/navigation": {
        usePathname: () => b.window.location.pathname,
        useSearchParams: () => new URLSearchParams(b.window.location.search),
      },
      "@/providers/context": {
        useWt: () => ({
          sessionReady: ready,
          analyticsSessionVerified: verified,
          me: admin ? { id: "admin", role: "ADMIN" } : null,
          svc: () => (pub ? { pub } : undefined),
        }),
      },
    },
    { clientSnapshots: true },
  );
  t.after(() => {
    h.dispose();
    if (previousWindow)
      Object.defineProperty(globalThis, "window", previousWindow);
    else delete globalThis.window;
    if (previousDocument)
      Object.defineProperty(globalThis, "document", previousDocument);
    else delete globalThis.document;
  });
  const { Analytics } = h.load("components/analytics/Analytics.tsx");
  const settings = {
    enabled: true,
    gaId: "G-TEST1234",
    clarityId: "abc123def",
  };
  return {
    ...b,
    render: () => h.render(Analytics, { settings, nonce: "nonce" }),
  };
}
test("미선택·거부·과거 허용은 프레임을 로드하지 않는다", (t) => {
  const b = setup(t, {
    values: new Map([["webter.analytics-consent.v1", "granted"]]),
  });
  assert.ok(button(b.render(), "허용"));
  assert.equal(b.frames.length, 0);
  button(b.render(), "거부").props.onClick();
  assert.equal(b.render(), null);
  assert.equal(b.frames.length, 0);
});
test("명시적 허용 후 생성하고 철회 즉시 제거하며 저장 실패에도 새로고침하지 않는다", (t) => {
  const b = setup(t);
  button(b.render(), "허용").props.onClick();
  b.render();
  assert.equal(b.frames.length, 1);
  b.faults.write = b.faults.remove = true;
  b.window.dispatchEvent(new Event("webter:analytics-settings"));
  button(b.render(), "거부").props.onClick();
  assert.equal(b.frames[0].removed, true);
  assert.ok(button(b.render(), "허용"));
});
for (const scenario of [
  { path: "/admin" },
  { admin: true },
  { verified: false },
  { ready: false },
  { path: "/services/123", pub: "private" },
  { path: "/services/123", pub: null },
  { path: "/users/private" },
  { path: "/collections/1" },
]) {
  test(`안전 조건 미확인에서는 허용 버튼과 수집을 시작하지 않는다 ${JSON.stringify(scenario)}`, (t) => {
    const b = setup(t, scenario);
    assert.equal(b.render(), null);
    assert.equal(b.frames.length, 0);
  });
}
test("공개 상세는 안전한 분류 URL만 프레임에 보내고 상세 이벤트를 한 번 연결한다", async (t) => {
  const b = setup(t, { path: "/services/123?q=SYNTHETIC" });
  b.render();
  await settle();
  button(b.render(), "허용").props.onClick();
  b.render();
  b.frames[0].onload();
  b.render();
  assert.equal(b.frames.length, 1);
  assert.equal(b.messages[0].page, "https://app.webter.store/services/detail");
  assert.equal(
    b.messages.filter((x) => x.name === "service_detail_viewed").length,
    1,
  );
});
