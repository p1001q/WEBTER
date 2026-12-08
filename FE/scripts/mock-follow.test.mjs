import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { followApi } = h.load("api/social.ts");

const people = {
  a: {
    kind: "USER",
    id: "a",
    handle: "aa",
    name: "에이",
    avatarUrl: null,
    moderated: false,
  },
  b: {
    kind: "USER",
    id: "b",
    handle: "bb",
    name: "비",
    avatarUrl: null,
    moderated: false,
  },
  t1: {
    kind: "TEAM",
    id: "t1",
    handle: "team1",
    name: "팀",
    avatarUrl: null,
    moderated: false,
  },
};
const ctx = (viewer) => ({
  viewer,
  profile: (kind, id) => people[id] ?? null,
});

test("팔로워 숫자·목록·내 팔로우 여부가 같은 관계에서 나온다", async () => {
  await followApi.follow("user", "target", ctx("a"));
  const after = await followApi.follow("user", "target", ctx("b"));
  assert.equal(after.followerCount, 2);
  assert.equal(after.viewerFollowing, true);
  assert.equal(
    (await followApi.summary("user", "target", ctx("a"))).viewerFollowing,
    true,
  );
  assert.equal(
    (await followApi.summary("user", "target", ctx("zz"))).viewerFollowing,
    false,
  );
  const list = await followApi.followers(
    "user",
    "target",
    undefined,
    ctx("zz"),
  );
  assert.deepEqual(
    list.items.map((p) => p.id),
    ["b", "a"],
  );
});

test("팔로잉 목록과 팔로잉 수는 본인이 팔로우한 개인·팀이고 해제하면 줄어든다", async () => {
  await followApi.follow("user", "b", ctx("a"));
  await followApi.follow("team", "t1", ctx("a"));
  const me = await followApi.summary("user", "a", ctx("a"));
  assert.equal(me.followingCount >= 2, true);
  const list = await followApi.following("a", undefined, ctx("a"));
  assert.equal(
    list.items.some((p) => p.id === "t1" && p.kind === "TEAM"),
    true,
  );
  assert.equal(
    (await followApi.summary("team", "t1", ctx("a"))).followingCount,
    null,
  );
  const un = await followApi.unfollow("team", "t1", ctx("a"));
  assert.equal(un.followerCount, 0);
  assert.equal(un.viewerFollowing, false);
});

test("자기 자신은 팔로우되지 않는다", async () => {
  const s = await followApi.follow("user", "solo", ctx("solo"));
  assert.equal(s.followerCount, 0);
});
