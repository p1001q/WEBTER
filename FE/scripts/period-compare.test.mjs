import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const {
  monthRange,
  previousMonth,
  monthError,
  compareRangeError,
  compareCellText,
  compareChangeText,
  periodSummary,
  trendValueText,
  isRateRow,
  pctText,
  KIND_LABEL,
  SOURCE_LABEL,
  SOURCE_CATEGORY_LABEL,
  CATEGORY_ORDER,
  LAUNCH_NOTICES,
  COMPARE_NOTICES,
} = h.load("domain/creatorAnalytics.ts");
const { compareQuery, dashboardQuery } = h.load(
  "api/real/creatorAnalyticsApi.ts",
);
const {
  classifyReferrer,
  GENERAL_SEARCH_SOURCES,
  AI_SEARCH_SOURCES,
  SNS_SOURCES,
} = h.load("lib/ownAnalytics.ts");

const NOW = Date.parse("2026-12-03T16:00:00Z"); // 2026-12-04 KST

test("월 선택은 첫날과 마지막 날로 바뀌고 이번 달까지만 고를 수 있다", () => {
  assert.deepEqual(monthRange("2026-11"), {
    from: "2026-11-01",
    to: "2026-11-30",
  });
  assert.deepEqual(monthRange("2028-02"), {
    from: "2028-02-01",
    to: "2028-02-29",
  });
  assert.deepEqual(monthRange("2026-12"), {
    from: "2026-12-01",
    to: "2026-12-31",
  });
  assert.equal(monthRange("2026-13"), null);
  assert.equal(monthRange("2026-1"), null);
  assert.equal(previousMonth("2026-01"), "2025-12");
  assert.equal(previousMonth("2026-12"), "2026-11");
  assert.equal(monthError("2026-12", NOW), null);
  assert.match(monthError("2027-01", NOW), /이번 달까지/);
  assert.match(monthError("", NOW), /월을 선택/);
});

test("두 기간 직접 지정: 시작일은 오늘 이후 불가, 종료일은 진행 중인 기간을 허용, 366일 제한", () => {
  assert.equal(compareRangeError("2026-11-01", "2026-12-31", NOW), null);
  assert.match(compareRangeError("2026-12-05", "2026-12-06", NOW), /오늘/);
  assert.match(compareRangeError("2026-11-10", "2026-11-01", NOW), /앞설/);
  assert.match(compareRangeError("", "2026-11-01", NOW), /모두 입력/);
  assert.equal(compareRangeError("2025-12-04", "2026-12-04", NOW), null);
  assert.match(compareRangeError("2025-12-03", "2026-12-04", NOW), /366일/);
});

test("지표 칸은 실제 0과 미수집·보관 범위 밖·계산 불가를 구분해 보인다", () => {
  assert.equal(compareCellText(0, "VALUE", false), "0");
  assert.equal(compareCellText(1234, "VALUE", false), "1,234");
  assert.equal(compareCellText(25, "VALUE", true), "25.0%");
  assert.equal(compareCellText("미수집", "NOT_COLLECTED", false), "미수집");
  assert.equal(
    compareCellText("보관 범위 밖", "OUT_OF_RETENTION", false),
    "보관 범위 밖",
  );
  assert.equal(compareCellText(null, "UNAVAILABLE", false), "계산 불가");
  assert.equal(
    compareCellText("해당 없음(분모 0)", "ZERO_DENOMINATOR", true),
    "해당 없음(분모 0)",
  );
  assert.equal(KIND_LABEL.NOT_COLLECTED, "미수집");
  assert.equal(isRateRow("카드 직접 이용 전환율(%)"), true);
  assert.equal(isRateRow("상세 조회(공식)"), false);
});

test("변화 칸은 기준값 0·값 없음에서 변화율을 만들지 않는다", () => {
  const base = { changePct: null, changePoints: null };
  assert.equal(
    compareChangeText({ ...base, changeKind: "COMPUTED", changePct: 33.3 }),
    "+33.3%",
  );
  assert.equal(
    compareChangeText({ ...base, changeKind: "COMPUTED", changePct: -10 }),
    "-10%",
  );
  assert.equal(
    compareChangeText({ ...base, changeKind: "POINTS", changePoints: 2.5 }),
    "+2.5%p",
  );
  assert.match(
    compareChangeText({ ...base, changeKind: "BASE_ZERO" }),
    /기준 0/,
  );
  assert.equal(
    compareChangeText({ ...base, changeKind: "BOTH_ZERO" }),
    "변화 없음",
  );
  assert.equal(
    compareChangeText({ ...base, changeKind: "NOT_COMPARABLE" }),
    "비교 불가",
  );
  assert.ok(
    !compareChangeText({ ...base, changeKind: "BASE_ZERO" }).includes("%"),
  );
});

test("기간 정보는 진행 중인 달과 동일 일수 절단의 실제 집계 범위를 밝힌다", () => {
  assert.equal(
    periodSummary({
      requestedFrom: "2026-11-01",
      requestedTo: "2026-11-30",
      from: "2026-11-01",
      to: "2026-11-30",
      days: 30,
      requestedDays: 30,
      inProgress: false,
      trimmedForEqualDays: false,
    }),
    "2026-11-01 ~ 2026-11-30 (30일)",
  );
  const live = periodSummary({
    requestedFrom: "2026-12-01",
    requestedTo: "2026-12-31",
    from: "2026-12-01",
    to: "2026-12-04",
    days: 4,
    requestedDays: 31,
    inProgress: true,
    trimmedForEqualDays: false,
  });
  assert.match(live, /4일/);
  assert.match(
    live,
    /진행 중이라 오늘까지만 집계\(요청 2026-12-01 ~ 2026-12-31\)/,
  );
  const trimmed = periodSummary({
    requestedFrom: "2026-11-01",
    requestedTo: "2026-11-30",
    from: "2026-11-01",
    to: "2026-11-04",
    days: 4,
    requestedDays: 30,
    inProgress: false,
    trimmedForEqualDays: true,
  });
  assert.match(trimmed, /동일 일수 비교로 요청 30일 중 앞 4일만 사용/);
});

test("월별 추이 값은 숫자·미수집·보관 범위 밖을 구분한다", () => {
  assert.equal(
    trendValueText({ status: "READY", value: 0, reason: null }),
    "0",
  );
  assert.equal(
    trendValueText({
      status: "NOT_COLLECTED",
      value: null,
      reason: "NOT_COLLECTED",
    }),
    "미수집",
  );
  assert.equal(
    trendValueText({
      status: "UNAVAILABLE",
      value: null,
      reason: "RAW_EXPIRED_NOT_FIXED_PERIOD",
    }),
    "보관 범위 밖",
  );
  assert.equal(
    trendValueText({
      status: "UNAVAILABLE",
      value: null,
      reason: "RETENTION_EXPIRED",
    }),
    "보관 범위 밖",
  );
  assert.equal(trendValueText(undefined), "-");
  assert.equal(pctText(null), "-");
  assert.equal(pctText(1 / 3), "33.3%");
});

test("리포트·비교 쿼리는 같은 조건을 쓰고 기준 기간은 둘 다 있을 때만 싣는다", () => {
  const q = {
    scope: "services",
    serviceIds: [3, 4],
    from: "2026-12-01",
    to: "2026-12-31",
  };
  assert.equal(compareQuery(q), dashboardQuery(q));
  const c = compareQuery({
    ...q,
    baseFrom: "2026-11-01",
    baseTo: "2026-11-30",
    equalDays: true,
    trendMonths: 6,
  });
  const p = new URLSearchParams(c);
  assert.equal(p.get("baseFrom"), "2026-11-01");
  assert.equal(p.get("baseTo"), "2026-11-30");
  assert.equal(p.get("equalDays"), "true");
  assert.equal(p.get("trendMonths"), "6");
  assert.equal(p.get("serviceIds"), "3,4");
  assert.equal(
    new URLSearchParams(compareQuery({ ...q, baseFrom: "2026-11-01" })).has(
      "baseFrom",
    ),
    false,
  );
  assert.equal(new URLSearchParams(compareQuery(q)).has("equalDays"), false);
});

test("유입 출처 분류: 확인 가능한 검색·AI 검색·SNS만 구분하고 나머지는 직접 방문·출처 미확인", () => {
  const own = "w.test";
  const c = (ref, search = "") => classifyReferrer(ref, own, search);
  assert.equal(c("https://www.google.com/search?q=x"), "google");
  assert.equal(c("https://www.google.co.kr/"), "google");
  assert.equal(c("https://m.search.naver.com/search.naver?query=x"), "naver");
  assert.equal(c("https://www.bing.com/search?q=x"), "bing");
  assert.equal(c("https://search.daum.net/search?q=x"), "daum");
  assert.equal(c("https://duckduckgo.com/?q=x"), "duckduckgo");
  assert.equal(c("https://chatgpt.com/"), "chatgpt");
  assert.equal(c("https://chat.openai.com/"), "chatgpt");
  assert.equal(c("https://www.perplexity.ai/search/x"), "perplexity");
  assert.equal(c("https://gemini.google.com/app"), "gemini");
  assert.equal(c("https://claude.ai/chat/x"), "claude");
  assert.equal(c("https://copilot.microsoft.com/"), "copilot");
  // Gemini 앱 호스트는 google.com 검색으로 오분류하지 않는다
  assert.notEqual(c("https://gemini.google.com/app"), "google");
  assert.equal(c("https://l.instagram.com/?u=a"), "instagram");
  assert.equal(c("https://t.co/abc"), "x");
  assert.equal(c("https://youtu.be/x"), "youtube");
  // 검색 서비스가 아닌 같은 회사 호스트는 검색으로 보지 않는다
  assert.equal(c("https://mail.google.com/mail"), "external");
  assert.equal(c("https://docs.google.com/document"), "external");
  assert.equal(c("https://blog.naver.com/someone"), "external");
  assert.equal(c("https://cafe.naver.com/x"), "external");
  assert.equal(c("https://evilgoogle.com/"), "external");
  assert.equal(c("https://google.com.evil.example/"), "external");
  assert.equal(c("https://unknown.example/"), "external");
  // 리퍼러가 없거나 같은 사이트면 AI로 추정하지 않고 직접 방문
  assert.equal(c(""), "direct");
  assert.equal(c("not a url"), "direct");
  assert.equal(c("https://w.test/page"), "direct");
});

test("허용된 utm_source만 AI 검색으로 보고 그 밖의 값·URL·검색어는 쓰지 않는다", () => {
  const own = "w.test";
  assert.equal(classifyReferrer("", own, "?utm_source=chatgpt.com"), "chatgpt");
  assert.equal(
    classifyReferrer("", own, "?utm_source=perplexity"),
    "perplexity",
  );
  assert.equal(
    classifyReferrer("https://w.test/", own, "?utm_source=ChatGPT.com&x=1"),
    "chatgpt",
  );
  // 허용 목록 밖의 값, 일반 검색을 가장하는 값, 검색어 파라미터는 무시
  assert.equal(classifyReferrer("", own, "?utm_source=google"), "direct");
  assert.equal(classifyReferrer("", own, "?utm_source=newsletter"), "direct");
  assert.equal(classifyReferrer("", own, "?q=chatgpt"), "direct");
  assert.equal(classifyReferrer("", own, "?utm_medium=chatgpt"), "direct");
  // 리퍼러가 확인된 검색 서비스이면 그 출처가 우선한다
  assert.equal(
    classifyReferrer("https://www.google.com/", own, "?utm_source=chatgpt.com"),
    "google",
  );
  // 출처 미확인 외부 유입에서는 허용된 파라미터가 있을 때만 AI로 본다
  assert.equal(
    classifyReferrer(
      "https://unknown.example/",
      own,
      "?utm_source=chatgpt.com",
    ),
    "chatgpt",
  );
  assert.equal(
    classifyReferrer("https://unknown.example/", own, "?utm_source=foo"),
    "external",
  );
  // 반환값은 항상 허용 목록 안의 짧은 키다(전체 URL·검색어가 값에 섞이지 않는다)
  const allowed = new Set([
    "direct",
    "external",
    "instagram",
    "youtube",
    "x",
    "messenger",
    ...GENERAL_SEARCH_SOURCES,
    ...AI_SEARCH_SOURCES,
  ]);
  for (const [ref, search] of [
    ["https://www.google.com/search?q=secret+word", ""],
    [
      "https://chatgpt.com/c/abc123?token=zzz",
      "?utm_source=chatgpt.com&email=a@b.c",
    ],
    ["https://unknown.example/?q=secret", "?q=secret"],
    ["", "?utm_source=perplexity&q=secret"],
  ]) {
    const v = classifyReferrer(ref, own, search);
    assert.ok(allowed.has(v), v);
    assert.ok(!v.includes("secret"));
  }
});

test("FE 출처 목록과 화면 이름·분류 문구가 빠짐없이 대응한다(BE SourceCatalog와 같은 목록)", () => {
  // BE SourceCatalog.ALL(내부 화면 제외)과 같은 외부 출처 목록
  assert.deepEqual(
    [...GENERAL_SEARCH_SOURCES],
    ["google", "naver", "bing", "daum", "duckduckgo"],
  );
  assert.deepEqual(
    [...AI_SEARCH_SOURCES],
    ["chatgpt", "perplexity", "gemini", "claude", "copilot"],
  );
  assert.deepEqual(
    [...SNS_SOURCES],
    ["instagram", "youtube", "x", "messenger"],
  );
  for (const k of [
    ...GENERAL_SEARCH_SOURCES,
    ...AI_SEARCH_SOURCES,
    ...SNS_SOURCES,
    "direct",
    "external",
    "home",
    "search",
  ]) {
    assert.ok(SOURCE_LABEL[k], k);
  }
  for (const cat of CATEGORY_ORDER) assert.ok(SOURCE_CATEGORY_LABEL[cat], cat);
  assert.equal(SOURCE_CATEGORY_LABEL.AI_SEARCH, "AI 검색");
  assert.equal(SOURCE_CATEGORY_LABEL.GENERAL_SEARCH, "일반 검색");
});

test("안내 문구는 인과 단정·외부 배포 시각 단정을 하지 않는다", () => {
  const all = [...COMPARE_NOTICES, ...LAUNCH_NOTICES].join(" ");
  assert.match(all, /원인을 단정하지 않/);
  assert.match(all, /실제 배포 시각이 아닙니다/);
  assert.match(all, /복원할 수 없어 '미기록'/);
  assert.match(
    all,
    /실제 이용을 연결하거나 외부 서비스 이용 여부를 추적하지 않/,
  );
});

test("FE 출처 목록은 BE SourceCatalog와 같다(한쪽만 바꾸면 수집이 거절되므로 함께 바꿔야 한다)", async () => {
  const { readFileSync, existsSync } = await import("node:fs");
  const path = new URL(
    "../../BE/src/main/java/com/webter/domain/analytics/service/SourceCatalog.java",
    import.meta.url,
  );
  if (!existsSync(path)) return; // FE만 따로 받은 환경
  const src = readFileSync(path, "utf8");
  const arrays = [...src.matchAll(/new String\[\] \{([^}]*)\}/g)].map((m) =>
    [...m[1].matchAll(/"([a-z]+)"/g)].map((x) => x[1]),
  );
  const be = new Set(arrays.flat());
  be.add("direct");
  be.add("external");
  const fe = new Set([
    "direct",
    "external",
    "home",
    "trending",
    "popular",
    "latest",
    "category",
    "search",
    "collection",
    "profile",
    "team",
    "similar",
    "saved",
    ...GENERAL_SEARCH_SOURCES,
    ...AI_SEARCH_SOURCES,
    ...SNS_SOURCES,
  ]);
  assert.deepEqual([...be].sort(), [...fe].sort());
  const grab = (name) => arrays.find((a) => a.includes(name)) ?? [];
  assert.deepEqual(grab("google"), [...GENERAL_SEARCH_SOURCES]);
  assert.deepEqual(grab("chatgpt"), [...AI_SEARCH_SOURCES]);
  assert.deepEqual(grab("instagram"), [...SNS_SOURCES]);
});
