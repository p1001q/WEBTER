import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_SITE_URL = "https://app.webter.test";
process.env.NEXT_PUBLIC_VERCEL_ENV = "production";
delete process.env.SITE_NOINDEX;
const h = harness();
const { shareUrl, readShareRef } = h.load("domain/shareTarget.ts");
const {
  fetchPublicTeam,
  teamMetadata,
  fetchPublicCollection,
  collectionMetadata,
} = h.load("api/real/entityMeta.ts");
const { SITE_DESCRIPTION } = h.load("lib/shareMetadata.ts");

const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});
const serve = (status, data) => {
  globalThis.fetch = async () => ({
    ok: status < 400,
    status,
    json: async () => ({ success: status < 400, data }),
  });
};

test("공유 주소는 기존 상세 주소에 수단 식별값만 붙인다", () => {
  assert.equal(
    shareUrl("https://w.test", "/collections/7", "link"),
    "https://w.test/collections/7?ref=share",
  );
  assert.equal(
    shareUrl("https://w.test", "/services/3?v=abc", "qr"),
    "https://w.test/services/3?v=abc&ref=qr",
  );
  assert.equal(
    shareUrl("https://w.test", "/teams/9", "native_share"),
    "https://w.test/teams/9?ref=native_share",
  );
});

test("ref 는 공유 수단 값만 읽는다", () => {
  assert.equal(readShareRef("?ref=qr"), "qr");
  assert.equal(readShareRef("?ref=share&x=1"), "share");
  assert.equal(readShareRef("?ref=evil"), null);
  assert.equal(readShareRef(""), null);
});

const team = {
  id: "t1",
  name: "팀A",
  publicId: "teama",
  bio: "소개",
  avatarUrl: "https://img.test/a.png",
  moderated: false,
  role: "OWNER",
  manage: { canDelete: true },
};

test("팀 미리보기: 정상 팀은 이름·소개·로고, 제재는 기본 noindex, 없음은 missing", async () => {
  serve(200, team);
  const r = await fetchPublicTeam("t1");
  assert.equal(r.state, "ok");
  // 조회자별 정보(역할·관리 권한)는 서버 렌더링 결과에 남기지 않는다
  assert.equal(r.data.role, null);
  assert.equal(r.data.manage, null);
  const m = teamMetadata(r.data);
  assert.equal(m.title, "팀A / @teama");
  assert.equal(m.description, "소개");
  assert.equal(m.robots.index, true);
  const hidden = teamMetadata({
    ...team,
    moderated: true,
    name: "비공개된 팀",
  });
  assert.equal(hidden.robots.index, false);
  assert.equal(hidden.alternates, undefined);
  assert.doesNotMatch(JSON.stringify(hidden), /팀A|teama/);
  serve(404);
  assert.equal((await fetchPublicTeam("t1")).state, "missing");
  serve(500);
  assert.equal((await fetchPublicTeam("t1")).state, "error");
  assert.equal((await fetchPublicTeam("../x")).state, "missing");
});

test("컬렉션 미리보기: 공개·정상만 노출하고 조회자별 항목은 비운다", async () => {
  const base = {
    id: "5",
    title: "내 모음",
    summary: "",
    liked: true,
    saved: true,
    canLike: true,
    canSave: true,
    manage: { itemLimit: 1 },
  };
  serve(200, { ...base, visibility: "PUBLIC", moderation: "NORMAL" });
  const r = await fetchPublicCollection("5");
  assert.equal(r.state, "ok");
  assert.equal(r.data.liked, false);
  assert.equal(r.data.manage, null);
  const m = collectionMetadata(r.data);
  assert.equal(m.title, "내 모음");
  assert.equal(m.description, SITE_DESCRIPTION);
  serve(200, { ...base, visibility: "PRIVATE", moderation: "NORMAL" });
  assert.equal((await fetchPublicCollection("5")).state, "missing");
  serve(200, { ...base, visibility: "PUBLIC", moderation: "TEMP_HIDDEN" });
  assert.equal((await fetchPublicCollection("5")).state, "missing");
});

test("공유·가입·검색 이벤트 계약은 허용된 값만 통과시킨다", () => {
  const { externalEvent } = h.load("lib/analyticsEvents.ts");
  assert.ok(
    externalEvent("share_link_copied", {
      target_type: "team",
      share_method: "link",
    }),
  );
  assert.ok(
    externalEvent("qr_downloaded", {
      target_type: "collection",
      share_method: "qr",
    }),
  );
  assert.equal(
    externalEvent("qr_downloaded", {
      target_type: "collection",
      share_method: "link",
    }),
    null,
  );
  assert.ok(
    externalEvent("native_share_completed", {
      target_type: "profile",
      share_method: "native_share",
    }),
  );
  assert.ok(externalEvent("sign_up", { method: "google" }));
  assert.equal(
    externalEvent("sign_up", { method: "google", email: "a@b.c" }),
    null,
  );
  assert.ok(externalEvent("login", { method: "google" }));
  assert.ok(externalEvent("search_no_results", { list_type: "search" }));
  // 검색어 원문 같은 알 수 없는 필드가 섞이면 전체를 거부한다
  assert.equal(
    externalEvent("search_no_results", { list_type: "search", q: "엑셀" }),
    null,
  );
  assert.ok(
    externalEvent("service_registration_started", { target_type: "service" }),
  );
});
