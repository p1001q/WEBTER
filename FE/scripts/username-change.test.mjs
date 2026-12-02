// 공개 아이디 변경 한도 안내(서버 usernameChange)와 입력 규칙을 확인한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, nodes, text } from "./helpers/uiHarness.mjs";

const base = {
  id: "member",
  handle: "maker.one",
  nick: "제작자",
  links: [],
  interests: [],
  bio: "",
};

function settings(t, me, realAuth = true) {
  const wt = { me, takenHandles: [], updateMe: async () => me };
  const h = harness({
    "@/api/auth/config": { realAuth },
    "@/providers/context": { useWt: () => wt },
  });
  t.after(() => h.dispose());
  const { SettingsPanel } = h.load(
    "app/(main)/mypage/_components/SettingsPanel.tsx",
  );
  const render = () => h.render(SettingsPanel);
  const handleInput = (tree) =>
    nodes(
      tree,
      (n) =>
        n.type === "input" && String(n.props.className).includes("font-mono"),
    )[0];
  return { render, handleInput };
}

test("서버가 알려 준 남은 횟수를 아이디 입력칸 아래에 안내한다", (t) => {
  const { render, handleInput } = settings(t, {
    ...base,
    usernameChange: { remaining: 2, nextChangeAt: null },
  });
  const tree = render();
  assert.equal(handleInput(tree).props.disabled, false);
  assert.match(
    text(tree),
    /14일 안에 2번까지 바꿀 수 있어요\. \(남은 횟수 2번\)/,
  );
});

test("아이디를 바꾸는 중이면 저장 뒤 남는 횟수를 알려 주고 대문자는 소문자로 바꾼다", (t) => {
  const { render, handleInput } = settings(t, {
    ...base,
    usernameChange: { remaining: 1, nextChangeAt: null },
  });
  let tree = render();
  handleInput(tree).props.onChange({ target: { value: "New.Maker" } });
  tree = render();
  assert.equal(handleInput(tree).props.value, "new.maker");
  assert.match(text(tree), /남은 횟수 1번\) 저장하면 0번이 남아요/);
});

test("한도를 모두 쓰면 입력을 막고 다음 변경 가능 시점을 안내한다(실제 로그인)", (t) => {
  const { render, handleInput } = settings(t, {
    ...base,
    usernameChange: { remaining: 0, nextChangeAt: "2099-12-10T05:30:00Z" },
  });
  const tree = render();
  assert.equal(handleInput(tree).props.disabled, true);
  assert.match(text(tree), /변경 횟수를 모두 썼어요/);
  assert.match(
    text(tree),
    /2099년 12월 10일 오후 2:30 이후에 다시 바꿀 수 있어요/,
  );
});

test("서버가 한도를 아직 보내지 않으면 막지 않는다", (t) => {
  const { render, handleInput } = settings(t, base);
  assert.equal(handleInput(render()).props.disabled, false);
});

test("서버 응답의 usernameChange를 사용자 정보에 옮긴다", () => {
  const h = harness();
  const { memberToUser } = h.load("api/auth/authApi.ts");
  const member = {
    id: "u",
    username: "maker",
    nickname: "제작자",
    email: null,
    bio: "",
    links: [],
    interests: [],
    role: "USER",
    accountStatus: "ACTIVE",
    profileModerated: false,
  };
  assert.deepEqual(
    memberToUser({
      ...member,
      usernameChange: { remaining: 0, nextChangeAt: "2026-12-10T05:30:00Z" },
    }).usernameChange,
    { remaining: 0, nextChangeAt: "2026-12-10T05:30:00Z" },
  );
  assert.equal(memberToUser(member).usernameChange, undefined);
});

test("목업의 변경 한도도 서버와 같은 모양으로 계산한다", () => {
  const h = harness();
  const { handleChangeInfo, handleCheck } = h.load("domain/validation.ts");
  assert.deepEqual(handleChangeInfo([], "2026-10-22"), {
    remaining: 2,
    nextChangeAt: null,
  });
  assert.deepEqual(handleChangeInfo(["2026-10-20"], "2026-10-22"), {
    remaining: 1,
    nextChangeAt: null,
  });
  const used = handleChangeInfo(["2026-10-10", "2026-10-20"], "2026-10-22");
  assert.equal(used.remaining, 0);
  // 가장 오래된 변경(10-10)에서 14일 뒤
  assert.equal(used.nextChangeAt.slice(0, 10), "2026-10-24");
  // 형식: 3~30자, 소문자 영문·숫자·마침표·밑줄, 마침표 시작·끝·연속 불가, 기호만 불가
  const state = (v) => handleCheck(v, []).state;
  assert.equal(state("ab"), "format");
  assert.equal(state("a".repeat(31)), "format");
  assert.equal(state("abc"), "ok");
  assert.equal(state("a".repeat(30)), "ok");
  for (const bad of [".abc", "abc.", "a..b", "___", "a b!", "한글아이디"])
    assert.equal(state(bad), "format", bad);
});

test("다음 변경 가능 시각이 지났으면 잠금을 풀고 서버 값은 그대로 둔다", (t) => {
  const { render, handleInput } = settings(t, {
    ...base,
    usernameChange: { remaining: 0, nextChangeAt: "2020-01-01T00:00:00Z" },
  });
  const tree = render();
  assert.equal(handleInput(tree).props.disabled, false);
  assert.match(text(tree), /남은 횟수 1번/);
  const h = harness();
  const { reopenedChange } = h.load("domain/validation.ts");
  const locked = { remaining: 0, nextChangeAt: "2026-12-10T00:00:00Z" };
  assert.deepEqual(
    reopenedChange(locked, Date.parse("2026-12-09T23:59:59Z")),
    locked,
  );
  assert.deepEqual(reopenedChange(locked, Date.parse("2026-12-10T00:00:00Z")), {
    remaining: 1,
    nextChangeAt: null,
  });
  const free = { remaining: 2, nextChangeAt: null };
  assert.equal(reopenedChange(free, Date.now()), free);
});
