import assert from "node:assert/strict";
import { test } from "node:test";
import vm from "node:vm";
import { harness } from "./helpers/uiHarness.mjs";
import { analyticsBrowser } from "./helpers/analyticsBrowser.mjs";

const h = harness();
const {
  analyticsPage,
  clarityPage,
  analyticsCampaign,
  analyticsSettings,
  readAnalyticsChoice,
} = h.load("lib/analyticsPolicy.ts");
const { AnalyticsRuntime } = h.load("lib/analyticsRuntime.ts");
const { analyticsFrameScript } = h.load("lib/analyticsFrame.ts");
const events = h.load("lib/analyticsEvents.ts");
const settings = { enabled: true, gaId: "G-TEST1234", clarityId: "abc123def" };

const runtime = (b) =>
  new AnalyticsRuntime(
    settings,
    "nonce",
    b.window,
    b.document,
    () => b.permitted,
  );
const production = {
  enabled: "true",
  production: true,
  vercelEnv: "production",
  siteUrl: "https://app.webter.store",
};
test("운영은 명시한 production·정규 origin·스위치 모든 조건을 요구한다", () => {
  assert.equal(analyticsSettings(production).enabled, true);
  for (const override of [
    { enabled: undefined },
    { enabled: "false" },
    { production: false },
    { vercelEnv: undefined },
    { vercelEnv: "preview" },
    { siteUrl: "https://qa.webter.store" },
    { noindex: "true" },
  ])
    assert.equal(
      analyticsSettings({ ...production, ...override }).enabled,
      false,
    );
  assert.equal(readAnalyticsChoice({ getItem: () => "granted" }), null);
  assert.equal(
    readAnalyticsChoice({
      getItem: () => {
        throw Error();
      },
    }),
    null,
  );
});
test("랜덤 발견과 검색 화면도 허용된 공개 화면이고 주소 쿼리는 쓰지 않는다", () => {
  assert.equal(analyticsPage("/random"), "/random");
  assert.equal(analyticsPage("/search"), "/search");
  assert.equal(analyticsPage("/random/1"), null);
});
test("공개 상태를 별도로 확인하며 외부 URL은 자산ID·쿼리·해시를 포함하지 않는다", () => {
  assert.equal(analyticsPage("/services/123"), "/services/detail");
  for (const path of [
    "/admin",
    "/login",
    "/onboarding",
    "/users/123",
    "/teams/1",
    "/collections/1",
    "/services/new",
    "/services/1/edit",
    "/manage",
    "/notifications",
  ])
    assert.equal(analyticsPage(path), null);
  assert.equal(clarityPage(new URL("https://app.webter.store/")), true);
  assert.deepEqual(
    analyticsCampaign(
      new URL("https://app.webter.store/?utm_source=01012345678"),
    ),
    {},
  );
});
test("vendor는 본문에 주입되지 않고 제목/referrer/검색어와 분리한 프레임만 생성한다", () => {
  const b = analyticsBrowser({ path: "/search?q=SYNTHETIC_PRIVATE#token" }),
    r = runtime(b);
  r.page(b.window.location);
  assert.equal(b.frames.length, 1);
  assert.equal(b.frames[0].referrerPolicy, "no-referrer");
  assert.equal(b.messages.length, 0);
  b.frames[0].onload();
  assert.deepEqual(b.messages, [
    {
      kind: "init",
      page: "https://app.webter.store/search",
      entry_channel: "internal",
    },
  ]);
  assert.doesNotMatch(JSON.stringify(b.messages), /SYNTHETIC|token|users/);
});
test("권한/동의 미확인과 localhost는 프레임도 로드하지 않는다", () => {
  const b = analyticsBrowser({ permitted: false });
  runtime(b).page(b.window.location);
  assert.equal(b.frames.length, 0);
  const local = analyticsBrowser();
  local.window.location = new URL("http://localhost:3000/");
  runtime(local).page(local.window.location);
  assert.equal(local.frames.length, 0);
});
test("철회는 대기 이벤트를 폐기하고 unload보다 먼저 통신 CSP를 차단하며 세션쿠키를 보존한다", () => {
  const b = analyticsBrowser(),
    r = runtime(b);
  b.cookies.set("_ga", "vendor");
  b.cookies.set("_clsk", "vendor");
  b.cookies.set("SESSION", "keep");
  r.page(b.window.location);
  r.event({ name: "service_saved", params: { target_type: "service" } });
  const loaded = b.frames[0].onload;
  r.revoke();
  loaded();
  assert.equal(b.messages.length, 0);
  assert.equal(b.frames[0].removed, true);
  assert.match(b.child.policy, /connect-src 'none'/);
  assert.equal(b.child["ga-disable-G-TEST1234"], true);
  assert.deepEqual([...b.cookies], [["SESSION", "keep"]]);
});
test("새 URL로 이동한 직후에는 이전 프레임 이벤트와 스크롤을 전송하지 않는다", () => {
  const b = analyticsBrowser(),
    r = runtime(b);
  r.page(b.window.location);
  b.frames[0].onload();
  b.window.location = new URL("https://app.webter.store/services/627");
  r.event({ name: "service_saved", params: { target_type: "service" } });
  r.scroll(b.window.location);
  assert.equal(b.messages.length, 1);
});
test("스크롤은 같은 허용 수명에서 한 번만 전송한다", () => {
  const b = analyticsBrowser(),
    r = runtime(b);
  r.page(b.window.location);
  b.frames[0].onload();
  r.scroll(b.window.location);
  r.scroll(b.window.location);
  r.stop();
  r.scroll(b.window.location);
  assert.equal(b.messages.filter((x) => x.kind === "scroll").length, 1);
});
test("금지/초과 필드는 버리며 철회/재동의 뒤 늦은 API 성공은 재전송하지 않는다", () => {
  const got = [];
  const sink = (x) => got.push(x);
  events.setAnalyticsEventSink(sink);
  const emit = events.beginAnalyticsAction();
  emit("service_saved", { target_type: "service", target_id: "private" });
  emit("service_saved", { target_type: "service" });
  emit("service_saved", { target_type: "service" });
  assert.equal(got.length, 1);
  const late = events.beginAnalyticsAction();
  events.setAnalyticsEventSink(null);
  events.setAnalyticsEventSink((x) => got.push(x));
  late("review_created", { target_type: "service" });
  assert.equal(got.length, 1);
  assert.equal(events.externalEvent("service_liked", {}), null);
  assert.equal(
    events.externalEvent("preview_image_expanded", {
      target_type: "service",
      image_position: 21,
    }),
    null,
  );
  events.setAnalyticsEventSink(null);
});
test("프레임도 잘못된 message 출처·이벤트·원문 필드를 거부하고 프레임 주소만 정적 경로로 맞춘다", () => {
  let handler;
  const replaced = [];
  const scripts = [];
  const parent = {};
  const window = {
    dataLayer: [],
    addEventListener: (_name, fn) => (handler = fn),
  };
  const document = {
    currentScript: { nonce: "nonce" },
    createElement: () => ({}),
    head: { appendChild: (s) => scripts.push(s) },
  };
  const context = {
    window,
    document,
    parent,
    history: { replaceState: (_s, _t, url) => replaced.push(url) },
    location: { origin: "https://app.webter.store" },
    Date,
    URL,
  };
  vm.runInNewContext(analyticsFrameScript("G-TEST1234"), context);
  const send = (data) =>
    handler({ source: parent, origin: "https://app.webter.store", data });
  send({ kind: "init", page: "https://app.webter.store/search?q=private" });
  assert.equal(scripts.length, 0);
  send({
    kind: "init",
    page: "https://app.webter.store/search",
    entry_channel: "direct_or_unknown",
  });
  send({
    kind: "init",
    page: "https://app.webter.store/search",
    entry_channel: "direct_or_unknown",
  });
  send({
    kind: "event",
    page: "https://app.webter.store/search",
    name: "service_saved",
    params: { target_type: "service", email: "synthetic" },
  });
  assert.equal(scripts.length, 1);
  // 실제 GA4가 자동으로 보내는 page_view와 겹치지 않게 직접 보내는 page_view는 없고, 거부된 이벤트도 쌓이지 않는다
  assert.equal(window.dataLayer.filter((x) => x[0] === "event").length, 0);
  // 자동 page_view가 프레임 주소가 아니라 부모의 허용된 정적 경로로 기록되게 한다(검색어는 이미 거부됨)
  assert.deepEqual(replaced, ["/search"]);
  assert.equal(
    window.dataLayer.find((x) => x[0] === "config")[2].send_page_view,
    false,
  );
});

test("랜덤 발견 화면도 격리 프레임에서 GA 초기화가 실행된다", () => {
  let handler;
  const scripts = [];
  const parent = {};
  const window = {
    addEventListener: (_name, fn) => (handler = fn),
  };
  vm.runInNewContext(analyticsFrameScript("G-TEST1234"), {
    window,
    parent,
    document: {
      currentScript: { nonce: "nonce" },
      createElement: () => ({}),
      head: { appendChild: (script) => scripts.push(script) },
    },
    history: { replaceState() {} },
    location: { origin: "https://app.webter.store" },
    Date,
    URL,
  });
  handler({
    source: parent,
    origin: "https://app.webter.store",
    data: {
      kind: "init",
      page: "https://app.webter.store/random",
      entry_channel: "direct_or_unknown",
    },
  });
  assert.equal(scripts.length, 1);
  assert.equal(
    window.dataLayer.find((x) => x[0] === "config")[2].page_location,
    "https://app.webter.store/random",
  );
});
