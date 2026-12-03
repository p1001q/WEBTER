import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const {
  kstToday,
  shiftDate,
  presetRange,
  previousRange,
  rangeError,
  figureText,
  rateText,
  rateBasis,
  changeText,
  pathShares,
  METRIC_HELP,
  BASIC_NOTICES,
  STATUS_LABEL,
  campaignFigureText,
  campaignRateText,
  dayValueText,
  PROFILE_NOTICES,
} = h.load("domain/creatorAnalytics.ts");
const { dashboardQuery } = h.load("api/real/creatorAnalyticsApi.ts");

const fig = (status, value, reason = null) => ({ status, value, reason });

test("기간은 KST 날짜 기준이고 기본 30일은 오늘을 포함한다", () => {
  // 2026-12-03 16:00 UTC = 2026-12-04 01:00 KST
  const now = Date.parse("2026-12-03T16:00:00Z");
  assert.equal(kstToday(now), "2026-12-04");
  assert.deepEqual(presetRange(30, now), {
    from: "2026-11-05",
    to: "2026-12-04",
  });
  assert.deepEqual(presetRange(7, now), {
    from: "2026-11-28",
    to: "2026-12-04",
  });
  assert.equal(shiftDate("2026-03-01", -1), "2026-02-28");
});

test("직전 비교 기간은 같은 길이로 바로 앞에 붙는다", () => {
  assert.deepEqual(previousRange("2026-11-05", "2026-12-04"), {
    from: "2026-10-06",
    to: "2026-11-04",
  });
  assert.deepEqual(previousRange("2026-12-04", "2026-12-04"), {
    from: "2026-12-03",
    to: "2026-12-03",
  });
});

test("사용자 지정 기간 검증", () => {
  const now = Date.parse("2026-12-03T03:00:00Z");
  assert.equal(rangeError("2026-11-01", "2026-12-03", now), null);
  assert.match(rangeError("", "2026-12-03", now), /입력/);
  assert.match(rangeError("2026-12-03", "2026-12-01", now), /앞설/);
  assert.match(rangeError("2026-11-01", "2026-12-04", now), /오늘/);
  assert.match(rangeError("2025-01-01", "2026-12-03", now), /최대/);
  assert.match(rangeError("2026-02-30", "2026-03-01", now), /입력/);
});

test("값 없음(미수집·집계 중·계산 불가)은 0으로 보이지 않고 실제 0은 0으로 보인다", () => {
  assert.equal(figureText(fig("READY", 0)), "0");
  assert.equal(figureText(fig("READY", 1234)), "1,234");
  assert.equal(figureText(fig("NOT_COLLECTED", null)), "미수집");
  assert.equal(figureText(fig("AGGREGATING", null)), "집계 중");
  assert.equal(
    figureText(fig("UNAVAILABLE", null, "RAW_EXPIRED_NOT_FIXED_PERIOD")),
    "계산 불가",
  );
  assert.equal(figureText(null), "미수집");
  assert.equal(
    rateText({ status: "READY", numerator: 1, denominator: 3, rate: 1 / 3 }),
    "33.3%",
  );
  assert.equal(
    rateText({ status: "READY", numerator: 0, denominator: 0, rate: null }),
    "해당 없음",
  );
  assert.equal(
    rateText({
      status: "NOT_COLLECTED",
      numerator: null,
      denominator: null,
      rate: null,
    }),
    "미수집",
  );
  assert.equal(
    rateBasis({ status: "READY", numerator: 1, denominator: 3, rate: 1 / 3 }),
    "1 / 3",
  );
  assert.equal(
    rateBasis({
      status: "NOT_COLLECTED",
      numerator: null,
      denominator: null,
      rate: null,
    }),
    "",
  );
});

test("변화율은 기준값이 0이거나 값이 없으면 계산하지 않는다", () => {
  assert.equal(changeText(15, 10), "+50%");
  assert.equal(changeText(5, 10), "-50%");
  assert.equal(changeText(0, 10), "-100%");
  assert.equal(changeText(5, 0), "-");
  assert.equal(changeText(null, 10), "-");
  assert.equal(changeText(5, null), "-");
});

test("이용 경로 비중은 네 경로 합이 분모이고 값이 없으면 계산하지 않는다", () => {
  const ok = pathShares({
    CARD_DIRECT: fig("READY", 1),
    VIA_DETAIL: fig("READY", 2),
    OTHER: fig("READY", 1),
    UNKNOWN: fig("READY", 0),
  });
  assert.deepEqual(
    ok.map((s) => [s.key, s.count, s.share]),
    [
      ["CARD_DIRECT", 1, 0.25],
      ["VIA_DETAIL", 2, 0.5],
      ["OTHER", 1, 0.25],
      ["UNKNOWN", 0, 0],
    ],
  );
  const zero = pathShares({
    CARD_DIRECT: fig("READY", 0),
    VIA_DETAIL: fig("READY", 0),
    OTHER: fig("READY", 0),
    UNKNOWN: fig("READY", 0),
  });
  assert.ok(zero.every((s) => s.share === 0));
  assert.equal(
    pathShares({
      CARD_DIRECT: fig("NOT_COLLECTED", null),
      VIA_DETAIL: fig("NOT_COLLECTED", null),
    }),
    null,
  );
  assert.equal(pathShares(undefined), null);
});

test("요청 주소: 서비스 범위는 선택 서비스만, 컬렉션 범위는 컬렉션 ID만 보낸다", () => {
  assert.equal(
    dashboardQuery({ scope: "services", from: "2026-11-01", to: "2026-11-30" }),
    "scope=services&from=2026-11-01&to=2026-11-30",
  );
  assert.equal(
    dashboardQuery({
      scope: "services",
      serviceIds: [3, 5],
      from: "2026-11-01",
      to: "2026-11-30",
    }),
    "scope=services&from=2026-11-01&to=2026-11-30&serviceIds=3%2C5",
  );
  assert.equal(
    dashboardQuery({
      scope: "collection",
      collectionId: 9,
      serviceIds: [1],
      from: "a",
      to: "b",
    }),
    "scope=collection&from=a&to=b&collectionId=9",
  );
});

test("도움말은 분자·분모·원천을 모두 갖고, 이용하기 클릭이 접속·가입 성공이 아님을 밝힌다", () => {
  assert.ok(METRIC_HELP.length >= 10);
  for (const m of METRIC_HELP) {
    assert.ok(m.name && m.numerator && m.denominator && m.source, m.name);
  }
  assert.ok(METRIC_HELP.some((m) => /접속하거나 가입에 성공/.test(m.source)));
  assert.ok(BASIC_NOTICES.some((n) => /접속하거나 가입에 성공/.test(n)));
  assert.ok(BASIC_NOTICES.some((n) => /0건이 아닙니다/.test(n)));
  assert.equal(STATUS_LABEL.NOT_COLLECTED, "미수집");
  assert.equal(STATUS_LABEL.AGGREGATING, "집계 중");
});

test("캠페인 성과는 0건·미수집·계산 불가·해당 없음(컬렉션)을 서로 다르게 보인다", () => {
  assert.equal(campaignFigureText(fig("READY", 0)), "0");
  assert.equal(campaignFigureText(fig("READY", 1234)), "1,234");
  assert.equal(campaignFigureText(fig("NOT_COLLECTED", null)), "미수집");
  assert.equal(campaignFigureText(fig("AGGREGATING", null)), "집계 중");
  assert.equal(campaignFigureText(fig("UNAVAILABLE", null)), "계산 불가");
  assert.equal(campaignFigureText(fig("NOT_APPLICABLE", null)), "해당 없음");
  assert.equal(campaignFigureText(null), "미수집");
  const rate = (status, n, d, r) => ({
    status,
    numerator: n,
    denominator: d,
    rate: r,
  });
  assert.equal(campaignRateText(rate("READY", 1, 4, 0.25)), "25.0%");
  assert.equal(campaignRateText(rate("READY", 0, 5, 0)), "0.0%");
  assert.equal(campaignRateText(rate("READY", 0, 0, null)), "해당 없음");
  assert.equal(
    campaignRateText(rate("UNAVAILABLE", null, null, null)),
    "계산 불가",
  );
  assert.equal(
    campaignRateText(rate("NOT_APPLICABLE", null, null, null)),
    "해당 없음",
  );
  assert.equal(
    campaignRateText(rate("NOT_COLLECTED", null, null, null)),
    "미수집",
  );
});

test("프로필 분석 요청은 scope만 보내고 서비스·컬렉션 조건을 섞지 않는다", () => {
  const q = new URLSearchParams(
    dashboardQuery({
      scope: "profile",
      serviceIds: [1, 2],
      collectionId: 3,
      from: "2026-11-01",
      to: "2026-11-30",
    }),
  );
  assert.equal(q.get("scope"), "profile");
  assert.equal(q.get("serviceIds"), null);
  assert.equal(q.get("collectionId"), null);
  assert.equal(q.get("from"), "2026-11-01");
});

test("프로필 일별 값은 미수집·집계 중을 0과 구분한다", () => {
  assert.equal(dayValueText(null, "NOT_COLLECTED"), "미수집");
  assert.equal(dayValueText(null, "AGGREGATING"), "집계 중");
  assert.equal(dayValueText(0, "READY"), "0");
  assert.equal(dayValueText(1234, "READY"), "1,234");
  assert.ok(PROFILE_NOTICES.some((n) => n.includes("팀 프로필")));
  assert.equal(
    figureText({ status: "NOT_COLLECTED", value: null, reason: null }),
    "미수집",
  );
});
