import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { decorateMockComments, toggleMockReaction, byReaction } = h.load(
  "domain/mockCommentReactions.ts",
);
const { mapComment } = h.load("api/real/interactionApi.ts");

const c = (id, uid, over = {}) => ({
  id,
  sid: "s1",
  parent: null,
  a: { kind: "member", uid },
  date: "2026-12-01",
  text: "내용",
  ...over,
});

test("서버 댓글의 추천 수·내 추천·누를 수 있는지를 화면 값으로 옮긴다", () => {
  const { item } = mapComment({
    id: "7",
    sid: "1",
    parent: null,
    a: null,
    date: "2026-12-01T00:00:00Z",
    text: "내용",
    edited: false,
    deleted: false,
    mine: false,
    canEdit: false,
    canDelete: false,
    canReply: true,
    replyCount: 0,
    reactionCount: 4,
    reacted: true,
    canReact: true,
  });
  assert.deepEqual(item.reaction, { count: 4, mine: true, canReact: true });
});

test("목업 추천은 본인 댓글·삭제 댓글·비회원에게 막히고 회원당 한 번, 재클릭은 취소다", () => {
  const list = [
    c("a", "u1"),
    c("b", "u2"),
    c("d", "u2", { deleted: true }),
    c("e", "u2", { parent: "b" }),
  ];
  let r = toggleMockReaction({}, "b", "u1");
  r = toggleMockReaction(r, "b", "u3");
  const view = (me) => decorateMockComments(list, me, r);
  assert.deepEqual(view("u1")[1].reaction, {
    count: 2,
    mine: true,
    canReact: true,
  });
  assert.equal(view("u1")[0].reaction.canReact, false);
  assert.equal(view("u1")[2].reaction.canReact, false);
  // 답글에는 추천이 없다
  assert.equal(view("u1")[3].reaction.canReact, false);
  assert.equal(view(null)[1].reaction.canReact, false);
  r = toggleMockReaction(r, "b", "u1");
  assert.equal(view("u1")[1].reaction.count, 1);
  assert.equal(view("u1")[1].reaction.mine, false);
});

test("추천순은 추천 수, 같으면 최신 작성순이고 답글 수는 보지 않는다", () => {
  const r = (id, count, date, replyCount = 0) => ({
    ...c(id, "u"),
    date,
    replyCount,
    reaction: { count, mine: false, canReact: true },
  });
  const sorted = [
    r("1", 1, "2026-12-01", 9),
    r("2", 3, "2026-11-01"),
    r("3", 1, "2026-12-03"),
  ].sort(byReaction);
  assert.deepEqual(
    sorted.map((x) => x.id),
    ["2", "3", "1"],
  );
});
