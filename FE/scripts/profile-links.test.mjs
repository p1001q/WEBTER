// 프로필 외부 링크 검증이 서버(ProfileLinks)와 같은 판정을 내는지 공유 테스트 벡터로 확인한다.
// `scripts/fixtures/profile-link-cases.json` 은 BE 테스트와 같은 케이스다.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { linkCheck, mapProfileLinks, normalizeLink, trimLink } = h.load(
  "domain/profileLinks.ts",
);
const cases = JSON.parse(
  readFileSync(new URL("./fixtures/profile-link-cases.json", import.meta.url)),
);

test("공유 테스트 벡터와 같은 판정을 낸다", () => {
  assert.ok(cases.length >= 80);
  assert.ok(cases.some((c) => c.accepted) && cases.some((c) => !c.accepted));
  for (const { url, kind, accepted } of cases) {
    assert.equal(
      linkCheck(kind, url) === null,
      accepted,
      `${kind} ${JSON.stringify(url)} → ${linkCheck(kind, url)}`,
    );
  }
});

test("앞뒤 공백은 ASCII 공백(스페이스·탭·개행)만 지운다", () => {
  assert.equal(trimLink(" \t\r\nabc \n"), "abc");
  assert.equal(trimLink(" abc"), " abc");
  assert.equal(trimLink("abc　"), "abc　");
  assert.equal(
    normalizeLink("  github.com/maker\n"),
    "https://github.com/maker",
  );
  // NBSP만 있는 입력칸은 비어 있는 것이 아니라 형식 오류다
  assert.notEqual(linkCheck("github", " "), null);
  assert.equal(linkCheck("github", " \t "), null);
});

test("점 세그먼트가 든 저장 주소는 프로필에서 숨긴다", () => {
  assert.deepEqual(
    mapProfileLinks([
      { kind: "github", url: "https://github.com/maker/%2e%2e/" },
      { kind: "github", url: "https://github.com/maker" },
    ]),
    [["github", "https://github.com/maker"]],
  );
});
