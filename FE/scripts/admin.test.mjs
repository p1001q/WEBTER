import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const plain = harness();
const {
  AUDIT_ACTION_LABEL,
  AUDIT_TARGET_LABEL,
  DASHBOARD_RANGES,
  DELETE_UNAVAILABLE_TARGETS,
  REPORT_FILTER_OPTIONS,
  adminQuery,
  describeState,
  needsFinalConfirmation,
} = plain.load("domain/admin.ts");
const { REPORT_TARGET_LABELS } = plain.load("domain/report.ts");
const { notificationTarget } = plain.load("domain/notification.ts");
const { pathFor, routeNameOf } = plain.load("lib/routes.ts");

const record = () => {
  const calls = [];
  const h = harness({
    "../auth/http": {
      getJson: async (path) => calls.push(["GET", path]),
      postJson: async (path, data) => calls.push(["POST", path, data]),
      putJson: async (path, data) => calls.push(["PUT", path, data]),
      getBlobUrl: async (path) => calls.push(["BLOB", path]),
    },
  });
  return { calls, adminApi: h.load("api/real/adminApi.ts").adminApi };
};

test("조회 조건은 비어 있는 값을 빼고 인코딩해서 붙인다", () => {
  assert.equal(adminQuery({}), "");
  assert.equal(adminQuery({ q: "", status: undefined, page: 0 }), "?page=0");
  assert.equal(
    adminQuery({ page: 2, q: "가 나&", from: "2026-12-01" }),
    "?page=2&q=%EA%B0%80%20%EB%82%98%26&from=2026-12-01",
  );
});

test("대시보드 기간은 오늘·7일·30일·90일이고 신고 상태 필터에 대기·검토 중·완료가 있다", () => {
  assert.deepEqual(
    DASHBOARD_RANGES.map((r) => r.value),
    ["today", "7d", "30d", "90d"],
  );
  const values = REPORT_FILTER_OPTIONS.map((o) => o.value);
  for (const v of ["WAITING", "REVIEWING", "DONE", "ACTIVE", "ALL"])
    assert.ok(values.includes(v), v);
});

test("이력의 전후 상태를 라벨로 풀어 쓰고 깨진 값은 비운다", () => {
  assert.deepEqual(
    describeState('{"accountStatus":"ACTIVE","openReports":2,"deleted":true}'),
    ["계정 상태: 정상", "미처리 신고: 2", "삭제: 예"],
  );
  assert.deepEqual(describeState('{"visibility":"TEMP_HIDDEN"}'), [
    "공개 상태: 임시 비공개",
  ]);
  assert.deepEqual(describeState('{"unknownKey":"x"}'), ["unknownKey: x"]);
  assert.deepEqual(describeState(null), []);
  assert.deepEqual(describeState("not json"), []);
  assert.deepEqual(describeState("[1]"), []);
});

test("신고 대상 종류는 모두 이력 라벨이 있고 공지·캠페인·문의도 이름이 있다", () => {
  for (const type of Object.keys(REPORT_TARGET_LABELS))
    assert.ok(AUDIT_TARGET_LABEL[type], type);
  for (const type of ["NOTICE", "CAMPAIGN", "INQUIRY"])
    assert.ok(AUDIT_TARGET_LABEL[type], type);
  for (const action of ["RELEASE", "NOTICE_CREATE", "NOTICE_DELETE"])
    assert.ok(AUDIT_ACTION_LABEL[action], action);
});

test("삭제·계정 이용 제한은 최종 확인이 필요하고 프로필·팀은 삭제할 수 없다", () => {
  assert.equal(needsFinalConfirmation("DELETE"), true);
  assert.equal(needsFinalConfirmation("SUSPENDED"), true);
  assert.equal(needsFinalConfirmation("HIDE"), false);
  assert.equal(needsFinalConfirmation("WARNING"), false);
  assert.deepEqual([...DELETE_UNAVAILABLE_TARGETS].sort(), ["PROFILE", "TEAM"]);
});

test("관리자 API: 기존 조회·조치 요청은 그대로이고 확인 표시는 있을 때만 보낸다", async () => {
  const { calls, adminApi } = record();
  const target = { targetType: "SERVICE", targetId: "42" };
  const memberId = "f2c5a55c-30d1-4c60-8dd0-24244b96f9e1";
  await adminApi.reports(0, true, {
    status: "REVIEWING",
    type: "COMMUNITY_POST",
  });
  await adminApi.resolve(target, "DELETE", "위반", true);
  await adminApi.sanction(memberId, "SUSPENDED", "반복 위반", true);
  await adminApi.releaseSanction(memberId, "소명");
  await adminApi.deleteImpact(target);
  await adminApi.startReview(target);
  assert.deepEqual(calls, [
    [
      "GET",
      "/api/admin/reports?page=0&pendingOnly=true&status=REVIEWING&type=COMMUNITY_POST",
    ],
    [
      "POST",
      "/api/admin/reports/SERVICE/42/actions",
      { action: "DELETE", reason: "위반", confirmed: true },
    ],
    [
      "POST",
      `/api/admin/users/${memberId}/sanctions`,
      { action: "SUSPENDED", reason: "반복 위반", confirmed: true },
    ],
    [
      "POST",
      `/api/admin/users/${memberId}/sanctions/release`,
      { reason: "소명" },
    ],
    ["GET", "/api/admin/reports/SERVICE/42/delete-impact"],
    ["POST", "/api/admin/reports/SERVICE/42/review", undefined],
  ]);
});

test("관리자 API: 대시보드·목록 조회는 조건만 보내고 이력에는 수정·삭제 요청이 없다", async () => {
  const { calls, adminApi } = record();
  await adminApi.dashboard("30d");
  await adminApi.members(1, { q: "수연", status: "SUSPENDED" });
  await adminApi.services(0, {
    visibility: "HIDDEN",
    availability: "UNAVAILABLE",
  });
  await adminApi.auditLog(0, { targetType: "NOTICE" });
  await adminApi.tags(0, "퍼즐");
  assert.deepEqual(calls, [
    ["GET", "/api/admin/dashboard?range=30d"],
    ["GET", "/api/admin/members?page=1&q=%EC%88%98%EC%97%B0&status=SUSPENDED"],
    [
      "GET",
      "/api/admin/services?page=0&visibility=HIDDEN&availability=UNAVAILABLE",
    ],
    ["GET", "/api/admin/audit-log?page=0&targetType=NOTICE"],
    ["GET", "/api/admin/taxonomy/tags?page=0&q=%ED%8D%BC%EC%A6%90"],
  ]);
  // 이력·득표·태그 순위·카테고리를 고치는 요청은 만들지 않는다
  for (const name of Object.keys(adminApi))
    assert.ok(
      !/(deleteAudit|updateAudit|editAudit|setVotes|setRank|mergeTags|addCategory|deleteCategory|launchFor|impersonate|loginAs)/i.test(
        name,
      ),
      name,
    );
});

test("공지: 작성은 알림 방식을 보내고 수정에는 알림 항목이 없다", async () => {
  const { calls, adminApi } = record();
  await adminApi.createNotice({
    kind: "MAINTENANCE",
    title: "점검",
    body: "내용",
    pinned: true,
    notifyMode: "OPERATION",
  });
  await adminApi.updateNotice(7, {
    kind: "GENERAL",
    title: "수정",
    body: "본문",
  });
  await adminApi.pinNotice(7, false);
  await adminApi.deleteNotice(7, "잘못 올림");
  assert.deepEqual(calls, [
    [
      "POST",
      "/api/admin/notices",
      {
        kind: "MAINTENANCE",
        title: "점검",
        body: "내용",
        pinned: true,
        notifyMode: "OPERATION",
      },
    ],
    [
      "PUT",
      "/api/admin/notices/7",
      { kind: "GENERAL", title: "수정", body: "본문" },
    ],
    ["PUT", "/api/admin/notices/7/pin", { pinned: false }],
    ["POST", "/api/admin/notices/7/delete", { reason: "잘못 올림" }],
  ]);
});

test("소통터·문의 관리 API는 서버의 운영 경로를 쓰고 첨부는 운영진 인증 경로로만 받는다", async () => {
  const { calls, adminApi } = record();
  await adminApi.insights(5);
  await adminApi.launches(0);
  await adminApi.hideOpinion(9, true, "욕설");
  await adminApi.deleteOpinion(9, "정책 위반");
  await adminApi.setPostOpinions(5, true);
  await adminApi.setGlobalOpinions(true);
  await adminApi.answerSuggestion(5, "검토할게요");
  await adminApi.inquiryAttachment("3", "8");
  assert.deepEqual(calls, [
    ["GET", "/api/admin/community/posts/5/insights"],
    ["GET", "/api/admin/community/launches?page=0"],
    [
      "PUT",
      "/api/admin/community/opinions/9/hidden",
      { hidden: true, reason: "욕설" },
    ],
    ["POST", "/api/admin/community/opinions/9/delete", { reason: "정책 위반" }],
    [
      "PUT",
      "/api/admin/community/posts/5/opinions-disabled",
      { disabled: true },
    ],
    [
      "PUT",
      "/api/admin/community/settings/opinions-disabled",
      { disabled: true },
    ],
    [
      "PUT",
      "/api/admin/community/suggestions/5/answer",
      { content: "검토할게요" },
    ],
    ["BLOB", "/api/admin/inquiries/3/attachments/8"],
  ]);
});

test("공지 알림은 공지 상세로, 필수 운영 안내는 공지일 때만 공지 상세로 간다", () => {
  const base = {
    id: "1",
    kind: "notice",
    actor: undefined,
    sid: "",
    read: false,
  };
  assert.deepEqual(
    notificationTarget({ ...base, kind: "notice", refId: "7" }),
    {
      to: "noticeDetail",
      params: { id: "7" },
    },
  );
  assert.deepEqual(notificationTarget({ ...base, kind: "notice" }), {
    to: "notices",
    params: {},
  });
  assert.deepEqual(
    notificationTarget({
      ...base,
      kind: "operation-notice",
      targetKind: "NOTICE",
      refId: "7",
    }),
    { to: "noticeDetail", params: { id: "7" } },
  );
  // 제재·운영 처리 안내는 공지 화면으로 보내지 않는다
  assert.deepEqual(
    notificationTarget({
      ...base,
      kind: "operation-notice",
      targetKind: "ACCOUNT",
    }),
    { to: "notifications", params: {} },
  );
});

test("공지 경로는 목록과 상세가 있고 비로그인도 열 수 있다", () => {
  assert.equal(pathFor("notices"), "/notices");
  assert.equal(pathFor("noticeDetail", { id: "7" }), "/notices/7");
  assert.equal(routeNameOf("/notices"), "notices");
  assert.equal(routeNameOf("/notices/7"), "noticeDetail");
  const { AUTH_ONLY } = plain.load("lib/routes.ts");
  assert.equal(AUTH_ONLY.has("notices"), false);
  assert.equal(AUTH_ONLY.has("noticeDetail"), false);
});
