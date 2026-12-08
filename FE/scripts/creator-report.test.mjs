import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const report = h.load("domain/creatorReport.ts");

test("리포트는 등록 전 날짜와 실제 0건을 구별한다", () => {
  const rows = ["2026-12-01", "2026-12-02", "2026-12-03"].map((day) => ({
    day,
    views: 0,
  }));
  const points = report.dailySeries(rows, "views", "2026-12-02");
  assert.deepEqual(
    points.map((p) => p.value),
    [null, 0, 0],
  );
  assert.equal(report.sumPoints(points), 0);
  assert.equal(report.sumPoints(points.slice(0, 1)), null);
});

test("이벤트는 당일을 제외한 전후 7일을 비교하고 미완료·부분 기간을 막는다", () => {
  assert.deepEqual(report.aroundRanges("2026-12-01"), {
    before: { from: "2026-11-24", to: "2026-11-30" },
    after: { from: "2026-12-02", to: "2026-12-08" },
  });
  assert.equal(
    report.aroundReason("2026-12-01", "2026-11-01", "2026-12-08"),
    "AFTER_NOT_COMPLETE",
  );
  assert.equal(
    report.aroundReason("2026-12-01", "2026-11-27", "2026-12-09"),
    "BEFORE_PARTIAL",
  );
  assert.equal(
    report.aroundReason("2026-12-01", "2026-11-01", "2026-12-09"),
    null,
  );
});

test("이동률은 미집계와 0%를 구별하고 변화는 퍼센트포인트로 표시한다", () => {
  assert.equal(
    report.rateText({ numerator: 0, denominator: 10, rate: 0 }),
    "0.0%",
  );
  assert.equal(
    report.rateText({ numerator: null, denominator: null, rate: null }),
    "집계 없음",
  );
  assert.equal(report.rateChange({ rate: 0.1 }, { rate: 0.15 }), "+5%p");
  assert.equal(report.countChange(0, 4), "-");
});
