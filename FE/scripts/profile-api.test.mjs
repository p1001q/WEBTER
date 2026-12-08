import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, nodes } from "./helpers/uiHarness.mjs";

/** 프로필 상단은 팔로우 영역(FollowSection)이 그려 주고, 공통 레이아웃(ProfileHeaderLayout)의 칸(props)에 담겨 있다. 그 안쪽 내용을 펼쳐서 돌려준다 */
const SLOTS = ["avatar", "stats", "title", "links", "side"];
const expandHeader = (tree) => {
  const follow = nodes(tree, (n) => n.type === "FollowSection")[0];
  const header = follow
    ? follow.props.render({ counts: null, action: null, own: false })
    : tree;
  const layout = nodes(header, (n) => n.type === "ProfileHeaderLayout")[0];
  return layout
    ? { type: "div", props: { children: SLOTS.map((k) => layout.props[k]) } }
    : header;
};

const calls = [];
const respond = { value: null };
const h = harness({
  "../auth/http": {
    getJson: async (path) => {
      calls.push(path);
      return respond.value;
    },
  },
  "./interactionApi": {
    mapReview: (r) => ({ item: { kind: "review", ...r } }),
    mapComment: (c) => ({ item: { kind: "comment", ...c } }),
  },
});
const { profileApi, profileToUser } = h.load("api/real/profileApi.ts");

test("프로필의 웹 링크를 새 탭으로 연결하고 지원하지 않는 주소는 숨긴다", (t) => {
  const user = profileToUser({
    id: "u-1",
    username: "maker",
    nickname: "제작자",
    links: [
      { kind: "github", url: "https://github.com/example-user" },
      { kind: "velog", url: "velog.io/@example-user/posts" },
      { kind: "github", url: "https://example.org/profile" },
      { kind: "portfolio", url: "javascript:alert(1)" },
    ],
  });
  const wt = {
    users: { [user.id]: user },
    publicServices: [],
    loadProfile: async () => {},
  };
  const h = harness({ "@/providers/context": { useWt: () => wt } });
  t.after(() => h.dispose());
  const { ProfileScreen } = h.load(
    "app/(main)/users/[id]/_components/ProfileScreen.tsx",
  );
  const tree = h.render(ProfileScreen, { id: user.id });
  const anchors = nodes(expandHeader(tree), (node) => node.type === "a");
  assert.deepEqual(
    anchors.map(({ props }) => props.href),
    ["https://github.com/example-user", "https://velog.io/@example-user/posts"],
  );
  for (const { props } of anchors) {
    assert.equal(props.target, "_blank");
    assert.equal(props.rel, "noopener noreferrer");
    assert.equal(props.onClick, undefined);
  }
});

test("프로필에 연락 이메일이 있으면 주소와 복사 버튼을 보이고 mailto 링크는 두지 않는다", (t) => {
  const user = profileToUser({
    id: "u-2",
    username: "mailer",
    nickname: "연락",
    bio: "",
    links: [],
    contactEmail: "hello@maker.example.com",
  });
  assert.equal(user.contactEmail, "hello@maker.example.com");
  const empty = profileToUser({
    id: "u-3",
    username: "quiet",
    nickname: "조용",
    bio: "",
    links: [],
  });
  assert.equal(empty.contactEmail, null);
  const wt = {
    users: { [user.id]: user, [empty.id]: empty },
    publicServices: [],
    loadProfile: async () => {},
  };
  const h = harness({ "@/providers/context": { useWt: () => wt } });
  t.after(() => h.dispose());
  const { ProfileScreen } = h.load(
    "app/(main)/users/[id]/_components/ProfileScreen.tsx",
  );
  const shown = expandHeader(h.render(ProfileScreen, { id: user.id }));
  const copy = nodes(shown, (node) => node.type === "CopyContactEmail");
  assert.equal(copy.length, 1);
  assert.equal(copy[0].props.email, "hello@maker.example.com");
  assert.equal(
    nodes(shown, (node) => String(node.props?.href ?? "").startsWith("mailto:"))
      .length,
    0,
  );
  const hidden = expandHeader(h.render(ProfileScreen, { id: empty.id }));
  assert.equal(
    nodes(hidden, (node) => node.type === "CopyContactEmail").length,
    0,
  );
});

test("내 계정 응답의 연락 이메일은 로그인 이메일과 따로 옮기고 저장할 때 공백을 지운다", async () => {
  const sent = [];
  const h = harness({
    "../real/imageUpload": { uploadDataUrl: async () => "" },
    "./http": {
      putJson: async (path, body) => {
        sent.push(body);
        return body;
      },
    },
  });
  const { submitProfile, memberToUser } = h.load("api/auth/authApi.ts");
  const member = {
    id: "u-1",
    username: "maker",
    nickname: "제작자",
    email: "login@example.com",
    bio: "",
    links: [],
    interests: [],
    contactEmail: "hello@maker.example.com",
  };
  const u = memberToUser(member);
  assert.equal(u.email, "login@example.com");
  assert.equal(u.contactEmail, "hello@maker.example.com");
  assert.equal(
    memberToUser({ ...member, contactEmail: null }).contactEmail,
    null,
  );

  const base = { handle: "maker", nick: "제작자", links: [] };
  await submitProfile({ ...base, contactEmail: "  hi@maker.example.com " });
  await submitProfile({ ...base, contactEmail: "   " });
  await submitProfile(base);
  assert.deepEqual(
    sent.map((b) => b.contactEmail),
    ["hi@maker.example.com", null, null],
  );
  assert.ok(sent.every((b) => !("email" in b)));
});

test("서버 프로필을 화면용 사용자로 바꾼다(소개·외부 링크)", () => {
  const u = profileToUser({
    id: "u-1",
    username: "maker_one",
    nickname: "제작자",
    avatarUrl: "https://images.example.test/uploads/photo.png",
    bio: "작은 도구를 만들어요",
    links: [
      { kind: "github", url: "https://github.com/maker" },
      { kind: "blog", url: "https://maker.tistory.com" },
      { kind: "portfolio", url: "https://other.example" },
    ],
    serviceCount: 2,
    receivedLikes: 5,
  });
  assert.equal(u.id, "u-1");
  assert.equal(u.nick, "제작자");
  assert.equal(u.handle, "maker_one");
  assert.equal(u.bio, "작은 도구를 만들어요");
  assert.equal(u.avatarImg, "https://images.example.test/uploads/photo.png");
  assert.deepEqual(u.links, [
    ["github", "https://github.com/maker"],
    ["tistory", "https://maker.tistory.com"],
  ]);
});

test("프로필 조회는 사용자 id를 인코딩해 보낸다", async () => {
  calls.length = 0;
  respond.value = {
    id: "a/b",
    username: "x",
    nickname: "y",
    bio: null,
    links: [],
  };
  const u = await profileApi.profile("a/b");
  assert.equal(calls[0], "/api/users/a%2Fb");
  assert.equal(u.bio, "");
});

test("내 좋아요·저장은 서버 순서를 그대로 쓴다", async () => {
  calls.length = 0;
  respond.value = ["3", "1"];
  assert.deepEqual(await profileApi.liked(), ["3", "1"]);
  respond.value = [{ serviceId: "2", savedAt: "2026-11-10T00:00:00Z" }];
  assert.deepEqual(
    (await profileApi.saved()).map((s) => s.serviceId),
    ["2"],
  );
  assert.deepEqual(calls, ["/api/users/me/liked", "/api/users/me/saved"]);
});

test("내 리뷰·댓글은 서비스별 조회와 같은 변환을 쓴다", async () => {
  calls.length = 0;
  respond.value = [{ id: "1" }];
  assert.equal((await profileApi.myReviews())[0].item.kind, "review");
  assert.equal((await profileApi.myComments())[0].item.kind, "comment");
  assert.deepEqual(calls, ["/api/users/me/reviews", "/api/users/me/comments"]);
});

test("프로필 사진 업로드가 끝난 뒤에만 계정 설정을 저장한다", async () => {
  const calls = [];
  const imageUrl = "https://images.example.test/uploads/photo.png";
  const dataUrl = "data:image/png;base64,AAAA";
  const h = harness({
    "../real/imageUpload": {
      uploadDataUrl: async (url) => {
        calls.push(url);
        if (url !== dataUrl) throw new Error("업로드 실패");
        return imageUrl;
      },
    },
    "./http": {
      putJson: async (path, body) => {
        calls.push([path, body.avatarUrl]);
        return { ...body, links: [], interests: [] };
      },
    },
  });
  const { submitProfile, memberToUser } = h.load("api/auth/authApi.ts");
  const user = { handle: "maker", nick: "제작자", links: [] };

  const saved = await submitProfile(user, dataUrl);
  assert.deepEqual(calls, [dataUrl, ["/api/users/me", imageUrl]]);
  assert.equal(memberToUser(saved).avatarImg, imageUrl);

  calls.length = 0;
  await assert.rejects(() => submitProfile(user, "data:bad"), /업로드 실패/);
  assert.deepEqual(calls, ["data:bad"]);

  calls.length = 0;
  await submitProfile(user);
  await submitProfile(user, null);
  assert.deepEqual(calls, [
    ["/api/users/me", undefined],
    ["/api/users/me", ""],
  ]);
});
