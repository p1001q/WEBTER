import assert from "node:assert/strict";
import { test } from "node:test";
import { button, harness, nodes } from "./helpers/uiHarness.mjs";

const h = harness();
const { ExternalLinksField, nextLinkKind } = h.load(
  "components/profile/ExternalLinksField.tsx",
);
const { ContactEmailField } = h.load(
  "components/profile/ContactEmailField.tsx",
);

const labelled = (tree, label) =>
  nodes(tree, (n) => n.props?.["aria-label"] === label);

test("링크 줄은 종류·주소를 바꾸고 삭제하며, 아직 쓰지 않은 종류로 줄을 추가한다", () => {
  let links = [
    ["github", "https://github.com/a"],
    ["naver_blog", "https://blog.naver.com/a"],
  ];
  const onChange = (next) => (links = next);
  const tree = () => ExternalLinksField({ links, onChange, duplicate: false });
  labelled(tree(), "링크 주소")[0].props.onChange({ target: { value: "x" } });
  assert.deepEqual(links[0], ["github", "x"]);
  labelled(tree(), "링크 종류")[1].props.onChange({
    target: { value: "instagram" },
  });
  assert.equal(links[1][0], "instagram");
  labelled(tree(), "링크 삭제")[0].props.onClick();
  assert.equal(links.length, 1);
  const used = new Set(links.map((l) => l[0]));
  assert.equal(used.has(nextLinkKind(links)), false);
  button(tree(), "링크 추가").props.onClick();
  assert.equal(links.length, 2);
  assert.equal(links[1][1], "");
});

test("같은 종류가 겹치면 안내하고 주소 검사 오류는 줄마다 보인다", () => {
  const tree = ExternalLinksField({
    links: [["github", "not a url"]],
    onChange: () => {},
    duplicate: true,
  });
  assert.equal(labelled(tree, "링크 주소")[0].props["aria-invalid"], true);
  assert.equal(nodes(tree, (n) => n.type === "FieldMessage").length >= 2, true);
});

test("이메일은 앞부분·도메인·직접 입력을 각각 바꾸고 오류가 있으면 오류만 보인다", () => {
  let value = { local: "me", domain: "custom", customDomain: "" };
  const onChange = (next) => (value = next);
  const tree = ContactEmailField({
    id: "e",
    value,
    onChange,
    error: "형식이 올바르지 않아요.",
    help: "안내",
  });
  labelled(tree, "이메일 앞부분")[0].props.onChange({
    target: { value: "you" },
  });
  assert.equal(value.local, "you");
  labelled(tree, "도메인 직접 입력")[0].props.onChange({
    target: { value: "example.com" },
  });
  assert.equal(value.customDomain, "example.com");
  assert.equal(labelled(tree, "도메인 직접 입력").length, 1);
  assert.equal(nodes(tree, (n) => n.type === "FieldMessage").length, 1);
});
