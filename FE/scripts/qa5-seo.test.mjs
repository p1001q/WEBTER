import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.NEXT_PUBLIC_SITE_URL = "https://app.webter.store";
process.env.NEXT_PUBLIC_API_BASE_URL = "https://api.webter.store";
process.env.API_INTERNAL_BASE_URL = "https://api.webter.store";
process.env.NEXT_PUBLIC_VERCEL_ENV = "production";
delete process.env.SITE_NOINDEX;
const h = harness();
const { homeLd } = h.load("lib/jsonLd.ts");
const { SITE_NAME, SITE_TITLE, SITE_DESCRIPTION, shareMetadata } = h.load(
  "lib/shareMetadata.ts",
);
const { fetchPublicService, serviceMetadata } = h.load(
  "api/real/serviceMeta.ts",
);
const index = h.load("app/sitemap.xml/route.ts");
const file = h.load("app/sitemaps/[file]/route.ts");
const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});

test("홈 사이트명·대표 제목·설명·OG·JSON-LD가 확정 문구를 제공한다", () => {
  assert.equal(SITE_NAME, "WEBTER.");
  assert.equal(SITE_TITLE, "WEBTER | 웹이 모이는 터, 웹터");
  assert.equal(
    SITE_DESCRIPTION,
    "찾던 웹도, 몰랐던 웹도 이곳에서! 설치 없이 버튼 하나로 만나봐요",
  );
  const meta = shareMetadata({
    title: SITE_TITLE,
    description: SITE_DESCRIPTION,
    path: "/",
  });
  assert.equal(meta.openGraph.siteName, SITE_NAME);
  assert.equal(meta.openGraph.description, SITE_DESCRIPTION);
  const [site, org] = homeLd(SITE_DESCRIPTION);
  assert.equal(site.name, SITE_NAME);
  assert.equal(site.url, "https://app.webter.store/");
  assert.equal(
    org.logo,
    "https://app.webter.store/brand/webter-mini-background.png",
  );
});

test("공개 상세의 수정·다른 서비스·비공개 전환 후 이전 메타를 재사용하지 않는다", async () => {
  let current = {
    id: "12",
    name: "원래 이름",
    tagline: "원래 소개",
    visibility: "PUBLIC",
  };
  const calls = [];
  globalThis.fetch = async (_url, init) => {
    calls.push(init);
    return {
      ok: true,
      status: 200,
      json: async () => ({ success: true, data: current }),
    };
  };
  assert.equal(
    serviceMetadata((await fetchPublicService("12")).data).description,
    "원래 소개",
  );
  current = { ...current, name: "바뀐 이름", tagline: "새 소개" };
  const updated = serviceMetadata((await fetchPublicService("12")).data);
  assert.deepEqual(updated.title, { absolute: "바뀐 이름 | 웹터" });
  assert.equal(updated.openGraph.description, "새 소개");
  current = { ...current, id: "13", name: "다른 서비스", tagline: "다른 소개" };
  const other = serviceMetadata((await fetchPublicService("13")).data);
  assert.equal(other.alternates.canonical, "/services/13");
  assert.equal(other.twitter.description, "다른 소개");
  current = { ...current, visibility: "PRIVATE" };
  assert.equal((await fetchPublicService("13")).state, "missing");
  globalThis.fetch = async () => ({ ok: false, status: 404 });
  assert.equal((await fetchPublicService("12")).state, "missing");
  assert.ok(calls.every((init) => init.cache === "no-store" && !init.next));
});

test("같은 사이트맵 주소가 추가·수정·삭제를 반영하고 CDN·데이터 캐시를 남기지 않는다", async () => {
  let items = [{ id: "12", updatedAt: "2026-12-01T00:00:00Z" }];
  const calls = [];
  globalThis.fetch = async (url, init) => {
    calls.push(init);
    return {
      ok: true,
      json: async () => ({
        success: true,
        data: String(url).endsWith("/counts")
          ? { services: items.length, collections: 1, teams: 0, users: 0 }
          : { items, nextCursor: null },
      }),
    };
  };
  const request = () =>
    file.GET(new Request("https://app.webter.store/sitemaps/services-0.xml"), {
      params: Promise.resolve({ file: "services-0.xml" }),
    });
  const first = await request();
  assert.equal(first.headers.get("Cache-Control"), "no-store");
  assert.match(await first.text(), /services\/12/);
  items = [{ id: "13", updatedAt: "2026-12-05T00:00:00Z" }];
  const next = await request();
  const xml = await next.text();
  assert.doesNotMatch(xml, /services\/12/);
  assert.match(xml, /services\/13/);
  assert.match(xml, /2026-12-05T00:00:00.000Z/);
  const idx = await index.GET();
  assert.equal(idx.headers.get("Cache-Control"), "no-store");
  assert.match(await idx.text(), /collections-0.xml/);
  assert.ok(calls.every((init) => init.cache === "no-store" && !init.next));
  globalThis.fetch = async () => ({ ok: false, status: 503 });
  const failed = await request();
  assert.equal(failed.status, 503);
  assert.equal(failed.headers.get("Cache-Control"), "no-store");
});
