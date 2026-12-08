import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { mergeLatestPage, unionNotifications } = h.load(
  "lib/notificationMerge.ts",
);

const n = (id, at, read = false) => ({
  id: String(id),
  kind: "review",
  sid: "1",
  date: at.slice(0, 10),
  createdAt: at,
  read,
});
const ids = (list) => list.map((x) => x.id);

test("주기 새로고침은 이어 받아 둔 오래된 알림을 지우지 않는다", () => {
  const prev = [n(9, "2026-12-09"), n(8, "2026-12-08"), n(3, "2026-12-03")];
  const head = [n(10, "2026-12-10"), n(9, "2026-12-09"), n(8, "2026-12-08")];
  assert.deepEqual(ids(mergeLatestPage(prev, head, true)), [
    "10",
    "9",
    "8",
    "3",
  ]);
});

test("최신 페이지가 끝이면 서버 목록으로 그대로 바꾼다(삭제된 알림 반영)", () => {
  const prev = [n(9, "2026-12-09"), n(8, "2026-12-08")];
  const head = [n(9, "2026-12-09")];
  assert.deepEqual(ids(mergeLatestPage(prev, head, false)), ["9"]);
});

test("새로 받은 읽음 상태가 이전 값보다 우선한다", () => {
  const prev = [n(9, "2026-12-09", false), n(3, "2026-12-03")];
  const head = [n(9, "2026-12-09", true)];
  const merged = mergeLatestPage(prev, head, true);
  assert.equal(merged.find((x) => x.id === "9").read, true);
});

test("이어 받은 알림은 중복 없이 최신순으로 합친다", () => {
  const prev = [n(9, "2026-12-09"), n(5, "2026-12-05")];
  const next = [
    n(7, "2026-12-07"),
    n(5, "2026-12-05", true),
    n(2, "2026-12-02"),
  ];
  const merged = unionNotifications(prev, next);
  assert.deepEqual(ids(merged), ["9", "7", "5", "2"]);
  assert.equal(merged.find((x) => x.id === "5").read, true);
});
