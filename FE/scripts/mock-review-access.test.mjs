import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { decorateMockReviews, toggleMockVote, byRecommendation } = h.load(
  "domain/mockReviewAccess.ts",
);

const service = (id, owner) => ({ id, owner, team: null });
const review = (id, sid, uid, over = {}) => ({
  id,
  sid,
  a: { kind: "member", uid },
  rate: "up",
  date: "2026-12-01",
  text: "본문",
  ...over,
});
const none = new Set();

test("제작자는 본인이 아닌 리뷰에 답변하고, 작성자는 본인 리뷰만 수정·삭제한다", () => {
  const [r] = decorateMockReviews(
    [review("r1", "s1", "u_bori")],
    [service("s1", "u_me")],
    "u_me",
    none,
    {},
  );
  assert.deepEqual(
    [r.permissions.canReply, r.permissions.canEdit, r.permissions.canDelete],
    [true, false, false],
  );
  const [mine] = decorateMockReviews(
    [review("r1", "s1", "u_bori")],
    [service("s1", "u_me")],
    "u_bori",
    none,
    {},
  );
  assert.deepEqual(
    [
      mine.permissions.canReply,
      mine.permissions.canEdit,
      mine.permissions.canDelete,
    ],
    [false, true, true],
  );
});

test("추천은 로그인한 회원이 본문 있는 회원 리뷰에 본인 것이 아닐 때만 가능하다", () => {
  const svc = [service("s1", "u_me")];
  const can = (r, me) =>
    decorateMockReviews([r], svc, me, none, {})[0].permissions.canVote;
  assert.equal(can(review("r1", "s1", "u_bori"), "u_x"), true);
  assert.equal(can(review("r1", "s1", "u_bori"), "u_bori"), false);
  assert.equal(can(review("r1", "s1", "u_bori"), null), false);
  assert.equal(
    can(review("r1", "s1", undefined, { a: { kind: "guest" } }), "u_x"),
    false,
  );
  assert.equal(can(review("r1", "s1", "u_bori", { text: "" }), "u_x"), false);
});

test("추천 수·내 선택은 조회자별이고 같은 선택을 다시 누르면 취소된다", () => {
  let votes = toggleMockVote({}, "r1", "u_a", "up");
  votes = toggleMockVote(votes, "r1", "u_b", "up");
  const view = (me) =>
    decorateMockReviews(
      [review("r1", "s1", "u_z")],
      [service("s1", "o")],
      me,
      none,
      votes,
    )[0].votes;
  assert.deepEqual(view("u_a"), { up: 2, down: 0, mine: "up" });
  assert.equal(view("u_c").mine, null);
  votes = toggleMockVote(votes, "r1", "u_a", "up");
  assert.equal(view("u_a").up, 1);
  assert.equal(view("u_a").mine, null);
});

test("추천순은 추천 수, 작성 시각, id 내림차순이다", () => {
  const v = (up) => ({ up, down: 0, mine: null });
  const list = [
    { ...review("r9", "s", "a"), votes: v(1), date: "2026-12-01" },
    { ...review("r10", "s", "a"), votes: v(1), date: "2026-12-01" },
    { ...review("r2", "s", "a"), votes: v(3), date: "2026-11-01" },
    { ...review("r5", "s", "a"), votes: v(1), date: "2026-12-05" },
  ];
  assert.deepEqual(
    [...list].sort(byRecommendation).map((r) => r.id),
    ["r2", "r5", "r10", "r9"],
  );
});
