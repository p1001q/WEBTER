// 탐색(랜덤 발견·유사 추천·태그 탐색·등록 추천) 규칙과 서버 요청 경로를 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

// filter.ts 는 같은 폴더의 다른 모듈을 불러오므로 테스트 하네스로 읽는다
const h = harness();
const {
  RECENT_LIMIT,
  loadRecent,
  normalizeTag,
  pickRandom,
  pushRecent,
  rankTags,
  registrationTags,
  saveRecent,
  searchTagParam,
  similarServices,
} = h.load("domain/discovery.ts");
const { applyFilter, sameCategories, SINGLE_FILTER_KEYS } =
  h.load("domain/filter.ts");

let seq = 0;
const svc = (name, cats, tags = [], extra = {}) => ({
  id: String(++seq),
  name,
  cats,
  tags,
  pub: "public",
  use: "live",
  devices: ["pc"],
  created: `2026-01-${String(seq).padStart(2, "0")}`,
  sc: [0, 0, 0, 0],
  team: null,
  type: "side",
  price: "free",
  langs: ["ko"],
  clicks: 0,
  saves: 0,
  rv: { up: 0, down: 0, none: 0 },
  ...extra,
});
const names = (list) => list.map((s) => s.name);

test("태그 비교는 앞의 #과 대소문자를 무시한다", () => {
  assert.equal(normalizeTag(" ##Puzzle "), "puzzle");
});

test("태그 상위 목록은 서로 다른 적격 서비스 수, 동률은 이름순이고 고정 태그로 채우지 않는다", () => {
  const list = [
    svc("a", ["play"], ["퍼즐", "보드"]),
    svc("b", ["play"], ["퍼즐", "가나다"]),
    svc("c", ["creative"], ["퍼즐", "음악"]),
    svc("d", ["play"], ["퍼즐", "숨김"], { pub: "hidden" }),
    svc("e", ["play"], ["퍼즐", "중지"], { use: "stop" }),
    svc("f", ["play"], ["Puzzle", "puzzle"]),
  ];
  assert.deepEqual(
    rankTags(list, []).map((t) => [t.name, t.services]),
    [
      ["퍼즐", 3],
      ["Puzzle", 1],
      ["가나다", 1],
      ["보드", 1],
      ["음악", 1],
    ],
  );
  assert.deepEqual(
    rankTags(list, ["play"]).map((t) => t.name),
    ["퍼즐", "Puzzle", "가나다", "보드"],
  );
  assert.deepEqual(
    rankTags(list, [], { minServices: 2 }).map((t) => t.name),
    ["퍼즐"],
  );
  assert.deepEqual(rankTags([], ["life"]), []);
});

test("태그 상위 목록은 최대 10개이고 여러 카테고리의 같은 서비스는 한 번만 센다", () => {
  const many = Array.from({ length: 12 }, (_, i) =>
    svc("x" + i, ["life"], ["t" + String(i).padStart(2, "0")]),
  );
  assert.equal(rankTags(many, ["life"]).length, 10);
  const both = [svc("m", ["play", "creative"], ["퍼즐"])];
  assert.equal(rankTags(both, ["play", "creative"])[0].services, 1);
});

test("정확한 태그 필터는 부분 일치를 허용하지 않고 카테고리와 AND 다", () => {
  const a = svc("a", ["play"], ["퍼즐"]);
  const b = svc("b", ["creative"], ["퍼즐"]);
  const c = svc("c", ["play"], ["퍼즐게임"]);
  const base = {
    cats: [],
    type: [],
    devices: [],
    price: [],
    owner: [],
    langs: [],
    use: ["live"],
  };
  assert.deepEqual(
    names(applyFilter([a, b, c], { ...base, tag: "#퍼즐" }, false)),
    ["a", "b"],
  );
  assert.deepEqual(
    names(
      applyFilter([a, b, c], { ...base, cats: ["play"], tag: "퍼즐" }, false),
    ),
    ["a"],
  );
  assert.deepEqual(
    names(applyFilter([a, b, c], { ...base, tag: null }, false)),
    ["a", "b", "c"],
  );
  assert.deepEqual(applyFilter([a], { ...base, tag: "없음" }, false), []);
  assert.ok(sameCategories(["a", "b"], ["b", "a"]));
  assert.ok(!sameCategories(["a"], []));
});

test("유사 추천은 공통 태그가 카테고리만 겹치는 것보다 앞이고 최대 6개다", () => {
  const cur = svc("현재", ["play", "creative"], ["퍼즐", "보드게임"]);
  const list = [
    cur,
    svc("태그2", ["life"], ["퍼즐", "보드게임"]),
    svc("태그1", ["life"], ["퍼즐"]),
    svc("카테고리대표", ["play"]),
    svc("카테고리일반", ["creative"]),
    svc("무관", ["tools"], ["계산기"]),
    svc("숨김", ["play"], ["퍼즐"], { pub: "hidden" }),
    svc("중지", ["play"], ["퍼즐"], { use: "stop" }),
  ];
  assert.deepEqual(names(similarServices(cur, list)), [
    "태그2",
    "태그1",
    "카테고리대표",
    "카테고리일반",
  ]);
  const crowd = [
    cur,
    ...Array.from({ length: 9 }, (_, i) => svc("c" + i, ["play"], ["퍼즐"])),
  ];
  assert.equal(similarServices(cur, crowd).length, 6);
  const lonely = svc("외톨이", ["life"], ["고유"]);
  assert.deepEqual(similarServices(lonely, [lonely, cur]), []);
});

test("유사 추천은 같은 단계에서 점수와 월간 인기 순이다", () => {
  const cur = svc("현재", ["play"], ["a", "b"]);
  const one = svc("하나", ["play"], ["a"]);
  const two = svc("둘", ["life"], ["a", "b"]);
  const twin = svc("쌍둥이", ["play"], ["a"], { sc: [0, 0, 5, 0] });
  assert.deepEqual(names(similarServices(cur, [cur, one, two, twin])), [
    "둘",
    "쌍둥이",
    "하나",
  ]);
});

test("랜덤 발견은 적격 후보에서만 고르고 카테고리·모바일 조건을 따른다", () => {
  const pc = svc("pc", ["play"]);
  const mob = svc("mob", ["play"], [], { devices: ["pc", "mobile"] });
  const hidden = svc("hid", ["play"], [], { pub: "hidden" });
  const stop = svc("stop", ["play"], [], { use: "stop" });
  const tool = svc("tool", ["tools"]);
  const all = [pc, mob, hidden, stop, tool];
  for (let i = 0; i < 20; i++) {
    const r = pickRandom(all, { cats: [], mobileOnly: false }, [], () =>
      Math.random(),
    );
    assert.ok(["pc", "mob", "tool"].includes(r.service.name));
  }
  assert.equal(
    pickRandom(all, { cats: ["play"], mobileOnly: true }, []).service.name,
    "mob",
  );
  const none = pickRandom(all, { cats: ["life"], mobileOnly: false }, []);
  assert.deepEqual(none, { service: null, candidates: 0, reset: false });
});

test("랜덤 발견은 모든 후보를 같은 확률로 고른다", () => {
  const list = [svc("a", ["play"], [], { clicks: 999 }), svc("b", ["play"])];
  // 난수가 균등하면 인기·반응과 무관하게 후보 인덱스만으로 정해진다
  assert.equal(
    pickRandom(list, { cats: [], mobileOnly: false }, [], () => 0.1).service
      .name,
    "a",
  );
  assert.equal(
    pickRandom(list, { cats: [], mobileOnly: false }, [], () => 0.9).service
      .name,
    "b",
  );
});

test("랜덤 발견은 최근 목록을 제외하고 소진되면 초기화하며 후보 하나는 그대로 돌려준다", () => {
  const [a, b, c] = [
    svc("a", ["play"]),
    svc("b", ["play"]),
    svc("c", ["play"]),
  ];
  const opts = { cats: [], mobileOnly: false };
  for (let i = 0; i < 10; i++) {
    const r = pickRandom([a, b, c], opts, [a.id, b.id]);
    assert.equal(r.service.id, c.id);
    assert.equal(r.reset, false);
  }
  for (let i = 0; i < 10; i++) {
    const r = pickRandom([a, b, c], opts, [c.id, a.id, b.id]);
    assert.equal(r.reset, true);
    assert.notEqual(r.service.id, c.id); // 방금 본 서비스는 바로 다시 나오지 않는다
  }
  const only = pickRandom([a], opts, [a.id]);
  assert.equal(only.service.id, a.id);
  assert.equal(only.candidates, 1);
  assert.equal(only.reset, true);
});

test("최근 발견 기록은 최대 10개이고 같은 서비스는 한 번만 둔다", () => {
  let recent = [];
  for (let i = 1; i <= 12; i++) recent = pushRecent(recent, String(i));
  assert.equal(recent.length, RECENT_LIMIT);
  assert.deepEqual(recent.slice(0, 2), ["12", "11"]);
  assert.deepEqual(pushRecent(["3", "2", "1"], "2"), ["2", "3", "1"]);
});

test("최근 발견 기록은 세션 저장소에 두며 저장소를 쓸 수 없어도 동작한다", () => {
  const mem = new Map();
  const store = {
    getItem: (k) => mem.get(k) ?? null,
    setItem: (k, v) => mem.set(k, v),
  };
  saveRecent(["1", "2"], store);
  assert.deepEqual(loadRecent(store), ["1", "2"]);
  mem.set("webter.random.recent", "not json");
  assert.deepEqual(loadRecent(store), []);
  const broken = {
    getItem: () => {
      throw new Error("blocked");
    },
    setItem: () => {
      throw new Error("blocked");
    },
  };
  assert.doesNotThrow(() => saveRecent(["7", "8"], broken));
  // 저장소를 쓸 수 없으면 메모리 기록으로 최근 선택을 유지한다
  assert.deepEqual(loadRecent(broken), ["7", "8"]);
  assert.deepEqual(loadRecent(null), ["7", "8"]);
});

test("등록 추천은 2개 서비스 이상 실제 태그를 먼저, 고정 추천으로 10개까지 보완하고 추가한 태그는 뺀다", () => {
  const real = [
    { name: "퍼즐", services: 5 },
    { name: "보드", services: 3 },
    { name: "하나뿐", services: 1 },
    { name: "추가함", services: 2 },
  ];
  const fixed = [
    "퍼즐",
    "퀴즈",
    "힐링",
    "운세",
    "랜덤",
    "멀티",
    "시뮬",
    "음악",
    "그림",
    "사진",
    "영상",
  ];
  const r = registrationTags(real, fixed, ["#추가함"]);
  assert.deepEqual(r.slice(0, 2), [
    { name: "퍼즐", services: 5 },
    { name: "보드", services: 3 },
  ]);
  // 고정 추천은 사용 사례가 있는 것처럼 보이지 않는다(services 없음), 중복·1개 서비스 태그 제외
  assert.deepEqual(r[2], { name: "퀴즈", services: null });
  assert.ok(!r.some((t) => t.name === "추가함" || t.name === "하나뿐"));
  assert.equal(r.filter((t) => normalizeTag(t.name) === "퍼즐").length, 1);
  assert.equal(r.length, 10);
  assert.deepEqual(registrationTags([], [], []), []);
});

test("검색 주소의 tag 값은 정규화하고 비었거나 30자를 넘으면 쓰지 않는다", () => {
  assert.equal(searchTagParam("#React "), "react");
  assert.equal(searchTagParam(undefined), null);
  assert.equal(searchTagParam("  # "), null);
  assert.equal(searchTagParam("a".repeat(31)), null);
  assert.equal(searchTagParam("a".repeat(30)), "a".repeat(30));
});

test("등록 추천은 추가한 태그를 뺀 뒤에도 실제 후보 10개를 채우고 고정 추천은 그 뒤다", () => {
  const real = Array.from({ length: 12 }, (_, i) => ({
    name: `T${String(i + 1).padStart(2, "0")}`,
    services: 20 - i,
  }));
  const r = registrationTags(real, ["고정"], ["T01"]);
  assert.equal(r.length, 10);
  assert.ok(r.every((t) => t.services !== null));
  assert.ok(r.some((t) => t.name === "T11"));
  assert.ok(!r.some((t) => t.name === "T01"));
  const few = registrationTags(real.slice(0, 3), ["고정"], ["T01"]);
  assert.deepEqual(
    few.map((t) => t.name),
    ["T02", "T03", "고정"],
  );
});

test("운영 상태를 고르지 않으면 전체를 보여 주고, 등록 주체·운영 상태만 하나씩 고른다", () => {
  const live = svc("운영", ["play"], [], { use: "live" });
  const stop = svc("중지", ["play"], [], { use: "stop" });
  const base = {
    cats: [],
    type: [],
    devices: [],
    price: [],
    owner: [],
    langs: [],
    use: [],
  };
  assert.equal(applyFilter([live, stop], base, false).length, 2);
  assert.equal(
    applyFilter([live, stop], { ...base, use: ["live"] }, false).length,
    1,
  );
  assert.deepEqual([...SINGLE_FILTER_KEYS].sort(), ["owner", "use"]);
});
