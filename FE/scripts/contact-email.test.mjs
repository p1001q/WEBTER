import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const {
  CONTACT_EMAIL_DOMAINS,
  contactEmailCheck,
  joinContactEmail,
  normalizeContactEmail,
  splitContactEmail,
} = h.load("domain/contactEmail.ts");

test("연락 이메일: 비어 있으면 오류 없이 null로 저장한다", () => {
  for (const v of ["", "   "]) {
    assert.equal(contactEmailCheck(v), null);
    assert.equal(normalizeContactEmail(v), null);
  }
  assert.equal(normalizeContactEmail(null), null);
  assert.equal(normalizeContactEmail(undefined), null);
  assert.equal(normalizeContactEmail("  a@b.co  "), "a@b.co");
});

test("연락 이메일: 서버와 같은 형식을 허용한다", () => {
  const longest = `${"a".repeat(64)}@${"b".repeat(63)}.${"c".repeat(63)}.${"d".repeat(57)}.com`;
  assert.equal(longest.length, 254);
  for (const v of [
    "maker@gmail.com",
    "  Maker.Dev_01+web%team@mail-box.example.co  ",
    "a@b.co",
    "x-y@sub.domain-1.kr",
    longest,
  ])
    assert.equal(contactEmailCheck(v), null, v);
});

test("연락 이메일: 형식이 틀리면 이유를 안내한다", () => {
  const cases = [
    ["maker", "도메인을 입력해 주세요."],
    ["maker@", "도메인을 입력해 주세요."],
    ["@example.com", "이메일 앞부분을 입력해 주세요."],
    [`${"a".repeat(65)}@example.com`, "이메일 앞부분은 64자까지"],
    ["ma ker@example.com", "이메일 앞부분에는"],
    ["메이커@example.com", "이메일 앞부분에는"],
    ["maker!@example.com", "이메일 앞부분에는"],
    ["maker@@example.com", "이메일 앞부분에는"],
    ["maker@example", "도메인 형식"],
    ["maker@exa_mple.com", "도메인 형식"],
    ["maker@-example.com", "도메인 형식"],
    ["maker@example-.com", "도메인 형식"],
    ["maker@example..com", "도메인 형식"],
    ["maker@example.c", "도메인 형식"],
    ["maker@example.c0m", "도메인 형식"],
    ["maker@example.123", "도메인 형식"],
    [`maker@${"a".repeat(245)}.com`, "전체 254자까지"],
  ];
  for (const [v, msg] of cases) {
    const err = contactEmailCheck(v);
    assert.ok(err?.includes(msg), `${v} → ${err}`);
  }
});

test("연락 이메일: 앞부분과 도메인 두 칸으로 나누고 합친다", () => {
  assert.deepEqual(
    [...CONTACT_EMAIL_DOMAINS],
    ["gmail.com", "naver.com", "daum.net", "kakao.com", "hanmail.net"],
  );
  assert.deepEqual(splitContactEmail(null), {
    local: "",
    domain: "gmail.com",
    customDomain: "",
  });
  assert.deepEqual(splitContactEmail("maker@naver.com"), {
    local: "maker",
    domain: "naver.com",
    customDomain: "",
  });
  assert.deepEqual(splitContactEmail("maker@studio.example.kr"), {
    local: "maker",
    domain: "custom",
    customDomain: "studio.example.kr",
  });

  assert.equal(
    joinContactEmail({
      local: " maker ",
      domain: "daum.net",
      customDomain: "",
    }),
    "maker@daum.net",
  );
  assert.equal(
    joinContactEmail({
      local: "maker",
      domain: "custom",
      customDomain: " studio.example.kr ",
    }),
    "maker@studio.example.kr",
  );
  // 앞부분을 비우면 목록 도메인이 선택되어 있어도 입력하지 않은 것으로 본다
  assert.equal(
    joinContactEmail({ local: "  ", domain: "gmail.com", customDomain: "" }),
    "",
  );
  assert.equal(
    joinContactEmail({ local: "", domain: "custom", customDomain: "" }),
    "",
  );
  // 직접 입력 도메인만 있거나 도메인을 비우면 안내가 나온다
  assert.equal(
    contactEmailCheck(
      joinContactEmail({ local: "", domain: "custom", customDomain: "a.com" }),
    ),
    "이메일 앞부분을 입력해 주세요.",
  );
  assert.equal(
    contactEmailCheck(
      joinContactEmail({ local: "maker", domain: "custom", customDomain: "" }),
    ),
    "도메인을 입력해 주세요.",
  );
});

test("연락 이메일: 저장 → 재편집 → 재저장에서 대소문자가 바뀌지 않는다", () => {
  for (const saved of [
    "Maker@GMAIL.COM",
    "Maker@Gmail.com",
    "maker@gmail.com",
    "MAKER@Studio.Example.KR",
    "Maker.Dev+1@NAVER.com",
  ]) {
    assert.equal(contactEmailCheck(saved), null, saved);
    const draft = splitContactEmail(saved);
    assert.equal(joinContactEmail(draft), saved);
    // 한 번 더 편집해도 같다
    assert.equal(
      joinContactEmail(splitContactEmail(joinContactEmail(draft))),
      saved,
    );
  }
  // 목록 도메인과 대소문자만 다르면 직접 입력칸에 원문을 둔다
  assert.deepEqual(splitContactEmail("Maker@GMAIL.COM"), {
    local: "Maker",
    domain: "custom",
    customDomain: "GMAIL.COM",
  });
  // 목록과 정확히 같으면 선택칸을 쓴다
  assert.equal(splitContactEmail("Maker@gmail.com").domain, "gmail.com");
  // 형식 검증은 대소문자와 무관하게 같은 결과다
  assert.equal(
    contactEmailCheck("a@GMAIL.COM"),
    contactEmailCheck("a@gmail.com"),
  );
  assert.equal(contactEmailCheck("a@GMAIL.C0M") === null, false);
});
