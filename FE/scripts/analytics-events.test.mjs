import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const {
  eventFormError,
  groupByDate,
  markLabel,
  compareReasonText,
  eventWindowLabels,
  beforeRegistration,
  EVENT_LIMIT,
} = h.load("domain/analyticsEvents.ts");
const { compareQuery, dashboardQuery } = h.load(
  "api/real/creatorAnalyticsApi.ts",
);

const ev = (id, date, kind = "CUSTOM", title = `이벤트${id}`) => ({
  key: `${kind === "CUSTOM" ? "c" : "v"}-${id}`,
  kind,
  id,
  title,
  date,
  description: null,
  editable: kind === "CUSTOM",
  version: null,
});

test("이벤트 입력 검증: 제목·날짜(미래 제외)·설명 길이", () => {
  const ok = { title: "리뉴얼", date: "2026-12-01", description: "" };
  assert.equal(eventFormError(ok, "2026-12-09"), null);
  assert.match(eventFormError({ ...ok, title: "  " }, "2026-12-09"), /제목/);
  assert.match(
    eventFormError({ ...ok, title: "가".repeat(61) }, "2026-12-09"),
    /60자/,
  );
  assert.equal(
    eventFormError({ ...ok, title: "가".repeat(60) }, "2026-12-09"),
    null,
  );
  assert.match(eventFormError({ ...ok, date: "" }, "2026-12-09"), /날짜/);
  assert.match(
    eventFormError({ ...ok, date: "2026-12-10" }, "2026-12-09"),
    /오늘/,
  );
  assert.equal(
    eventFormError({ ...ok, date: "2026-12-09" }, "2026-12-09"),
    null,
  );
  assert.match(
    eventFormError({ ...ok, date: "1999-12-31" }, "2026-12-09"),
    /2000/,
  );
  assert.match(
    eventFormError({ ...ok, description: "나".repeat(501) }, "2026-12-09"),
    /500자/,
  );
  assert.equal(EVENT_LIMIT, 100);
});

test("같은 날짜 이벤트는 하나의 표시로 묶고 범위 밖은 뺀다", () => {
  const marks = groupByDate(
    [
      ev(1, "2026-12-03"),
      ev(2, "2026-12-01", "AUTO"),
      ev(3, "2026-12-03", "AUTO"),
      ev(4, "2026-11-01"),
    ],
    "2026-11-20",
    "2026-12-09",
  );
  assert.deepEqual(
    marks.map((m) => [m.date, m.items.length, m.hasCustom]),
    [
      ["2026-12-01", 1, false],
      ["2026-12-03", 2, true],
    ],
  );
  assert.equal(markLabel(marks[1]), "이벤트1 외 1");
  assert.equal(
    markLabel({
      date: "d",
      hasCustom: true,
      items: [ev(1, "d", "CUSTOM", "아주아주긴이벤트제목입니다")],
    }),
    "아주아주긴이벤트…",
  );
});

test("비교 불가 이유는 구간별 문구로 안내하고 0건으로 채우지 않는다고 알린다", () => {
  assert.match(
    compareReasonText("BEFORE_NO_DATA"),
    /이벤트 이전 7일.*실제 데이터가 없어요/,
  );
  assert.match(compareReasonText("BEFORE_PARTIAL"), /일부가 서비스 등록 이전/);
  assert.match(compareReasonText("AFTER_NOT_COMPLETE"), /끝나지 않았어요/);
  assert.match(compareReasonText("SECOND_NOT_COMPLETE"), /두 번째 이벤트/);
  assert.match(compareReasonText("FIRST_NO_DATA"), /첫 번째 이벤트/);
  assert.match(compareReasonText("???"), /부족/);
  assert.equal(compareReasonText(null), "");
  assert.ok(
    !/때문에 증가|원인은/.test(compareReasonText("AFTER_NOT_COMPLETE")),
  );
});

test("구간 이름과 서비스 등록 이전 판단", () => {
  assert.deepEqual(eventWindowLabels({ mode: "AROUND", windowDays: 7 }), {
    base: "이벤트 이전 7일",
    current: "이벤트 이후 7일",
  });
  assert.deepEqual(eventWindowLabels({ mode: "PAIR", windowDays: 7 }), {
    base: "이벤트 A 이후 7일",
    current: "이벤트 B 이후 7일",
  });
  assert.equal(beforeRegistration("2026-01-01", "2026-02-01"), true);
  assert.equal(beforeRegistration("2026-02-01", "2026-02-01"), false);
});

test("리포트 요청은 이벤트 키를 싣고, 키가 없으면 기존 조건 그대로다", () => {
  const base = {
    scope: "services",
    serviceIds: [5],
    from: "2026-12-01",
    to: "2026-12-07",
    baseFrom: "2026-11-24",
    baseTo: "2026-11-30",
  };
  const plain = new URLSearchParams(compareQuery(base));
  assert.equal(plain.get("eventKey"), null);
  assert.equal(plain.get("baseFrom"), "2026-11-24");
  const withEvent = new URLSearchParams(
    compareQuery({ ...base, eventKey: "c-3", otherEventKey: "c-4" }),
  );
  assert.equal(withEvent.get("eventKey"), "c-3");
  assert.equal(withEvent.get("otherEventKey"), "c-4");
  assert.equal(new URLSearchParams(dashboardQuery(base)).get("eventKey"), null);
});
