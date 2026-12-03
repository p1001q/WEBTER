import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const {
  OwnAnalytics,
  classifyReferrer,
  pathSource,
  DENIAL_KEY,
  VISITOR_KEY,
  SESSION_KEY,
  SESSION_IDLE_MS,
} = h.load("lib/ownAnalytics.ts");

function make(initial = {}) {
  const store = new Map(Object.entries(initial));
  let t = 1_000_000;
  let n = 0;
  const sent = [];
  const timers = [];
  const own = new OwnAnalytics({
    storage: {
      getItem: (k) => (store.has(k) ? store.get(k) : null),
      setItem: (k, v) => store.set(k, String(v)),
      removeItem: (k) => store.delete(k),
    },
    now: () => t,
    uuid: () => `00000000-0000-4000-8000-${String(++n).padStart(12, "0")}`,
    send: async (b) => sent.push(b),
    setTimer: (fn) => timers.push(fn),
    clearTimer: () => {},
  });
  return {
    own,
    store,
    sent,
    timers,
    advance: (ms) => (t += ms),
  };
}
const ev = {
  type: "collection_viewed",
  targetType: "COLLECTION",
  targetId: "1",
};

test("동의 전에는 아무것도 만들거나 보내지 않는다", async () => {
  const m = make();
  m.own.track(ev);
  await m.own.flush();
  assert.equal(m.sent.length, 0);
  assert.equal(m.store.has(VISITOR_KEY), false);
  assert.equal(m.store.has(SESSION_KEY), false);
});

test("허용 후에만 식별값을 만들고 일괄 전송한다", async () => {
  const m = make();
  m.own.setSources("instagram", "search");
  m.own.choose("granted");
  m.own.track(ev);
  m.own.track({
    ...ev,
    type: "profile_viewed",
    targetType: "PROFILE",
    targetId: "u",
  });
  await m.own.flush();
  assert.equal(m.sent.length, 1);
  const body = m.sent[0];
  assert.equal(body.consent, true);
  assert.equal(body.events.length, 2);
  assert.equal(body.events[0].entrySource, "instagram");
  assert.equal(body.events[0].previousSource, "search");
  assert.ok(m.store.has(VISITOR_KEY));
});

test("거부하면 식별값·세션·대기열을 지우고 거부만 저장한다", async () => {
  const m = make();
  m.own.choose("granted");
  m.own.track(ev);
  await m.own.flush();
  m.own.track(ev);
  m.own.choose("denied");
  await m.own.flush();
  assert.equal(m.sent.length, 1);
  assert.equal(m.store.has(VISITOR_KEY), false);
  assert.equal(m.store.has(SESSION_KEY), false);
  assert.equal(m.store.get(DENIAL_KEY), "denied");
  m.own.track(ev);
  await m.own.flush();
  assert.equal(m.sent.length, 1);
});

test("새 문서에서는 저장된 거부만 복원하고 허용은 복원하지 않는다", () => {
  assert.equal(make({ [DENIAL_KEY]: "denied" }).own.snapshot(), "denied");
  assert.equal(make().own.snapshot(), null);
});

test("세션은 30분 활동이 없으면 새로 시작하고 활동이 있으면 이어진다", async () => {
  const m = make();
  m.own.choose("granted");
  m.own.track(ev);
  await m.own.flush();
  const first = m.sent[0].sessionId;
  m.advance(SESSION_IDLE_MS - 1000);
  m.own.track(ev);
  await m.own.flush();
  assert.equal(m.sent[1].sessionId, first);
  m.advance(SESSION_IDLE_MS + 1);
  m.own.track(ev);
  await m.own.flush();
  assert.notEqual(m.sent[2].sessionId, first);
});

test("전송 실패는 재시도하지 않고 예외를 밖으로 내지 않는다", async () => {
  const m = make();
  m.own.choose("granted");
  m.own.track(ev);
  const orig = m.own.deps.send;
  m.own.deps.send = async () => {
    throw new Error("offline");
  };
  await m.own.flush();
  m.own.deps.send = orig;
  await m.own.flush();
  assert.equal(m.sent.length, 0);
});

test("유입 채널 분류는 도메인만 쓰고 모르면 external, 없으면 direct", () => {
  assert.equal(classifyReferrer("", "w.test"), "direct");
  assert.equal(
    classifyReferrer("https://www.google.com/search?q=x", "w.test"),
    "google",
  );
  assert.equal(
    classifyReferrer("https://m.search.naver.com/x", "w.test"),
    "naver",
  );
  assert.equal(
    classifyReferrer("https://l.instagram.com/?u=a", "w.test"),
    "instagram",
  );
  assert.equal(classifyReferrer("https://t.co/abc", "w.test"), "x");
  assert.equal(
    classifyReferrer("https://blog.example.org/post", "w.test"),
    "external",
  );
  assert.equal(classifyReferrer("https://w.test/home", "w.test"), "direct");
  assert.equal(classifyReferrer("not a url", "w.test"), "direct");
});

test("경로를 내부 화면 종류로 분류한다", () => {
  assert.equal(pathSource("/"), "home");
  assert.equal(pathSource("/search"), "search");
  assert.equal(pathSource("/collections/3"), "collection");
  assert.equal(pathSource("/teams/9"), "team");
  assert.equal(pathSource("/about"), "direct");
});

test("캠페인 ID와 경로는 함께 있을 때만 이벤트에 싣는다", async () => {
  const m = make();
  m.own.choose("granted");
  m.own.track({
    ...ev,
    type: "shared_content_viewed",
    campaignId: 7,
    campaignPath: "qr",
  });
  m.own.track({ ...ev, campaignPath: "link" });
  await m.own.flush();
  const [first, second] = m.sent[0].events;
  assert.equal(first.campaignId, 7);
  assert.equal(first.campaignPath, "qr");
  assert.equal(second.campaignId, null);
  assert.equal(second.campaignPath, null);
});

test("연결 정보는 허용 후에만 만들고 서버가 거부하면 세션을 비운다", () => {
  const m = make();
  assert.equal(m.own.link(), null);
  assert.equal(m.store.has(SESSION_KEY), false);
  m.own.choose("granted");
  const link = m.own.link();
  assert.ok(link.sessionId && link.visitorKey);
  m.own.resetIfRejected({ status: "ok" });
  assert.equal(m.store.has(SESSION_KEY), true);
  m.own.resetIfRejected({ status: "session_conflict" });
  assert.equal(m.store.has(SESSION_KEY), false);
  m.own.link();
  m.own.resetIfRejected({ analytics: "consent_revoked" });
  assert.equal(m.store.has(SESSION_KEY), false);
});
