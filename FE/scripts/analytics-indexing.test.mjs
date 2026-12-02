import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";
const h = harness({
  "@/lib/site": { SITE_URL: new URL("https://app.webter.store") },
});
const robots = h.load("app/robots.ts").default;
const sitemap = h.load("app/sitemap.ts").default;

test("Preview/QA/미확인 환경은 robots와 sitemap에서 색인을 허용하지 않는다", (t) => {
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
  for (const [vercel, noindex] of [
    ["preview", "false"],
    ["development", "false"],
    ["production", "true"],
    ["", "false"],
  ]) {
    process.env.NEXT_PUBLIC_VERCEL_ENV = vercel;
    process.env.SITE_NOINDEX = noindex;
    assert.equal(robots().rules.disallow, "/");
    assert.deepEqual(sitemap(), []);
  }
  process.env.NEXT_PUBLIC_VERCEL_ENV = "production";
  process.env.SITE_NOINDEX = "false";
  assert.ok(robots().rules.disallow.includes("/analytics"));
  assert.equal(sitemap().length, 4);
  assert.ok(
    sitemap().every(
      (x) => !/users|teams|collections|admin|analytics/.test(x.url),
    ),
  );
});
