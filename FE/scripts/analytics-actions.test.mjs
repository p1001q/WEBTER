import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, deferred, settle } from "./helpers/uiHarness.mjs";

function setup(t, api = {}, extra = {}) {
  const previous = Object.getOwnPropertyDescriptor(globalThis, "window");
  Object.defineProperty(globalThis, "window", {
    configurable: true,
    value: { setTimeout: () => 1, clearTimeout() {}, open() {} },
  });
  const h = harness({
    "@/api/auth/config": { realAuth: true, API_BASE: "http://api.test" },
    "@/api/real/interactionApi": {
      interactionApi: { service: async () => ({}), ...api },
    },
    "@/api/real/profileApi": {
      profileApi: { liked: async () => [], saved: async () => [] },
    },
  });
  const events = h.load("lib/analyticsEvents.ts"),
    got = [];
  events.setAnalyticsEventSink((event) => got.push(event));
  const noop = () => {};
  const props = {
    viewerEpoch: { current: 1 },
    me: null,
    meId: null,
    myTeamIds: new Set(),
    reviews: [],
    comments: [],
    setServices: noop,
    setReviews: noop,
    setComments: noop,
    setGuestReviewed: noop,
    setUsers: noop,
    setLikes: noop,
    setSaves: noop,
    setOffline: noop,
    toast: noop,
    go: noop,
    call: (run) => run(),
    act: async (_what, run) => {
      try {
        await run();
        return true;
      } catch {
        return false;
      }
    },
    ...extra,
  };
  const { useRealInteractions } = h.load("providers/useRealInteractions.ts");
  const render = () => h.render(useRealInteractions, props).actions;
  t.after(() => {
    events.setAnalyticsEventSink(null);
    h.dispose();
    if (previous) Object.defineProperty(globalThis, "window", previous);
    else delete globalThis.window;
  });
  return { events, got, props, render };
}
test("저장 성공/해제는 상태 전환당 한 건이며 서비스 하트는 새 외부 반응으로 만들지 않는다", async (t) => {
  const b = setup(t, {
    reactions: async () => ({ liked: false, saved: false }),
    setReaction: async (_sid, _type, on) => ({ on }),
  });
  await b.render().toggleSave("s");
  await b.render().toggleSave("s");
  await b.render().toggleLike("s");
  assert.deepEqual(
    b.got.map((x) => x.name),
    ["service_saved", "service_unsaved"],
  );
});
test("저장 실패와 중복 클릭은 성공 이벤트를 만들지 않는다", async (t) => {
  const pending = deferred();
  let calls = 0;
  const b = setup(t, {
    reactions: async () => ({ liked: false, saved: false }),
    setReaction: () => {
      calls++;
      return pending.promise;
    },
  });
  const first = b.render().toggleSave("s");
  await settle();
  await b.render().toggleSave("s");
  pending.reject(Error("failure"));
  await first;
  assert.equal(calls, 1);
  assert.equal(b.got.length, 0);
});
test("동의 철회 뒤 늦은 저장 성공은 재동의 수명으로 넘어오지 않는다", async (t) => {
  const pending = deferred();
  const b = setup(t, {
    reactions: async () => ({ liked: false, saved: false }),
    setReaction: () => pending.promise,
  });
  const first = b.render().toggleSave("s");
  await settle();
  b.events.setAnalyticsEventSink(null);
  b.events.setAnalyticsEventSink((event) => b.got.push(event));
  pending.resolve({ on: true });
  await first;
  assert.equal(b.got.length, 0);
});
test("리뷰 작성/삭제 성공은 본문과 식별자를 전송하지 않는다", async (t) => {
  const b = setup(
    t,
    {
      addReview: async (sid) => ({
        item: {
          id: "private-review",
          sid,
          rate: "up",
          text: "SYNTHETIC_PRIVATE_BODY",
        },
      }),
      deleteReview: async () => {},
    },
    { reviews: [{ id: "r", sid: "s" }] },
  );
  await b.render().addReview({ id: "s", owner: "other" }, "member", {
    text: "SYNTHETIC_PRIVATE_BODY",
    rate: "up",
  });
  await b.render().deleteReview("r");
  assert.deepEqual(
    b.got.map((x) => x.name),
    ["review_created", "service_rating_changed", "review_deleted"],
  );
  assert.doesNotMatch(JSON.stringify(b.got), /SYNTHETIC|private-review|"sid"/);
});
test("댓글/답글 작성과 삭제는 실제 성공 이후 한 건씩 기록한다", async (t) => {
  const b = setup(
    t,
    {
      addComment: async (sid) => ({ item: { id: "c", sid } }),
      deleteComment: async () => {},
    },
    { comments: [{ id: "c", sid: "s" }] },
  );
  await b.render().addComment({ id: "s" }, { text: "SYNTHETIC_PRIVATE_BODY" });
  await b.render().deleteComment("c");
  assert.deepEqual(
    b.got.map((x) => x.name),
    ["comment_created", "comment_deleted"],
  );
});
test("실패한 리뷰·댓글 API는 분석 성공으로 집계하지 않는다", async (t) => {
  const fail = async () => {
    throw Error("failure");
  };
  const b = setup(t, { addReview: fail, addComment: fail });
  await b
    .render()
    .addReview({ id: "s", owner: "other" }, "member", { text: "body" });
  await b.render().addComment({ id: "s" }, { text: "body" });
  assert.equal(b.got.length, 0);
});
test("기존 VIEW/LAUNCH 공식 요청은 유지하고 이용하기 외부 이벤트에 URL을 넣지 않는다", async (t) => {
  const recorded = [];
  const b = setup(t, { record: async (...args) => recorded.push(args) });
  b.render().countView({ id: "s" });
  await b.render().launch({
    id: "s",
    pub: "public",
    use: "live",
    url: "SYNTHETIC_PRIVATE_URL",
  });
  await settle();
  assert.deepEqual(recorded, [
    ["s", "VIEW"],
    ["s", "LAUNCH"],
  ]);
  assert.deepEqual(b.got, [
    { name: "service_launched", params: { target_type: "service" } },
  ]);
});
