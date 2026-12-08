import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, nodes, settle, text } from "./helpers/uiHarness.mjs";

const h0 = harness();
const view = h0.load("app/(main)/services/_components/autofillView.ts");
const { EMPTY_FORM } = h0.load(
  "app/(main)/services/_components/serviceFormState.ts",
);

const result = (over = {}) => ({
  name: "둘이서 한 판",
  tagline: "링크 하나로 시작하는 보드게임",
  description: "## 소개\n설명",
  categories: ["PLAY", "LIFE", "NOT_A_CODE", "PLAY"],
  tags: ["보드게임", "친구"],
  images: [],
  sources: { page: true, github: false, text: false, markdown: false },
  notices: [],
  cached: false,
  cachedAt: null,
  ...over,
});

test("빈 항목만 채우고 이미 쓴 값은 유지한다", () => {
  const form = { ...EMPTY_FORM, name: "내가 쓴 이름", tags: ["내태그"] };
  const plan = view.planApply(form, result());
  assert.deepEqual(plan.status, {
    name: "kept",
    tagline: "apply",
    desc: "apply",
    cats: "apply",
    tags: "kept",
  });
  assert.equal(plan.patch.name, undefined);
  assert.equal(plan.patch.tags, undefined);
  assert.equal(plan.patch.tagline, "링크 하나로 시작하는 보드게임");
  // 허용값만, 중복·모르는 코드는 버린다
  assert.deepEqual(plan.patch.cats, ["play", "life"]);
});

test("AI 가 비워 둔 항목은 아무것도 바꾸지 않는다", () => {
  const plan = view.planApply(
    { ...EMPTY_FORM },
    result({
      name: "",
      tagline: " ",
      description: "",
      categories: [],
      tags: [],
    }),
  );
  assert.deepEqual(Object.values(plan.status), Array(5).fill("blank"));
  assert.deepEqual(plan.patch, {});
  assert.equal(view.hasAnythingToApply(plan), false);
});

test("합칠 때도 그 사이 채워진 항목은 덮지 않는다", () => {
  const merged = view.mergeIntoEmpty(
    { ...EMPTY_FORM, name: "먼저 쓴 값", tags: [] },
    { name: "AI 이름", tags: ["a"], thumbImg: "data:image/png;base64,AA" },
  );
  assert.equal(merged.name, "먼저 쓴 값");
  assert.deepEqual(merged.tags, ["a"]);
  assert.equal(merged.thumbImg, "data:image/png;base64,AA");
});

test("MD 파일은 형식과 크기를 검사한다", () => {
  assert.equal(view.checkMarkdownFile({ name: "README.md", size: 100 }), null);
  assert.equal(view.checkMarkdownFile({ name: "a.TXT", size: 100 }), null);
  assert.match(view.checkMarkdownFile({ name: "a.exe", size: 1 }), /MD/);
  assert.match(
    view.checkMarkdownFile({ name: "a.md", size: 300 * 1024 }),
    /너무 커요/,
  );
});

test("분석에 쓸 자료 줄은 입력한 것만 보인다", () => {
  assert.equal(
    view.materialLine({ description: "", markdown: "", github: "" }),
    "서비스 주소",
  );
  assert.equal(
    view.materialLine({ description: "x", markdown: " ", github: "g" }),
    "서비스 주소 · 설명 텍스트 · 공개 GitHub",
  );
});

const usageOf = (aiAvailable, launchCheckAvailable) => ({
  autofill: { limit: 5, used: 0, remaining: 5 },
  launchCheck: { limit: 5, used: 0, remaining: 5 },
  aiAvailable,
  launchCheckAvailable,
});

async function assist(usage) {
  const h = harness({
    "@/api/real/aiApi": { aiApi: { usage: () => Promise.resolve(usage) } },
  });
  const { ServiceAssist } = h.load(
    "app/(main)/services/_components/ServiceAssist.tsx",
  );
  const props = {
    enabled: true,
    urlOk: true,
    url: "https://a.example",
    form: EMPTY_FORM,
    onApply: () => {},
  };
  h.render(ServiceAssist, props);
  await settle();
  const tree = h.render(ServiceAssist, props);
  h.dispose();
  return tree;
}

test("AI 사용이 꺼져 있으면 자동 채우기 버튼을 그리지 않고 Launch Check 만 남긴다", async () => {
  const off = await assist(usageOf(false, true));
  assert.doesNotMatch(text(off), /AI 자동 채우기/);
  assert.match(text(off), /Launch Check/);
});

test("AI 사용이 켜져 있으면 두 버튼이 보이고, 둘 다 불가면 아무것도 그리지 않는다", async () => {
  const on = await assist(usageOf(true, true));
  assert.match(text(on), /AI 자동 채우기/);
  assert.match(text(on), /Launch Check/);
  const none = await assist(usageOf(false, false));
  assert.equal(none, null);
  assert.equal(nodes(none, () => true).length, 0);
});
