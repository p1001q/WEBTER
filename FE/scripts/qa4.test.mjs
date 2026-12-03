import assert from "node:assert/strict";
import test from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

test("선택 표시자 클릭: 같은 버튼 연속 클릭은 오른쪽 칸으로 순환하고 다른 버튼은 바로 이동한다", (t) => {
  const h = harness({});
  t.after(() => h.dispose());
  const { resolveClick } = h.load("components/ui/useIndicatorControl.ts");
  const values = [1, 2, 3, 4];
  // 1에서 시작해 3을 네 번 누르면 3 → 4 → 1 → 2
  let value = 1;
  let last = null;
  const picked = [];
  const wraps = [];
  for (let i = 0; i < 4; i++) {
    const r = resolveClick(values, value, last, 3, true);
    picked.push(r.next);
    wraps.push(r.wrapped);
    value = r.next;
    last = 3;
  }
  assert.deepEqual(picked, [3, 4, 1, 2]);
  // 끝에서 처음으로 넘어갈 때만 순환 모션을 쓴다
  assert.deepEqual(wraps, [false, false, true, false]);
  // 3을 누른 다음 2를 누르면 3 → 2
  const first = resolveClick(values, 1, null, 3, true);
  const second = resolveClick(values, first.next, 3, 2, true);
  assert.deepEqual([first.next, second.next], [3, 2]);
  // 선택지가 2개이거나 순환을 끈 컨트롤은 같은 버튼을 다시 눌러도 이동하지 않는다
  assert.equal(resolveClick([1, 2], 1, 1, 1, true).next, 1);
  assert.equal(resolveClick(values, 3, 3, 3, false).next, 3);
});

test("개발 회고 작성 서비스: 개인 소유 서비스와 내가 소유자·관리자인 팀의 서비스만", (t) => {
  const h = harness({});
  t.after(() => h.dispose());
  const { reflectionServices } = h.load("domain/maker.ts");
  const services = [
    { id: "1", owner: "me", team: null },
    { id: "2", owner: "other", team: null },
    { id: "3", owner: "", team: { id: "t1" } },
    { id: "4", owner: "", team: { id: "t2" } },
    { id: "5", owner: "", team: { id: "t3" } },
  ];
  const teams = [
    { id: "t1", role: "ADMIN" },
    { id: "t2", role: "MEMBER" },
    { id: "t3", role: "OWNER" },
  ];
  assert.deepEqual(
    reflectionServices(services, "me", teams).map((s) => s.id),
    ["1", "3", "5"],
  );
});

test("로컬 임시저장: 저장·복원·삭제와 저장소 오류 처리", (t) => {
  const store = new Map();
  let broken = false;
  globalThis.localStorage = {
    getItem: (k) => (store.has(k) ? store.get(k) : null),
    setItem: (k, v) => {
      if (broken) throw new Error("quota");
      store.set(k, v);
    },
    removeItem: (k) => store.delete(k),
  };
  const h = harness({});
  t.after(() => {
    h.dispose();
    delete globalThis.localStorage;
  });
  const { readDraft, writeDraft, clearDraft } = h.load("lib/localDraft.ts");
  assert.equal(readDraft("k"), null);
  const at = writeDraft("k", { title: "초안" });
  assert.equal(typeof at, "string");
  assert.deepEqual(readDraft("k").data, { title: "초안" });
  clearDraft("k");
  assert.equal(readDraft("k"), null);
  // 저장소를 쓸 수 없으면 저장 실패(null)를 알려 화면이 표시할 수 있다
  broken = true;
  assert.equal(writeDraft("k", { title: "x" }), null);
  store.set("bad", "not json");
  assert.equal(readDraft("bad"), null);
});
