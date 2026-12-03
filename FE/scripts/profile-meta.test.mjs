import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_SITE_URL = "https://app.webter.test";
process.env.NEXT_PUBLIC_VERCEL_ENV = "production";
delete process.env.SITE_NOINDEX;
const h = harness();
const { fetchPublicProfile, profileMetadata } = h.load(
  "api/real/profileMeta.ts",
);
const { SITE_DESCRIPTION } = h.load("lib/shareMetadata.ts");

const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});

const serve = (status, data) => {
  const calls = [];
  globalThis.fetch = async (url) => {
    calls.push(String(url));
    return {
      ok: status < 400,
      status,
      json: async () => ({ success: status < 400, data }),
    };
  };
  return calls;
};

const ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
const profile = {
  id: ID,
  username: "maker",
  nickname: "메이커",
  avatarUrl: "https://cdn.test/a.png",
  bio: " 타이머를 만들어요 ",
  links: [],
  serviceCount: 1,
  receivedLikes: 0,
  moderated: false,
};

test("프로필을 로그인 없이 읽는다", async () => {
  const calls = serve(200, profile);
  const r = await fetchPublicProfile(ID);
  assert.equal(r.state, "ok");
  assert.equal(r.data.nickname, "메이커");
  assert.equal(calls[0], `http://be.test/api/users/${ID}`);
});

test("없는 사용자·UUID가 아닌 값은 missing, 서버에 닿지 않으면 error 다", async () => {
  serve(404, null);
  assert.equal((await fetchPublicProfile(ID)).state, "missing");
  const calls = serve(200, profile);
  assert.equal((await fetchPublicProfile("../services/1")).state, "missing");
  assert.equal(calls.length, 0);
  globalThis.fetch = async () => {
    throw new Error("down");
  };
  assert.equal((await fetchPublicProfile(ID)).state, "error");
});

test("제목은 닉네임 / @아이디, 설명은 소개, 이미지는 프로필 사진이고 색인 대상이다", () => {
  const m = profileMetadata(ID, profile);
  assert.equal(m.title, "메이커 / @maker");
  assert.equal(m.openGraph.title, "메이커 / @maker");
  assert.equal(m.openGraph.description, "타이머를 만들어요");
  assert.deepEqual(m.openGraph.images, [{ url: "https://cdn.test/a.png" }]);
  assert.equal(m.alternates.canonical, `/users/${ID}`);
  assert.equal(m.robots.index, true);
});

test("소개·사진이 없으면 사이트 기본 설명·이미지를 쓴다", () => {
  const m = profileMetadata(ID, { ...profile, bio: "", avatarUrl: null });
  assert.equal(m.description, SITE_DESCRIPTION);
  assert.equal(m.openGraph.images[0].url, "/og-default.png");
});

test("제재된(moderated) 프로필은 이름·소개·사진을 쓰지 않고 noindex 이며 canonical 이 없다", () => {
  const m = profileMetadata(ID, { ...profile, moderated: true, bio: "" });
  assert.equal(m.title, "비공개 프로필");
  assert.equal(m.robots.index, false);
  assert.equal(m.alternates, undefined);
  assert.equal(m.openGraph.images[0].url, "/og-default.png");
  assert.doesNotMatch(JSON.stringify(m), /메이커|maker/);
});
