import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness({});
const A = h.load("lib/nubi/anger.ts");
const { isApology } = h.load("lib/nubi/apology.ts");
const P = h.load("lib/nubi/physics.ts");
const E = h.load("lib/nubi/emergence.ts");
const { createNubiStore, MAX_INPUT } = h.load("lib/nubi/store.ts");

// ---- 연타·화남 ----
function clicks(n, gap, start = 1000) {
  let s = A.createAnger();
  let t = start;
  for (let i = 0; i < n; i++) {
    s = A.clickAnger(s, t);
    t += gap;
  }
  return { s, t: t - gap };
}

test("9회까지는 붉어지지 않고 10회부터 점차 붉어져 30회에 화난다", () => {
  assert.equal(A.heatOf(clicks(9, 200).s), 0);
  const h10 = A.heatOf(clicks(10, 200).s);
  const h20 = A.heatOf(clicks(20, 200).s);
  const h29 = A.heatOf(clicks(29, 200).s);
  assert.ok(h10 > 0 && h10 < h20 && h20 < h29 && h29 < 1);
  const angry = clicks(30, 200).s;
  assert.equal(A.isAngry(angry), true);
  assert.equal(A.heatOf(angry), 1);
});

test("클릭 간격이 3초 미만이면 누적하고 3초 이상 끊기면 새로 센다", () => {
  let s = A.createAnger();
  s = A.clickAnger(s, 0);
  s = A.clickAnger(s, 2999);
  assert.equal(s.count, 2);
  s = A.clickAnger(s, 2999 + 3000);
  assert.equal(s.count, 1);
});

test("30회 전 마지막 클릭 3초 뒤 카운트와 붉은 기가 초기화된다", () => {
  const { s, t } = clicks(15, 200);
  assert.ok(A.heatOf(s) > 0);
  assert.equal(A.tickAnger(s, t + 2999).state, s);
  const r = A.tickAnger(s, t + 3000);
  assert.equal(r.state.count, 0);
  assert.equal(A.heatOf(r.state), 0);
  assert.equal(r.calmed, undefined);
});

test("화난 상태는 3분 뒤 풀리고 추가 연타로 연장되지 않는다", () => {
  const { s, t } = clicks(30, 100);
  const until = s.angryUntil;
  assert.equal(until, t + A.ANGRY_MS);
  let s2 = s;
  for (let i = 1; i <= 50; i++) s2 = A.clickAnger(s2, t + i * 1000);
  assert.equal(s2.angryUntil, until);
  assert.equal(A.tickAnger(s2, until - 1).state.angryUntil, until);
  const r = A.tickAnger(s2, until);
  assert.equal(r.calmed, "timeout");
  assert.equal(A.isAngry(r.state), false);
});

test("사과하면 바로 풀린다", () => {
  assert.equal(A.isAngry(A.apologize()), false);
});

// ---- 사과 판별·장난 ----
test("사과와 비슷한 표현을 폭넓게 인정한다", () => {
  for (const t of [
    "미안해",
    "미안합니다",
    "죄송해요",
    "죄송합니다 누비님",
    "잘못했어",
    "내가 잘못했어요",
    "용서해줘",
    "sorry",
    "쏘리~",
    "ㅈㅅ",
    "ㅁㅇ",
    "화 풀어줘",
    "사과드립니다",
    "사과할게",
    "미안 ㅠㅠ",
    "내가 너무했다",
  ])
    assert.equal(isApology(t), true, t);
});

test("사과가 아닌 말과 부정하는 말은 사과로 보지 않는다", () => {
  for (const t of [
    "등록은 어떻게 해?",
    "사과 파이 레시피",
    "안녕",
    "미안하지 않아",
    "안 미안해",
    "사과 안 할래",
    "",
  ])
    assert.equal(isApology(t), false, t);
});

test("장난은 화난 상태의 비사과 질문에만 40% 확률로, 사과가 먼저다", () => {
  assert.equal(A.JOKE_RATE, 0.4);
  assert.equal(
    A.decideJoke(true, false, () => 0.39),
    true,
  );
  assert.equal(
    A.decideJoke(true, false, () => 0.4),
    false,
  );
  assert.equal(
    A.decideJoke(true, true, () => 0),
    false,
  );
  assert.equal(
    A.decideJoke(false, false, () => 0),
    false,
  );
});

// ---- 물리 ----
const box = { width: 1000, height: 700 };
test("로고에서 나오는 첫 프레임의 몸 위치·크기가 로고 몸과 일치한다", () => {
  const from = { x: 80, y: 50, width: 40, height: 40 };
  for (const size of [64, 104]) {
    const f = E.emergenceFrame(from, { x: 800, y: 500 }, size, 0);
    const unit = size / 650;
    assert.ok(Math.abs(f.pos.x + 280 * unit * f.scale - 100) < 0.001);
    assert.ok(Math.abs(f.pos.y + (size / 2) * f.scale - 70) < 0.001);
    assert.ok(Math.abs(510 * unit * f.scale - from.width) < 0.001);
  }
});

test("로고 자리에서 먼저 커지고 나서 기억한 위치로 연속해서 이동한다", () => {
  const from = { x: 80, y: 50, width: 40, height: 40 };
  const to = { x: 1400, y: 700 };
  const first = E.emergenceFrame(from, to, 104, 0);
  const growing = E.emergenceFrame(from, to, 104, 350);
  assert.ok(growing.scale > first.scale);
  assert.ok(
    Math.abs(growing.pos.x + (280 / 650) * 104 * growing.scale - 100) < 0.001,
  );
  assert.ok(growing.pos.y < 100, "커지는 동안 로고 근처에 머문다");
  let prev = first.pos;
  for (let elapsed = 16; elapsed <= 2400; elapsed += 16) {
    const f = E.emergenceFrame(from, to, 104, elapsed);
    assert.ok(
      Math.hypot(f.pos.x - prev.x, f.pos.y - prev.y) < 40,
      "프레임 사이 순간이동 없음",
    );
    prev = f.pos;
  }
  const end = E.emergenceFrame(from, to, 104, 2500);
  assert.equal(end.done, true);
  assert.equal(end.scale, 1);
  assert.ok(Math.hypot(end.pos.x - to.x, end.pos.y - to.y) < 0.001);
  assert.deepEqual(E.emergenceFrame(from, to, 104, Infinity), end);
});

test("놓는 속도는 최근 구간으로 추정하고 느리면 관성이 없다", () => {
  const fast = [
    { x: 0, y: 0, t: 0 },
    { x: 60, y: 0, t: 40 },
    { x: 120, y: 0, t: 80 },
  ];
  const v = P.releaseVelocity(fast, 80);
  assert.ok(Math.abs(v.x - 1500) < 1 && v.y === 0);
  const slow = [
    { x: 0, y: 0, t: 0 },
    { x: 2, y: 0, t: 80 },
  ];
  assert.deepEqual(P.releaseVelocity(slow, 80), { x: 0, y: 0 });
  assert.deepEqual(P.releaseVelocity([fast[0]], 0), { x: 0, y: 0 });
  const huge = [
    { x: 0, y: 0, t: 0 },
    { x: 900, y: 0, t: 30 },
  ];
  assert.ok(
    Math.hypot(...Object.values(P.releaseVelocity(huge, 30))) <=
      P.MAX_SPEED + 1,
  );
});

test("관성은 감속해 멈추고 화면 밖으로 나가면 안쪽으로 돌아온다", () => {
  const b = P.bounds(box, 96);
  let body = { pos: { x: 400, y: 300 }, vel: { x: 2400, y: 0 } };
  let maxX = 0;
  let rest = false;
  for (let i = 0; i < 600 && !rest; i++) {
    const r = P.stepInertia(body, 1 / 60, b);
    body = r.body;
    rest = r.rest;
    maxX = Math.max(maxX, body.pos.x);
  }
  assert.equal(rest, true);
  assert.ok(maxX > b.maxX, "가장자리를 넘어 나갔다가");
  assert.ok(
    body.pos.x <= b.maxX + 0.01 && body.pos.x >= b.minX,
    "안쪽에 자리 잡는다",
  );
});

test("오래 잡고 있다 짧게 던져도 마지막 움직임의 속도를 유지한다", () => {
  const samples = [
    { x: 0, y: 0, t: 0 },
    { x: 40, y: 0, t: 2000 },
    { x: 80, y: 0, t: 2020 },
    { x: 120, y: 0, t: 2040 },
  ];
  assert.deepEqual(P.releaseVelocity(samples, 2040), { x: 2000, y: 0 });
  const reverse = samples.map((s) => ({ ...s, x: -s.x, y: s.x / 2 }));
  assert.deepEqual(P.releaseVelocity(reverse, 2040), { x: -2000, y: 1000 });
});

test("멈춘 뒤 놓으면 과거 속도를 버리고 그 자리에 머문다", () => {
  const samples = [
    { x: 0, y: 0, t: 0 },
    { x: 80, y: 0, t: 40 },
    { x: 160, y: 0, t: 80 },
  ];
  assert.equal(P.releaseVelocity(samples, 80).x, 2000);
  assert.ok(P.releaseVelocity(samples, 110).x < 2000);
  assert.deepEqual(P.releaseVelocity(samples, 160), { x: 0, y: 0 });
  const start = {
    pos: { x: 300, y: 300 },
    vel: P.releaseVelocity(samples, 200),
  };
  const stopped = P.stepInertia(start, 1 / 60, P.bounds(box, 104));
  assert.deepEqual(stopped.body.pos, start.pos);
  assert.equal(stopped.rest, true);
});

test("속도에 비례해 미끄러지고 화면·마우스 주사율에 영향받지 않는다", () => {
  const b = P.bounds({ width: 10000, height: 10000 }, 104);
  const travel = (speed, hz) => {
    let body = { pos: { x: 300, y: 300 }, vel: { x: speed, y: 0 } };
    for (let i = 0; i < hz; i++) body = P.stepInertia(body, 1 / hz, b).body;
    return body.pos.x - 300;
  };
  const slow = travel(400, 60),
    fast = travel(1600, 60);
  assert.ok(slow > 200, "가볍게 놓아도 미끄러진다");
  assert.ok(Math.abs(fast / slow - 4) < 0.01);
  assert.ok(Math.abs(travel(1600, 30) - travel(1600, 144)) < 1);
  const samples = (hz) =>
    Array.from({ length: hz / 10 + 1 }, (_, i) => ({
      x: (i * 2000) / hz,
      y: 0,
      t: (i * 1000) / hz,
    }));
  assert.ok(
    Math.abs(
      P.releaseVelocity(samples(1000), 100).x -
        P.releaseVelocity(samples(100), 100).x,
    ) < 1,
  );
});

test("세게 던지면 네 가장자리 밖으로 몸 전체가 나갔다가 안으로 복귀한다", () => {
  const size = 104,
    b = P.bounds(box, size, 16);
  for (const [axis, direction] of [
    ["x", -1],
    ["x", 1],
    ["y", -1],
    ["y", 1],
  ]) {
    let body = { pos: { x: 450, y: 300 }, vel: { x: 0, y: 0 } };
    body.pos[axis] =
      direction < 0
        ? b[axis === "x" ? "minX" : "minY"]
        : b[axis === "x" ? "maxX" : "maxY"];
    body.vel[axis] = direction * P.MAX_SPEED;
    const edge = direction < 0 ? -size : box[axis === "x" ? "width" : "height"];
    let outside = false,
      rest = false;
    for (let i = 0; i < 1200 && !rest; i++) {
      const r = P.stepInertia(body, 1 / 120, b);
      body = r.body;
      rest = r.rest;
      outside ||= direction < 0 ? body.pos[axis] < edge : body.pos[axis] > edge;
      assert.ok(Number.isFinite(body.pos[axis]));
    }
    assert.ok(outside, `${axis} ${direction}: 몸 전체가 화면 밖을 통과한다`);
    assert.equal(rest, true);
    assert.deepEqual(body.pos, P.clampTo(body.pos, b));
  }
});

test("대화를 시작하면 급정지 없이 짧게 감속한다", () => {
  const b = P.bounds(box, 96);
  const start = { pos: { x: 300, y: 300 }, vel: { x: 1000, y: 0 } };
  const one = P.stepInertia(start, 1 / 60, b, P.SETTLE).body;
  assert.ok(one.vel.x > 0 && one.vel.x < 1000);
  let body = start;
  let frames = 0;
  for (let r = { rest: false }; !r.rest && frames < 600; frames++) {
    r = P.stepInertia(body, 1 / 60, b, P.SETTLE);
    body = r.body;
  }
  const free = (() => {
    let bd = start;
    let n = 0;
    for (let r = { rest: false }; !r.rest && n < 900; n++) {
      r = P.stepInertia(bd, 1 / 60, b, P.FREE);
      bd = r.body;
    }
    return n;
  })();
  assert.ok(frames < free);
});

test("말랑한 몸은 가속에 늘어나고 멈추면 출렁이다 가라앉는다", () => {
  let j = P.createJelly();
  for (let i = 0; i < 6; i++) j = P.stepJelly(j, { x: 6000, y: 0 }, 1 / 60);
  assert.ok(Math.abs(j.jx) > 0.02, "가속에 반응");
  const s = P.jellyScale(j);
  assert.ok(s.sx > 1 && s.sy < 1);
  let signChanges = 0;
  let prev = Math.sign(j.jx);
  for (let i = 0; i < 400; i++) {
    j = P.stepJelly(j, { x: 0, y: 0 }, 1 / 60);
    const sg = Math.sign(j.jx);
    if (sg && prev && sg !== prev) signChanges++;
    if (sg) prev = sg;
  }
  assert.ok(signChanges >= 1, "출렁임");
  assert.ok(P.jellyEnergy(j) < 0.01, "가라앉음");
});

test("대화 패널은 누비 오른쪽에 두고 자리가 없으면 왼쪽, 키보드로 줄어든 화면 안에 둔다", () => {
  const right = P.placePanel({ x: 100, y: 300 }, 96, box);
  assert.equal(right.side, "right");
  assert.equal(right.left, 100 + 96 + 10);
  const left = P.placePanel({ x: 880, y: 560 }, 96, box);
  assert.equal(left.side, "left");
  assert.ok(left.left + left.width <= 880 - 10 + 0.01);
  const phone = P.placePanel({ x: 300, y: 380 }, 56, {
    width: 375,
    height: 420,
  });
  assert.ok(phone.left >= 10 && phone.left + phone.width <= 375 - 10 + 0.01);
  assert.ok(phone.bottom >= 10);
  assert.ok(phone.bubbleMax >= 96);
});

// ---- 대화 저장소 ----
function memory() {
  const m = new Map();
  return {
    getItem: (k) => m.get(k) ?? null,
    setItem: (k, v) => m.set(k, v),
    removeItem: (k) => m.delete(k),
    raw: m,
  };
}
function setup({ random = () => 0.9, api = {}, storage = memory() } = {}) {
  let t = 1_000_000;
  const timers = [];
  const calls = [];
  const deps = {
    storage,
    now: () => t,
    random,
    setTimer: (fn, ms) => timers.push({ fn, at: t + ms }) - 1,
    clearTimer: (id) => {
      if (timers[id]) timers[id].dead = true;
    },
    explain: (e) => ({
      text: e?.message ?? "오류",
      retryable: e?.retryable !== false,
    }),
    api: {
      status: async () => ({ available: true, remaining: 20 }),
      chat: async (r) => {
        calls.push(r);
        return { reply: "답변", remaining: 19 };
      },
      ...api,
    },
  };
  const store = createNubiStore(deps);
  return {
    store,
    calls,
    storage,
    advance(ms) {
      t += ms;
      for (const x of timers.filter((x) => !x.dead && x.at <= t)) {
        x.dead = true;
        x.fn();
      }
    },
    deps,
  };
}
const flush = () => new Promise((r) => setImmediate(r));

test("응답 대기 중에는 다시 보낼 수 없고 성공하면 이전 대화에 쌓인다", async () => {
  let release;
  const wait = new Promise((r) => (release = r));
  const x = setup({
    api: { chat: async () => (await wait, { reply: "ok", remaining: 3 }) },
  });
  x.store.bind("u1");
  await flush();
  assert.equal(x.store.send("안녕하세요"), true);
  assert.equal(x.store.getState().pending, true);
  assert.equal(x.store.send("또 보내기"), false);
  release();
  await flush();
  const s = x.store.getState();
  assert.equal(s.pending, false);
  assert.deepEqual(
    s.messages.map((m) => m.role + ":" + m.text),
    ["user:안녕하세요", "nubi:ok"],
  );
  assert.equal(s.remaining, 3);
});

test("빈 입력·너무 긴 입력은 보내지 않는다", () => {
  const x = setup();
  x.store.bind("u1");
  assert.equal(x.store.send("   "), false);
  assert.equal(x.store.send("가".repeat(MAX_INPUT + 1)), false);
  assert.equal(x.calls.length, 0);
});

test("실패하면 오류 안내와 재시도가 나오고 자동 재요청하지 않는다", async () => {
  let fail = true;
  const x = setup({
    api: {
      chat: async (r) => {
        x.calls.push(r);
        if (fail) throw new Error("끊김");
        return { reply: "다시 답", remaining: 18 };
      },
    },
  });
  x.store.bind("u1");
  x.store.send("질문");
  await flush();
  const last = () => x.store.getState().messages.at(-1);
  assert.equal(last().error, true);
  assert.equal(x.calls.length, 1);
  x.advance(60_000);
  await flush();
  assert.equal(x.calls.length, 1, "자동 재요청 없음");
  fail = false;
  assert.equal(x.store.retry(), true);
  await flush();
  assert.equal(x.calls.length, 2);
  assert.deepEqual(
    x.store.getState().messages.map((m) => m.text),
    ["질문", "다시 답"],
  );
});

test("같은 탭에서 새로고침해도 대화·숨김·위치가 유지되고 로그아웃·다른 회원이면 비워진다", async () => {
  const storage = memory();
  const a = setup({ storage });
  a.store.bind("u1");
  a.store.send("질문");
  await flush();
  a.store.setPos({ nx: 0.2, ny: 0.4 });
  a.store.hide();
  const b = setup({ storage });
  b.store.bind("u1");
  const s = b.store.getState();
  assert.equal(s.hidden, true);
  assert.deepEqual(s.pos, { nx: 0.2, ny: 0.4 });
  assert.deepEqual(
    s.messages.map((m) => m.text),
    ["질문", "답변"],
  );
  const c = setup({ storage });
  c.store.bind("u2");
  assert.equal(c.store.getState().messages.length, 0);
  assert.equal(c.store.getState().hidden, false);
  b.store.bind(null);
  assert.equal(storage.getItem("webter:nubi:v1"), null);
});

test("답을 받기 전에 새로고침하면 안내만 남기고 자동으로 다시 요청하지 않는다", async () => {
  const storage = memory();
  const a = setup({ storage, api: { chat: () => new Promise(() => {}) } });
  a.store.bind("u1");
  a.store.send("질문");
  const b = setup({ storage });
  b.store.bind("u1");
  await flush();
  assert.equal(b.calls.length, 0);
  const m = b.store.getState().messages;
  assert.equal(m.at(-1).error, true);
  assert.equal(m.at(-1).retryable, true);
});

test("누비를 숨겨도 이미 보낸 요청은 계속 처리하고 답이 이전 대화에 들어온다", async () => {
  let release;
  const wait = new Promise((r) => (release = r));
  const x = setup({
    api: { chat: async () => (await wait, { reply: "늦은 답", remaining: 5 }) },
  });
  x.store.bind("u1");
  x.store.send("질문");
  x.store.hide();
  assert.equal(x.store.send("다시"), false, "닫았다 열어도 중복 전송 없음");
  release();
  await flush();
  assert.equal(x.store.getState().messages.at(-1).text, "늦은 답");
});

test("30회 연타로 화나면 장난은 AI 호출·차감 없이 로컬에서 정해진다", async () => {
  const x = setup({ random: () => 0.1 });
  x.store.bind("u1");
  await flush();
  for (let i = 0; i < 30; i++) x.store.click();
  assert.equal(A.isAngry(x.store.getState().anger), true);
  x.store.send("정책이 뭐야?");
  x.advance(1000);
  assert.equal(x.calls.length, 0);
  assert.equal(x.store.getState().messages.at(-1).text, "몰라.");
  // 연속 사용 허용
  x.store.send("또 물어볼게");
  x.advance(1000);
  assert.equal(x.calls.length, 0);
  assert.equal(x.store.getState().messages.at(-1).text, "몰라.");
  assert.equal(x.store.getState().remaining, 20, "횟수 변화 없음");
});

test("화난 상태에서 장난이 아닌 질문은 화난 말투 신호와 함께 AI 로 간다", async () => {
  const x = setup({ random: () => 0.9 });
  x.store.bind("u1");
  for (let i = 0; i < 30; i++) x.store.click();
  x.store.send("등록은 어떻게 해?");
  await flush();
  assert.equal(x.calls.length, 1);
  assert.equal(x.calls[0].angry, true);
});

test("사과하면 장난 확률과 무관하게 풀리고 AI 를 부르지 않으며 화난 신호도 끝난다", async () => {
  const x = setup({ random: () => 0 });
  x.store.bind("u1");
  for (let i = 0; i < 30; i++) x.store.click();
  x.store.send("미안해");
  await flush();
  const s = x.store.getState();
  assert.equal(A.isAngry(s.anger), false);
  assert.equal(s.calm.reason, "apology");
  assert.equal(x.calls.length, 0);
  assert.notEqual(s.messages.at(-1).text, "몰라.");
  x.store.send("이제 알려줘");
  await flush();
  assert.equal(x.calls[0].angry, false);
});

test("화난 상태는 3분 뒤 한숨과 함께 풀리고 숨기면 초기화된다", () => {
  const x = setup();
  x.store.bind("u1");
  for (let i = 0; i < 30; i++) x.store.click();
  x.advance(A.ANGRY_MS - 1000);
  assert.equal(A.isAngry(x.store.getState().anger), true);
  x.advance(2000);
  const s = x.store.getState();
  assert.equal(A.isAngry(s.anger), false);
  assert.equal(s.calm.reason, "timeout");
  const y = setup();
  y.store.bind("u1");
  for (let i = 0; i < 30; i++) y.store.click();
  y.store.hide();
  assert.equal(A.isAngry(y.store.getState().anger), false);
});

test("연타 후 3초 입력이 없으면 타이머가 카운트를 비운다", () => {
  const x = setup();
  x.store.bind("u1");
  for (let i = 0; i < 15; i++) x.store.click();
  assert.ok(A.heatOf(x.store.getState().anger) > 0);
  x.advance(3100);
  assert.equal(x.store.getState().anger.count, 0);
});

test("서비스 안내가 꺼져 있으면 대화를 보내지 않는다", async () => {
  const x = setup({
    api: { status: async () => ({ available: false, remaining: null }) },
  });
  x.store.bind("u1");
  await flush();
  assert.equal(x.store.getState().availability, "off");
  assert.equal(x.store.send("안녕"), false);
  assert.equal(x.calls.length, 0);
});

test("로고가 누비를 부르면 5초 뒤 로고 복원 시각이 기록된다", () => {
  const x = setup();
  x.store.bind("u1");
  x.store.hide();
  x.store.summon({ x: 10, y: 10, width: 40, height: 40 });
  const s = x.store.getState();
  assert.equal(s.hidden, false);
  assert.equal(s.restoreAt, x.deps.now() + 5000);
  assert.ok(s.summon);
});
