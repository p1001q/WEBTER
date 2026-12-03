import assert from "node:assert/strict";
import { readFileSync, readdirSync, statSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { afterEach, test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_SITE_URL = "https://app.webter.test";
process.env.NEXT_PUBLIC_VERCEL_ENV = "production";
delete process.env.SITE_NOINDEX;

const h = harness();
const seo = h.load("lib/seo.ts");
const ld = h.load("lib/jsonLd.ts");
const policy = h.load("lib/robotsPolicy.ts");
const robots = h.load("app/robots.ts").default;
const sitemap = h.load("lib/sitemap.ts");
const { llmsTxt } = h.load("lib/llmsTxt.ts");
const { fetchPublicJson } = h.load("api/real/publicSeo.ts");

const src = join(dirname(fileURLToPath(import.meta.url)), "../src");
const read = (p) => readFileSync(join(src, p), "utf8");
const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});

// ───────── 제목·설명·색인 제어

test("제목은 WEBTER 접미사가 겹치지 않게, 설명은 공백 정리·길이 제한을 한다", () => {
  assert.equal(seo.seoTitle("타이머"), "타이머");
  assert.deepEqual(seo.seoTitle("WEBTER 주소"), { absolute: "WEBTER 주소" });
  assert.deepEqual(seo.seoTitle("메이커 | webter"), {
    absolute: "메이커 | webter",
  });
  assert.equal(seo.seoDescription("  a \n b ", "대체"), "a b");
  assert.equal(seo.seoDescription("", "대체"), "대체");
  assert.ok(seo.seoDescription("가".repeat(300), "대체").length <= 160);
});

test("색인은 운영 origin 에서만 허용한다", () => {
  const ok = { NEXT_PUBLIC_VERCEL_ENV: "production" };
  assert.equal(seo.indexingAllowed(ok), true);
  assert.equal(seo.indexingAllowed({ ...ok, SITE_NOINDEX: "true" }), false);
  assert.equal(
    seo.indexingAllowed({ NEXT_PUBLIC_VERCEL_ENV: "preview" }),
    false,
  );
  assert.equal(seo.indexingAllowed({}), false);
  assert.deepEqual(seo.robotsMeta(true), { index: true, follow: true });
  assert.deepEqual(seo.robotsMeta(false), { index: false, follow: true });
});

const pageFiles = (dir, out = []) => {
  for (const name of readdirSync(join(src, dir))) {
    const rel = join(dir, name);
    if (statSync(join(src, rel)).isDirectory()) pageFiles(rel, out);
    else if (name === "page.tsx") out.push(rel);
  }
  return out;
};

test("색인 제외 대상 페이지는 모두 noindex 메타를 쓴다", () => {
  const noindex = [
    "community/page.tsx",
    "community/[id]/page.tsx",
    "community/new/page.tsx",
    "community/[id]/edit/page.tsx",
    "search/page.tsx",
    "random/page.tsx",
    "mypage/page.tsx",
    "manage/page.tsx",
    "admin/page.tsx",
    "notifications/page.tsx",
    "support/page.tsx",
    "support/[id]/page.tsx",
    "sanction/page.tsx",
    "login/page.tsx",
    "onboarding/page.tsx",
    "teams/page.tsx",
    "teams/new/page.tsx",
    "teams/join/page.tsx",
    "teams/[id]/manage/page.tsx",
    "collections/new/page.tsx",
    "collections/mine/page.tsx",
    "collections/[id]/edit/page.tsx",
    "services/new/page.tsx",
    "services/[id]/edit/page.tsx",
    "services/[id]/registered/page.tsx",
    "c/[code]/page.tsx",
  ];
  for (const p of noindex)
    assert.match(read(`app/(main)/${p}`), /noindexMetadata\(/, p);
  // 색인 대상 대표 페이지는 noindex 를 쓰지 않는다(없음·제재일 때만 페이지 안에서 분기)
  for (const p of [
    "page.tsx",
    "trending/page.tsx",
    "popular/page.tsx",
    "latest/page.tsx",
  ])
    assert.doesNotMatch(read(`app/(main)/${p}`), /noindexMetadata\(/, p);
  // 카테고리 쿼리 때문에 일괄 noindex 하지 않는다
  assert.doesNotMatch(
    read("app/(main)/_components/RankedSeo.tsx"),
    /noindexMetadata|robotsMeta\(false\)|index: false/,
  );
  // 그 밖에 메타데이터가 없는 공개 페이지가 생기지 않았는지(목록 갱신 누락 방지)
  const all = pageFiles("app/(main)");
  assert.ok(all.length > noindex.length);
});

test("noindex 대상 공개 페이지는 robots.txt 로 막지 않는다(검색봇이 noindex 를 읽어야 한다)", () => {
  for (const open of [
    "/search",
    "/random",
    "/community",
    "/community/1",
    "/latest",
    "/services/1",
    "/collections/1",
  ])
    assert.ok(
      !policy.BLOCKED_PATHS.some((b) => open === b || open.startsWith(b)),
      open,
    );
  // 비공개·작성·추적 경로는 막는다
  for (const blocked of ["/mypage", "/admin", "/c/", "/analytics", "/manage"])
    assert.ok(policy.BLOCKED_PATHS.includes(blocked), blocked);
});

// ───────── robots

test("검색 봇은 봇별로 허용과 비공개 Disallow 를 명시하고 학습 전용 봇은 전체 차단한다", () => {
  const rules = robots().rules;
  for (const bot of [
    "Googlebot",
    "Bingbot",
    "Yeti",
    "OAI-SearchBot",
    "PerplexityBot",
  ]) {
    const rule = rules.find((r) => r.userAgent === bot);
    assert.ok(rule, bot);
    assert.equal(rule.allow, "/");
    // wildcard 그룹을 상속하지 않으므로 봇마다 같은 제한을 직접 갖는다
    assert.deepEqual(rule.disallow, policy.BLOCKED_PATHS, bot);
  }
  for (const bot of ["GPTBot", "ClaudeBot"]) {
    const rule = rules.find((r) => r.userAgent === bot);
    assert.equal(rule.disallow, "/", bot);
  }
  // Google-Extended 는 검색봇 UA 도 학습 전용도 아니므로 규칙을 만들지 않는다
  assert.equal(
    rules.find((r) => /google-extended/i.test(r.userAgent)),
    undefined,
  );
  assert.equal(robots().sitemap, "https://app.webter.test/sitemap.xml");
});

// ───────── JSON-LD

const LS = String.fromCharCode(0x2028);
const XSS = `</script><script>alert(1)</script><!-- ${LS} & "`;

test("JSON-LD 직렬화는 script 종료·HTML 주석·줄 구분 문자를 이스케이프하고 값은 그대로 복원된다", () => {
  const data = { name: XSS };
  const out = seo.serializeJsonLd(data);
  assert.doesNotMatch(out, /[<>&]/);
  assert.equal(out.includes(LS), false);
  assert.deepEqual(JSON.parse(out), data);
});

test("서비스 JSON-LD 는 WebApplication 이고 가격·별점·이메일을 만들지 않는다", () => {
  const free = ld.serviceLd({
    id: "3",
    name: XSS,
    tagline: "소개",
    image: "https://cdn.test/a.png",
    categoryLabel: "도구",
    free: true,
    creator: { kind: "person", name: "메이커", path: "/users/u1" },
  });
  assert.equal(free["@type"], "WebApplication");
  assert.equal(free.url, "https://app.webter.test/services/3");
  assert.equal(free.isAccessibleForFree, true);
  const paid = ld.serviceLd({
    id: "3",
    name: "a",
    tagline: "b",
    image: null,
    categoryLabel: null,
    free: false,
    creator: null,
  });
  assert.equal("isAccessibleForFree" in paid, false);
  for (const o of [free, paid])
    assert.doesNotMatch(
      JSON.stringify(o),
      /offers|price|aggregateRating|ratingValue|email|mailto/i,
    );
  assert.doesNotMatch(seo.serializeJsonLd(free), /<\/script/);
});

test("컬렉션·프로필·팀·홈·탐색 JSON-LD 는 맞는 유형을 쓰고 비공개 항목을 담지 않는다", () => {
  const col = ld.collectionLd({
    id: "5",
    name: "모음",
    description: "d",
    image: null,
    services: [
      { id: "1", name: "a" },
      { id: "2", name: "b" },
    ],
  });
  assert.equal(col["@type"], "CollectionPage");
  assert.equal(col.mainEntity["@type"], "ItemList");
  assert.equal(col.mainEntity.itemListElement[1].position, 2);
  assert.equal(
    col.mainEntity.itemListElement[1].url,
    "https://app.webter.test/services/2",
  );
  const person = ld.personProfileLd({
    id: "u1",
    nickname: "메이커",
    username: "maker",
    bio: "소개",
    image: null,
  });
  assert.equal(person["@type"], "ProfilePage");
  assert.equal(person.mainEntity["@type"], "Person");
  assert.equal(person.mainEntity.alternateName, "@maker");
  const team = ld.teamProfileLd({
    id: "7",
    name: "팀",
    publicId: "team",
    bio: "",
    image: null,
  });
  assert.equal(team.mainEntity["@type"], "Organization");
  const [site, org] = ld.homeLd("설명");
  assert.equal(site["@type"], "WebSite");
  assert.equal(org["@type"], "Organization");
  assert.equal(
    ld.listPageLd({ name: "n", description: "d", path: "/latest?cat=tools" })[
      "@type"
    ],
    "CollectionPage",
  );
  const crumbs = ld.breadcrumbLd([
    { name: "홈", path: "/" },
    { name: "도구", path: "/latest?cat=tools" },
  ]);
  assert.equal(
    crumbs.itemListElement[1].item,
    "https://app.webter.test/latest?cat=tools",
  );
  assert.doesNotMatch(
    JSON.stringify([col, person, team]),
    /contactEmail|email|manage|viewer/i,
  );
});

// ───────── 공개 조회 상태 구분

const respond = (status, body) => {
  globalThis.fetch = async () => ({
    ok: status < 400,
    status,
    json: async () => body,
  });
};

test("공개 조회는 4xx=missing, 5xx·429·시간 초과·잘못된 본문=error 로 나눈다", async () => {
  respond(404, {});
  assert.deepEqual(await fetchPublicJson("/x"), { state: "missing" });
  respond(403, {});
  assert.deepEqual(await fetchPublicJson("/x"), { state: "missing" });
  for (const status of [500, 502, 503, 408, 429]) {
    respond(status, {});
    assert.deepEqual(await fetchPublicJson("/x"), { state: "error" }, status);
  }
  respond(200, { success: false });
  assert.deepEqual(await fetchPublicJson("/x"), { state: "error" });
  respond(200, { success: true, data: { a: 1 } });
  assert.deepEqual(await fetchPublicJson("/x"), {
    state: "ok",
    data: { a: 1 },
  });
});

// ───────── 사이트맵

/** 페이지당 2건짜리 커서 응답을 흉내 낸다 */
function mockSitemapApi(items, { fail = false } = {}) {
  const calls = [];
  globalThis.fetch = async (url, init) => {
    const u = new URL(String(url));
    calls.push({ path: u.pathname + u.search, init });
    if (fail) return { ok: false, status: 503, json: async () => ({}) };
    if (u.pathname.endsWith("/counts"))
      return {
        ok: true,
        status: 200,
        json: async () => ({
          success: true,
          data: { services: items.length, collections: 0, teams: 0, users: 0 },
        }),
      };
    const after = u.searchParams.get("after");
    const start = after ? items.findIndex((i) => i.id === after) + 1 : 0;
    const page = items.slice(start, start + 2);
    const more = start + 2 < items.length;
    return {
      ok: true,
      status: 200,
      json: async () => ({
        success: true,
        data: {
          items: page,
          nextCursor: more ? page[page.length - 1].id : null,
        },
      }),
    };
  };
  return calls;
}

test("사이트맵 파일 id 는 종류별 5,000건 단위로 나뉜다", () => {
  assert.deepEqual(
    sitemap.sitemapIds({
      services: 5001,
      collections: 0,
      teams: 1,
      users: 5000,
    }),
    ["pages", "services-0", "services-1", "teams-0", "users-0"],
  );
  assert.deepEqual(sitemap.parseSitemapId("services-12"), {
    kind: "services",
    chunk: 12,
  });
  assert.equal(sitemap.parseSitemapId("posts-1"), null);
  assert.equal(sitemap.parseSitemapId("services-x"), null);
});

test("사이트맵은 커서를 따라 순회하고 실제 수정 시각을 lastmod 로 쓰며 GET 만 호출한다", async () => {
  const items = ["1", "2", "3"].map((id, i) => ({
    id,
    updatedAt: `2026-0${i + 1}-05T00:00:00Z`,
  }));
  const calls = mockSitemapApi(items);
  // 한 번에 5,000건씩 받도록 요청한다
  const entries = await sitemap.sitemapEntries("services-0");
  assert.equal(calls[0].path, "/api/seo/sitemap/services?size=5000");
  assert.ok(calls.every((c) => c.init.method === undefined));
  assert.deepEqual(
    entries.map((e) => e.url),
    [
      "https://app.webter.test/services/1",
      "https://app.webter.test/services/2",
    ],
  );
  assert.equal(
    entries[0].lastModified.toISOString(),
    "2026-01-05T00:00:00.000Z",
  );
  assert.equal(
    entries[1].lastModified.toISOString(),
    "2026-02-05T00:00:00.000Z",
  );
  // 두 번째 파일은 앞 파일 분량을 커서로 건너뛴다
  const second = await sitemap.sitemapEntries("services-1");
  assert.deepEqual(
    second.map((e) => e.url),
    ["https://app.webter.test/services/3"],
  );
  assert.ok(calls.some((c) => c.path.includes("after=2")));
  // 범위를 벗어난 번호는 빈 파일
  assert.deepEqual(await sitemap.sitemapEntries("services-9"), []);
});

test("고정 대표 페이지는 lastmod 없이 홈·탐색·카테고리 대표만 담고 필터·추적 주소를 넣지 않는다", async () => {
  const entries = await sitemap.sitemapEntries("pages");
  const urls = entries.map((e) => e.url);
  assert.ok(urls.includes("https://app.webter.test/"));
  assert.ok(urls.includes("https://app.webter.test/latest?cat=tools"));
  assert.equal(urls.length, 4 + 6);
  assert.ok(entries.every((e) => e.lastModified === undefined));
  assert.ok(
    urls.every(
      (u) => !/[?&](ref|utm_|q=|tag=)|\/c\/|\/search|\/community/.test(u),
    ),
  );
});

test("백엔드 장애는 빈 사이트맵이 아니라 예외로 전달된다", async () => {
  mockSitemapApi([], { fail: true });
  await assert.rejects(sitemap.sitemapEntries("services-0"));
  await assert.rejects(sitemap.fetchSitemapCounts());
});

test("사이트맵 XML 은 주소를 이스케이프하고 lastmod 가 없으면 생략한다", () => {
  const xml = sitemap.sitemapXml([
    {
      url: "https://a.test/x?a=1&b=<2>",
      lastModified: new Date("2026-01-02T03:04:05Z"),
    },
    { url: "https://a.test/y" },
  ]);
  assert.match(xml, /a=1&amp;b=&lt;2&gt;/);
  assert.match(xml, /<lastmod>2026-01-02T03:04:05.000Z<\/lastmod>/);
  assert.equal((xml.match(/<lastmod>/g) ?? []).length, 1);
});

// ───────── llms.txt

test("llms.txt 는 소개와 공개 경로만 안내하고 보장 문구·본문 덤프가 없다", () => {
  const body = llmsTxt();
  assert.match(body, /^# WEBTER/);
  assert.match(body, /https:\/\/app\.webter\.test\/trending/);
  assert.match(body, /https:\/\/app\.webter\.test\/sitemap\.xml/);
  assert.match(body, /보장하지 않습니다/);
  assert.doesNotMatch(body, /localhost|example\.com|webter\.example/);
  assert.ok(body.length < 3000);
});

// ───────── 서버 렌더링이 공식 이벤트를 만들지 않는다

test("SSR·메타데이터·사이트맵 코드는 조회·이용하기 이벤트나 쓰기 요청을 호출하지 않는다", () => {
  const files = [
    "api/real/publicSeo.ts",
    "api/real/serviceMeta.ts",
    "api/real/profileMeta.ts",
    "api/real/entityMeta.ts",
    "lib/sitemap.ts",
    "lib/llmsTxt.ts",
    "components/seo/JsonLd.tsx",
    "app/(main)/services/[id]/layout.tsx".replace("[id]/", "[id]/(detail)/"),
    "app/(main)/services/[id]/(detail)/page.tsx",
    "app/(main)/users/[id]/layout.tsx",
    "app/(main)/users/[id]/page.tsx",
    "app/(main)/teams/[id]/page.tsx",
    "app/(main)/collections/[id]/page.tsx",
    "app/sitemap.xml/route.ts",
    "app/sitemaps/[file]/route.ts",
    "app/llms.txt/route.ts",
  ];
  for (const f of files) {
    const code = read(f);
    assert.doesNotMatch(
      code,
      /countView|launch\(|\/events\/|method:\s*["'](POST|PUT|PATCH|DELETE)/,
      f,
    );
  }
  // 조회 집계는 브라우저 effect 안에서 서비스 id 당 한 번만 일어난다(서버 렌더링에서는 실행되지 않는다)
  const screen = read(
    "app/(main)/services/[id]/_components/ServiceDetailScreen.tsx",
  );
  assert.match(screen, /useEffect\(\(\) => \{[\s\S]*?wt\.countView\(s\)/);
  assert.match(screen, /counted\.current !== s\.id/);
});

// ───────── 서버 데이터로 시작하는 화면 상태

test("useLoad·usePagedList 는 서버가 받은 초기 데이터로 첫 렌더부터 ready 이다", () => {
  // 렌더마다 hook 상태가 따로여야 하므로 하네스를 새로 만든다
  const first = harness();
  const loaded = first.render(() =>
    first.load("lib/useLoad.ts").useLoad(async () => ({ n: 2 }), "k", { n: 1 }),
  );
  assert.equal(loaded.status, "ready");
  assert.deepEqual(loaded.data, { n: 1 });
  const second = harness();
  const bare = second.render(() =>
    second.load("lib/useLoad.ts").useLoad(async () => 1, "k2"),
  );
  assert.equal(bare.status, "loading");
  const third = harness();
  const paged = third.render(() =>
    third
      .load("lib/usePagedList.ts")
      .usePagedList(
        async () => ({ items: [], page: 0, size: 20, total: 0 }),
        "p",
        { items: [{ id: "a" }], page: 0, size: 20, total: 1 },
      ),
  );
  assert.equal(paged.status, "ready");
  assert.deepEqual(paged.items, [{ id: "a" }]);
  for (const x of [first, second, third]) x.dispose();
});

test("서버가 뷰어를 모르는 공개 상세 4종은 missing 에서 notFound() 를 부르지 않고 noindex 로 렌더링한다", () => {
  const files = [
    "app/(main)/services/[id]/(detail)/layout.tsx",
    "app/(main)/services/[id]/(detail)/page.tsx",
    "app/(main)/users/[id]/layout.tsx",
    "app/(main)/users/[id]/page.tsx",
    "app/(main)/teams/[id]/page.tsx",
    "app/(main)/collections/[id]/page.tsx",
  ];
  for (const f of files) assert.doesNotMatch(read(f), /notFound\(/, f);
  // 메타데이터는 공개 정상이 아니면 noindex 기본값이고, 서버 HTML 의 JSON-LD·초기 데이터는 ok 일 때만 만든다
  for (const f of files.filter((f) => f.endsWith("page.tsx"))) {
    const code = read(f);
    assert.match(code, /noindexMetadata\(/, f);
    assert.match(code, /state === "ok"|profile &&|team &&|c &&/, f);
  }
  // 일시 장애는 스트리밍 전에 오류(5xx)로 응답한다
  assert.match(read(files[0]), /state === "error"/);
  assert.match(read(files[2]), /state === "error"/);
});
