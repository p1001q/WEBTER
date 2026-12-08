import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, nodes, settle, text } from "./helpers/uiHarness.mjs";

const view = harness().load(
  "app/(main)/services/_components/launchCheckView.ts",
);

test("점수는 90·50 경계로 색 구분하고 측정하지 못한 값은 none 이다", () => {
  assert.equal(view.scoreTone(100), "good");
  assert.equal(view.scoreTone(90), "good");
  assert.equal(view.scoreTone(89), "mid");
  assert.equal(view.scoreTone(50), "mid");
  assert.equal(view.scoreTone(49), "bad");
  assert.equal(view.scoreTone(null), "none");
});

test("네 범주를 정해진 순서로 보이고 빠진 범주는 null 로 남긴다", () => {
  const rows = view.scoreRows({
    performance: 91,
    accessibility: null,
    bestPractices: 100,
    seo: 78,
  });
  assert.deepEqual(
    rows.map((r) => r.slice(0, 2)),
    [
      ["performance", "성능"],
      ["accessibility", "접근성"],
      ["best-practices", "권장사항"],
      ["seo", "SEO"],
    ],
  );
  assert.equal(rows[1][2], null);
});

test("권장사항은 범주별로 묶고 비어 있는 범주는 뺀다", () => {
  const groups = view.groupRecommendations([
    { category: "seo", id: "a", title: "A", value: "" },
    { category: "performance", id: "b", title: "B", value: "1 s" },
    { category: "seo", id: "c", title: "C", value: "" },
  ]);
  assert.deepEqual(
    groups.map((g) => [g.label, g.items.length]),
    [
      ["성능", 1],
      ["SEO", 2],
    ],
  );
});

test("측정 시각은 한국 시간으로 보이고 잘못된 값은 빈 문자열이다", () => {
  assert.match(view.measuredAt("2026-12-08T16:54:10.714Z"), /2026/);
  assert.match(view.measuredAt("2026-12-08T16:54:10.714Z"), /1:54/);
  assert.equal(view.measuredAt("???"), "");
  assert.equal(view.measuredAt(null), "");
});

test("측정 환경 한 줄에 기기와 Lighthouse 버전이 들어간다", () => {
  assert.equal(
    view.environmentLine({ device: "MOBILE", lighthouseVersion: "13.7.0" }),
    "모바일 · Lighthouse 13.7.0",
  );
  assert.equal(
    view.environmentLine({ device: "DESKTOP", lighthouseVersion: "" }),
    "데스크톱",
  );
});

// 사용 현황은 화면을 다시 그려도(훅 의존 목록의 함수 식별자가 안정적이면) 한 번만 요청한다.
test("사용 현황 조회는 다시 그려도 한 번만 보낸다", async () => {
  let calls = 0;
  const usage = {
    autofill: { limit: 5, used: 0, remaining: 5 },
    launchCheck: { limit: 5, used: 1, remaining: 4 },
    aiAvailable: false,
    launchCheckAvailable: true,
  };
  const h = harness({
    "@/api/real/aiApi": {
      aiApi: {
        usage: () => {
          calls++;
          return Promise.resolve(usage);
        },
      },
    },
  });
  const { ServiceAssist } = h.load(
    "app/(main)/services/_components/ServiceAssist.tsx",
  );
  const props = { enabled: true, urlOk: true, url: "https://a.example" };
  h.render(ServiceAssist, props);
  await settle();
  for (let i = 0; i < 6; i++) h.render(ServiceAssist, props);
  await settle();
  assert.equal(calls, 1);
  const tree = h.render(ServiceAssist, props);
  assert.match(text(tree), /Launch Check/);
  h.dispose();
});

test("목업이거나 주소 확인 전이면 보조 도구를 그리지 않고 요청도 보내지 않는다", async () => {
  let calls = 0;
  const h = harness({
    "@/api/real/aiApi": {
      aiApi: {
        usage: () => {
          calls++;
          return Promise.resolve({ launchCheckAvailable: true });
        },
      },
    },
  });
  const { ServiceAssist } = h.load(
    "app/(main)/services/_components/ServiceAssist.tsx",
  );
  const mock = h.render(ServiceAssist, {
    enabled: false,
    urlOk: true,
    url: "https://a.example",
  });
  await settle();
  assert.equal(mock, null);
  assert.equal(calls, 0);
  h.dispose();
  assert.equal(nodes(mock, () => true).length, 0);
});

// 서버가 PageSpeed·AI 를 기다리는 요청은 기본 10초 제한에 걸리면 서버에서는 성공했는데 화면만 실패한다.
test("진단·AI 분석 요청은 기본 10초보다 길게 기다린다", async () => {
  const seen = {};
  const h = harness({
    "../auth/http": {
      getJson: () => Promise.resolve({}),
      postJson: (path, _body, timeout) => {
        seen[path] = timeout;
        return Promise.resolve({});
      },
    },
  });
  const { aiApi } = h.load("api/real/aiApi.ts");
  await aiApi.launchCheck({ url: "https://a.example", device: "MOBILE" });
  await aiApi.autofill({ url: "https://a.example" });
  await aiApi.importImage("https://a.example/og.png");
  assert.ok(seen["/api/ai/launch-check"] >= 80_000);
  assert.ok(seen["/api/ai/autofill"] >= 60_000);
  assert.equal(seen["/api/ai/autofill/image"], undefined);
});
