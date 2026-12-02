import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
const h = harness();
const { shareUrl, readShareRef } = h.load("domain/shareTarget.ts");
const { teamMetadata, collectionMetadata } = h.load("api/real/entityMeta.ts");
const { SITE_DESCRIPTION } = h.load("lib/shareMetadata.ts");

const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});
const serve = (status, data) => {
  globalThis.fetch = async () => ({
    ok: status < 400,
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

test("팀 미리보기: 정상 팀은 이름·소개·로고, 제재·없음은 기본", async () => {
  serve(200, {
    id: "t1",
    name: "팀A",
    publicId: "teama",
    bio: "소개",
    avatarUrl: "https://img.test/a.png",
    moderated: false,
  });
  const m = await teamMetadata("t1");
  assert.equal(m.title, "팀A / @teama");
  assert.equal(m.description, "소개");
  serve(200, { id: "t1", name: "팀A", moderated: true });
  assert.equal(await teamMetadata("t1"), null);
  serve(404);
  assert.equal(await teamMetadata("t1"), null);
  assert.equal(await teamMetadata("../x"), null);
});

test("모음터 미리보기: 공개·정상만 고유 정보를 낸다", async () => {
  const base = { id: "5", title: "내 모음", summary: "" };
  serve(200, { ...base, visibility: "PUBLIC", moderation: "NORMAL" });
  const m = await collectionMetadata("5");
  assert.equal(m.title, "내 모음");
  assert.equal(m.description, SITE_DESCRIPTION);
  serve(200, { ...base, visibility: "PRIVATE", moderation: "NORMAL" });
  assert.equal(await collectionMetadata("5"), null);
  serve(200, { ...base, visibility: "PUBLIC", moderation: "TEMP_HIDDEN" });
  assert.equal(await collectionMetadata("5"), null);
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
