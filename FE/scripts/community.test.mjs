// 소통터·비공개 문의 API 클라이언트와 알림·신고 연결을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

function load(realAuth = true) {
  const calls = [];
  const record = (method) => async (path, body) => {
    calls.push([method, path, body]);
    return { active: true, count: 1 };
  };
  const h = harness({
    "./auth/config": { realAuth },
    "./auth/http": {
      getJson: record("GET"),
      postJson: record("POST"),
      putJson: record("PUT"),
      deleteJson: record("DELETE"),
      postForm: async (path, form) => {
        calls.push(["FORM", path, form.get("file")?.name]);
        return { id: "9", contentType: "image/png", size: 8 };
      },
      getBlobUrl: async (path) => {
        calls.push(["BLOB", path]);
        return "blob:x";
      },
    },
  });
  return { calls, ...h.load("api/community.ts"), h };
}

test("게시판별 반응은 공감과 출시 알림 신청 경로로 나뉜다", async () => {
  const { calls, communityApi } = load();
  await communityApi.react({ id: "5", board: "USER" }, true);
  await communityApi.react({ id: "5", board: "SUGGESTION" }, false);
  await communityApi.react({ id: "6", board: "DEVELOPER" }, true);
  await communityApi.react({ id: "6", board: "DEVELOPER" }, false);
  assert.deepEqual(
    calls.map((c) => c.slice(0, 2)),
    [
      ["PUT", "/api/community/posts/5/empathy"],
      ["DELETE", "/api/community/posts/5/empathy"],
      ["PUT", "/api/community/posts/6/launch-subscription"],
      ["DELETE", "/api/community/posts/6/launch-subscription"],
    ],
  );
});

test("목록은 게시판·검색어·정렬·커서를 쿼리로 보낸다", async () => {
  const { calls, communityApi } = load();
  await communityApi.list({
    board: "DEVELOPER",
    q: "달력 앱",
    sort: "reactions",
    cursor: "abc",
  });
  const url = new URL(calls[0][1], "http://x");
  assert.equal(url.pathname, "/api/community/posts");
  assert.equal(url.searchParams.get("board"), "DEVELOPER");
  assert.equal(url.searchParams.get("q"), "달력 앱");
  assert.equal(url.searchParams.get("sort"), "reactions");
  assert.equal(url.searchParams.get("cursor"), "abc");
});

test("투표·의견·첨부·출시 알림 요청은 서버 경로와 본문을 지킨다", async () => {
  const { calls, communityApi } = load();
  await communityApi.vote("7", "CONDITIONAL");
  await communityApi.saveOpinion("7", "좋아요");
  await communityApi.attach("7", "12");
  await communityApi.detach("7", "3");
  await communityApi.launch("7", {
    serviceId: "12",
    message: "출시!",
    expectedRecipients: 4,
  });
  assert.deepEqual(calls, [
    ["PUT", "/api/community/posts/7/vote", { choice: "CONDITIONAL" }],
    ["PUT", "/api/community/posts/7/opinions/mine", { content: "좋아요" }],
    ["POST", "/api/community/posts/7/services", { serviceId: 12 }],
    ["DELETE", "/api/community/posts/7/services/3", undefined],
    [
      "POST",
      "/api/community/posts/7/launch",
      { serviceId: 12, message: "출시!", expectedRecipients: 4 },
    ],
  ]);
});

test("문의 첨부는 multipart 로 올리고 내려받을 때는 인증된 요청으로 받는다", async () => {
  const { calls, inquiryApi } = load();
  const file = new File([new Uint8Array(8)], "a.png", { type: "image/png" });
  const info = await inquiryApi.upload(file);
  assert.equal(info.id, "9");
  assert.equal(await inquiryApi.attachmentUrl("3", "9"), "blob:x");
  assert.deepEqual(calls, [
    ["FORM", "/api/inquiries/attachments", "a.png"],
    ["BLOB", "/api/inquiries/3/attachments/9"],
  ]);
});

test("제재 이의 제기는 본인 전용 경로만 쓴다", async () => {
  const { calls, inquiryApi } = load();
  await inquiryApi.sanction();
  await inquiryApi.appeal("억울해요");
  await inquiryApi.appealDetail("4");
  assert.deepEqual(
    calls.map((c) => c.slice(0, 2)),
    [
      ["GET", "/api/me/sanction"],
      ["POST", "/api/me/sanction/appeals"],
      ["GET", "/api/me/sanction/appeals/4"],
    ],
  );
});

test("서버가 없는 미리보기에서는 쓰기를 거절하고 목록은 비어 있다", async () => {
  const { communityApi, inquiryApi } = load(false);
  assert.deepEqual(await communityApi.list({ board: "USER" }), {
    items: [],
    nextCursor: null,
  });
  await assert.rejects(() => communityApi.create("USER", {}), /미리보기/);
  await assert.rejects(() => inquiryApi.appeal("x"), /미리보기/);
  assert.deepEqual(await inquiryApi.list(), []);
});

test("소통터·문의 알림은 글과 문의 화면으로 이동한다", () => {
  const h = harness();
  const { notificationTarget, ACCESS_CHECKED_KINDS } = h.load(
    "domain/notification.ts",
  );
  const base = { id: "1", sid: "", date: "2026-12-03", read: false };
  for (const kind of ["community-launch", "post-opinion", "suggestion-status"])
    assert.deepEqual(notificationTarget({ ...base, kind, refId: "42" }), {
      to: "communityPost",
      params: { id: "42" },
    });
  assert.deepEqual(notificationTarget({ ...base, kind: "post-opinion" }), {
    to: "community",
    params: {},
  });
  assert.deepEqual(
    notificationTarget({ ...base, kind: "inquiry-answer", refId: "8" }),
    { to: "supportDetail", params: { id: "8" } },
  );
  // 선택형 소통터 알림은 이동 전에 서버가 접근 권한을 다시 확인한다
  assert.ok(ACCESS_CHECKED_KINDS.has("community-launch"));
  assert.ok(!ACCESS_CHECKED_KINDS.has("inquiry-answer"));
});

test("신고 대상에 게시글·의견·관련 서비스 첨부가 있고 사유는 서버와 같다", () => {
  const h = harness();
  const { REPORT_REASONS, REPORT_TARGET_LABELS } = h.load("domain/report.ts");
  for (const t of ["COMMUNITY_POST", "COMMUNITY_OPINION", "POST_SERVICE"])
    assert.ok(REPORT_TARGET_LABELS[t] && REPORT_REASONS[t].length, t);
  assert.ok(!REPORT_REASONS.COMMUNITY_POST.includes("PHISHING_MALWARE"));
  assert.ok(REPORT_REASONS.POST_SERVICE.includes("INAPPROPRIATE_CONTENT"));
});

test("소통터 경로는 로그인 필요 여부와 URL 이 정해져 있다", async () => {
  const { pathFor, AUTH_ONLY, routeNameOf } =
    await import("../src/lib/routes.ts");
  assert.equal(
    pathFor("community", { board: "DEVELOPER" }),
    "/community?board=DEVELOPER",
  );
  assert.equal(routeNameOf("/community/new"), "communityNew");
  assert.equal(routeNameOf("/community/12"), "communityPost");
  assert.equal(routeNameOf("/community/12/edit"), "communityEdit");
  assert.ok(!AUTH_ONLY.has("community") && !AUTH_ONLY.has("communityPost"));
  for (const r of [
    "communityNew",
    "communityEdit",
    "support",
    "supportDetail",
    "sanction",
  ])
    assert.ok(AUTH_ONLY.has(r), r);
});
