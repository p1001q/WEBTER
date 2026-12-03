import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
const h = harness({
  "@/lib/site": {
    SITE_URL: new URL("https://app.webter.store"),
    siteHref: (p) => new URL(p, "https://app.webter.store").href,
  },
});
const robots = h.load("app/robots.ts").default;
const sitemapIndex = h.load("app/sitemap.xml/route.ts");
const sitemapFile = h.load("app/sitemaps/[file]/route.ts");
const llms = h.load("app/llms.txt/route.ts");

const withEnv = (t, vercel, noindex) => {
  const previous = {
    vercel: process.env.NEXT_PUBLIC_VERCEL_ENV,
    noindex: process.env.SITE_NOINDEX,
  };
  t.after(() => {
    for (const [key, value] of [
      ["NEXT_PUBLIC_VERCEL_ENV", previous.vercel],
      ["SITE_NOINDEX", previous.noindex],
    ]) {
      if (value === undefined) delete process.env[key];
      else process.env[key] = value;
    }
  });
  process.env.NEXT_PUBLIC_VERCEL_ENV = vercel;
  process.env.SITE_NOINDEX = noindex;
};

test("Preview/QA/미확인 환경은 robots·sitemap·llms.txt 에서 색인을 허용하지 않는다", async (t) => {
  withEnv(t, "preview", "false");
  for (const [vercel, noindex] of [
    ["preview", "false"],
    ["development", "false"],
    ["production", "true"],
    ["", "false"],
  ]) {
    process.env.NEXT_PUBLIC_VERCEL_ENV = vercel;
    process.env.SITE_NOINDEX = noindex;
    assert.deepEqual(robots().rules, { userAgent: "*", disallow: "/" });
    assert.equal(robots().sitemap, undefined);
    assert.equal((await sitemapIndex.GET()).status, 404);
    assert.equal(
      (
        await sitemapFile.GET(new Request("https://x.test"), {
          params: Promise.resolve({ file: "pages.xml" }),
        })
      ).status,
      404,
    );
    assert.equal((await llms.GET()).status, 404);
  }
});

test("운영 환경 robots 는 공개 경로를 열고 비공개·추적 경로를 막으며 사이트맵을 안내한다", (t) => {
  withEnv(t, "production", "false");
  const r = robots();
  const star = r.rules.find((x) => x.userAgent === "*");
  assert.ok(star.disallow.includes("/analytics"));
  assert.ok(star.disallow.includes("/c/"));
  assert.equal(r.sitemap, "https://app.webter.store/sitemap.xml");
});
