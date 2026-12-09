/** All browser traffic is intercepted. app.webter.store below is a simulated origin only. */
import assert from "node:assert/strict";
import { createServer, request as httpRequest } from "node:http";
import { spawn } from "node:child_process";
import { writeFile } from "node:fs/promises";
import { envelope, fixtureData } from "./helpers/analyticsFixture.mjs";

const { chromium } = await import(
  process.env.PLAYWRIGHT_MODULE || "playwright"
);
const ORIGIN = "https://app.webter.store",
  API = "http://127.0.0.1:4399",
  LOCAL = "http://127.0.0.1:4310";
const results = [];
const test = async (name, fn) => {
  await fn();
  results.push({ name, status: "passed" });
  console.log("PASS", name);
};
const fixture = createServer((request, response) => {
  response.setHeader("Content-Type", "application/json");
  response.end(
    JSON.stringify(envelope(fixtureData(new URL(request.url, API).pathname))),
  );
});
await new Promise((ok, fail) => {
  fixture.once("error", fail);
  fixture.listen(4399, "127.0.0.1", ok);
});
const next = spawn(
  process.execPath,
  ["node_modules/next/dist/bin/next", "start", "-p", "4310", "-H", "127.0.0.1"],
  {
    cwd: process.cwd(),
    stdio: ["ignore", "pipe", "pipe"],
    env: {
      ...process.env,
      NEXT_PUBLIC_ANALYTICS_ENABLED: "true",
      NEXT_PUBLIC_GA_MEASUREMENT_ID: "G-0000000000",
      NEXT_PUBLIC_VERCEL_ENV: "production",
      NEXT_PUBLIC_SITE_URL: ORIGIN,
      NEXT_PUBLIC_API_BASE_URL: API,
      API_INTERNAL_BASE_URL: API,
      GOOGLE_SITE_VERIFICATION: "",
      SITE_NOINDEX:
        process.env.ANALYTICS_EXPECT_DISABLED === "true" ? "true" : "false",
      CSP_UPLOAD_ORIGINS: API,
    },
  },
);
let nextLog = "";
next.stdout.on("data", (x) => {
  nextLog += x;
});
next.stderr.on("data", (x) => {
  nextLog += x;
});
let browser;
let debug;
let nativeBfcacheObserved = false;
const mockTag = `(() => {
 const send = args => {
   window.__analyticsCommands ??= []; window.__analyticsCommands.push(args);
   // 실제 gtag.js는 config에 send_page_view:false가 있어도 태그가 불러와질 때 자동 page_view를 하나 보낸다(2026-12-03 실측). 그 동작을 흉내 낸다.
   if (args[0] === "config" && !window.__autoPageView) {
     window.__autoPageView = true;
     send(["event", "page_view", { page_location: location.href }]);
   }
   if (args[0] === "event") fetch("https://www.google-analytics.com/g/collect", { method:"POST", body:JSON.stringify(args) }).catch(() => {});
 };
 const queue = window.dataLayer.slice(); window.dataLayer.length = 0;
 window.gtag = function() { send(Array.from(arguments)); };
 for (const args of queue) send(Array.from(args));
 document.cookie = "_ga=fixture; Path=/; Domain=.webter.store; SameSite=Lax; Secure";
 window.addEventListener("pagehide", () => navigator.sendBeacon("https://www.google-analytics.com/g/collect", "SYNTHETIC_UNLOAD"));
})();`;
async function context({
  mode = "anonymous",
  blockAllStorage = false,
  noBroadcast = false,
  vendorDelay = 0,
  vendorFail = false,
  publicMode = "public",
  host = ORIGIN,
} = {}) {
  const context = await browser.newContext({
    ignoreHTTPSErrors: true,
    serviceWorkers: "block",
  });
  const attempts = [],
    unexpected = [],
    errors = [],
    official = [];
  if (noBroadcast)
    await context.addInitScript(() => {
      Object.defineProperty(window, "BroadcastChannel", {
        value: undefined,
        configurable: true,
      });
    });
  await context.addInitScript(() => {
    window.__pageShowPersisted = false;
    window.addEventListener("pageshow", (event) => {
      window.__pageShowPersisted = event.persisted;
    });
  });
  if (blockAllStorage)
    await context.addInitScript(() => {
      for (const method of ["getItem", "setItem", "removeItem"])
        Storage.prototype[method] = () => {
          throw Error("synthetic storage denial");
        };
      Object.defineProperty(Document.prototype, "cookie", {
        configurable: true,
        get: () => "",
        set: () => {},
      });
    });
  await context.route("**/*", async (route) => {
    const request = route.request(),
      url = new URL(request.url());
    if (url.origin === API) {
      if (url.pathname.includes("/events")) official.push(request.method());
      if (url.pathname === "/api/auth/session") {
        if (mode === "failure")
          return route.fulfill({ status: 503, json: { success: false } });
        if (mode === "pending")
          return route.fulfill({
            json: envelope({
              status: "SIGNUP_PENDING",
              pending: { email: "fixture@example.test" },
              member: null,
            }),
          });
        if (mode === "delayed") await new Promise((r) => setTimeout(r, 500));
        if (mode === "admin")
          return route.fulfill({
            json: envelope({
              status: "MEMBER",
              pending: null,
              member: {
                id: "fixture-admin",
                username: "fixture_admin",
                nickname: "가상 운영진",
                email: null,
                bio: "",
                links: [],
                role: "ADMIN",
                accountStatus: "ACTIVE",
                profileModerated: false,
                interests: [],
              },
            }),
          });
        return route.fulfill({
          json: envelope({ status: "ANONYMOUS", pending: null, member: null }),
        });
      }
      if (url.pathname === "/api/services/123" && publicMode !== "public") {
        if (publicMode === "failure")
          return route.fulfill({ status: 503, json: { success: false } });
        return route.fulfill({
          json: envelope({ id: "123", visibility: "HIDDEN" }),
        });
      }
      return route.fulfill({ json: envelope(fixtureData(url.pathname)) });
    }
    if (url.origin === host || url.origin === LOCAL) {
      try {
        const incoming = request.headers();
        const headers = Object.fromEntries(
          Object.entries(incoming).filter(([key]) => !key.startsWith(":")),
        );
        headers.host = new URL(host).host;
        headers["accept-encoding"] = "identity";
        const result = await new Promise((resolve, reject) => {
          const proxy = httpRequest(
            {
              hostname: "127.0.0.1",
              port: 4310,
              path: url.pathname + url.search,
              method: request.method(),
              headers,
            },
            (response) => {
              const chunks = [];
              response.on("data", (chunk) => chunks.push(chunk));
              response.on("end", () =>
                resolve({
                  status: response.statusCode,
                  headers: response.headers,
                  body: Buffer.concat(chunks),
                }),
              );
            },
          );
          proxy.on("error", reject);
          proxy.end(
            ["GET", "HEAD"].includes(request.method())
              ? undefined
              : request.postDataBuffer(),
          );
        });
        delete result.headers["content-length"];
        delete result.headers["transfer-encoding"];
        if (result.headers.location?.startsWith(LOCAL))
          result.headers.location = result.headers.location.replace(
            LOCAL,
            host,
          );
        return route.fulfill(result);
      } catch {
        return route.abort();
      }
    }
    if (
      /googletagmanager\.com$|google-analytics\.com$|clarity\.ms$/.test(
        url.hostname,
      )
    ) {
      attempts.push({
        provider: url.hostname.includes("clarity") ? "clarity" : "ga",
        kind: url.hostname.includes("googletagmanager") ? "script" : "collect",
        body: request.postData() || "",
        frame: request.frame().url(),
      });
      if (url.hostname.includes("googletagmanager")) {
        if (vendorDelay) await new Promise((r) => setTimeout(r, vendorDelay));
        if (vendorFail) return route.abort();
        return route.fulfill({
          contentType: "application/javascript",
          body: mockTag,
        });
      }
      // Count the attempted send, then abort. No request reaches a vendor/account.
      return route.abort();
    }
    if (url.protocol === "data:" || url.protocol === "blob:")
      return route.continue();
    unexpected.push(url.hostname);
    return route.abort();
  });
  const page = await context.newPage();
  page.on("pageerror", (error) => errors.push(error.message));
  page.on("console", (message) => {
    if (message.type() === "error") errors.push(message.text());
  });
  page.on("response", (response) => {
    if (response.url().includes("/analytics/ga-frame"))
      errors.push("frame-status:" + response.status());
  });
  const open = async (path = "/") => {
    await page.goto(host + path);
    await page.getByRole("heading", { name: "선택적 이용 분석" }).waitFor({
      state:
        ["anonymous", "delayed"].includes(mode) && host === ORIGIN
          ? "visible"
          : "hidden",
    });
  };
  const allow = async () => {
    await page.getByRole("button", { name: "허용", exact: true }).click();
  };
  const revoke = async () => {
    await page.getByRole("button", { name: "분석 설정", exact: true }).click();
    await page.getByRole("button", { name: "거부", exact: true }).click();
    await page.waitForFunction(
      () => !document.querySelector("#webter-analytics-frame"),
    );
  };
  debug = {
    context,
    page,
    attempts,
    unexpected,
    errors,
    official,
    open,
    allow,
    revoke,
  };
  return debug;
}
try {
  for (let n = 0; n < 100; n++) {
    try {
      if ((await fetch(LOCAL + "/robots.txt")).ok) break;
    } catch {}
    if (next.exitCode != null)
      throw Error("Next start failed: " + nextLog.slice(-1000));
    await new Promise((r) => setTimeout(r, 100));
  }
  browser = await chromium.launch({
    headless: true,
    executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE || undefined,
  });
  if (process.env.ANALYTICS_TEST_CLARITY === "true") {
    await test("Clarity 실제 SDK: 동의 전 전송 0, 동의 후 마스킹한 공개 화면만 전송", async () => {
      const b = await context();
      await b.open();
      await b.page.waitForTimeout(1200);
      assert.equal(b.attempts.length, 0);
      await b.allow();
      await b.page.waitForFunction(() =>
        document.querySelector("#webter-analytics-frame"),
      );
      for (
        let n = 0;
        n < 100 && !b.attempts.some((x) => x.provider === "clarity");
        n++
      )
        await b.page.waitForTimeout(100);
      const clarity = b.attempts.filter((x) => x.provider === "clarity");
      assert.ok(clarity.length > 0, "실제 SDK에서 수집 콜백이 호출되어야 한다");
      assert.doesNotMatch(
        JSON.stringify(clarity),
        /SYNTHETIC_PRIVATE_TITLE|fixture@example|\/users\/private/,
      );
      assert.equal(b.unexpected.length, 0);
      await b.revoke();
      const before = b.attempts.length;
      await b.page.evaluate(() =>
        window.scrollTo(0, document.body.scrollHeight),
      );
      await b.page.waitForTimeout(1500);
      assert.equal(
        b.attempts.length,
        before,
        "철회 이후에는 종료 flush도 전송하지 않는다",
      );
      await b.context.close();
    });
    await test("Clarity 실제 SDK: 공개 탐색에서 서비스 상세로 이동하면 녹화 전송 중단", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      for (
        let n = 0;
        n < 100 && !b.attempts.some((x) => x.provider === "clarity");
        n++
      )
        await b.page.waitForTimeout(100);
      assert.ok(b.attempts.some((x) => x.provider === "clarity"));
      await b.page.locator('a[href="/services/123"]').first().click();
      await b.page.waitForURL("**/services/123");
      const before = b.attempts.filter((x) => x.provider === "clarity").length;
      await b.page.waitForTimeout(1500);
      assert.equal(
        b.attempts.filter((x) => x.provider === "clarity").length,
        before,
      );
      assert.doesNotMatch(
        JSON.stringify(b.attempts.filter((x) => x.provider === "clarity")),
        /SYNTHETIC_PRIVATE_TITLE/,
      );
      await b.context.close();
    });
    for (const path of ["/?q=SYNTHETIC_PRIVATE", "/services/123"]) {
      await test(`Clarity 실제 SDK: 쿼리·상세 페이지에서 녹화하지 않는다 ${path}`, async () => {
        const b = await context();
        await b.open(path);
        await b.allow();
        await b.page.waitForTimeout(1500);
        assert.equal(
          b.attempts.filter((x) => x.provider === "clarity").length,
          0,
        );
        await b.context.close();
      });
    }
    await test("관리자 계정은 두 외부 분석 모두 시작하지 않는다", async () => {
      const b = await context({ mode: "admin" });
      await b.open();
      await b.page.waitForTimeout(1200);
      assert.equal(b.attempts.length, 0);
      await b.context.close();
    });
  } else if (process.env.ANALYTICS_EXPECT_DISABLED === "true") {
    await test("실제 Preview 빌드: 운영 origin 모사에서도 수집 0, noindex·robots·빈 sitemap·프레임 404", async () => {
      const b = await context();
      await b.page.goto(ORIGIN);
      await b.page.waitForTimeout(200);
      assert.equal(await b.page.locator("#webter-analytics-frame").count(), 0);
      assert.equal(
        await b.page.getByRole("button", { name: "허용", exact: true }).count(),
        0,
      );
      assert.match(
        await b.page.locator('meta[name="robots"]').getAttribute("content"),
        /noindex/,
      );
      const state = await b.page.evaluate(async () => {
        const robots = await fetch("/robots.txt").then((x) => x.text());
        const sitemap = await fetch("/sitemap.xml").then((x) => x.text());
        const frame = await fetch("/analytics/ga-frame");
        const missing = await fetch("/analytics/ga-frame/other");
        return {
          robots,
          sitemap,
          frameStatus: frame.status,
          missingCsp: missing.headers.get("content-security-policy"),
        };
      });
      assert.match(state.robots, /Disallow: \//);
      assert.doesNotMatch(state.sitemap, /<url>/);
      assert.equal(state.frameStatus, 404);
      assert.ok(state.missingCsp);
      assert.equal(b.attempts.length, 0);
      assert.equal(b.unexpected.length, 0);
      await b.context.close();
    });
  } else {
    await test("미선택·거부: vendor 요청 0, 서비스 화면 이용 가능", async () => {
      const b = await context();
      await b.page.setViewportSize({ width: 390, height: 844 });
      await b.open();
      if (process.env.ANALYTICS_SCREENSHOT)
        await b.page.screenshot({ path: process.env.ANALYTICS_SCREENSHOT });
      assert.equal(b.attempts.length, 0);
      await b.page.getByRole("button", { name: "거부", exact: true }).click();
      await b.page.locator('a[href="/services/123"]').first().click();
      await b.page.waitForURL("**/services/123");
      assert.equal(b.attempts.length, 0);
      await b.context.close();
    });
    await test("명시적 허용: 자식 프레임에서만 수동 page_view, 원문 메타데이터/UTM 제외", async () => {
      const b = await context();
      await b.open("/?utm_source=SYNTHETIC_PRIVATE#SYNTHETIC_TOKEN");
      await b.allow();
      await b.page.waitForFunction(() =>
        document
          .querySelector("#webter-analytics-frame")
          ?.contentWindow?.__analyticsCommands?.some(
            (x) => x[1] === "page_view",
          ),
      );
      const commands = await b.page
        .locator("#webter-analytics-frame")
        .evaluate((frame) => frame.contentWindow.__analyticsCommands);
      assert.equal(
        commands.filter((x) => x[0] === "event" && x[1] === "page_view").length,
        1,
      );
      assert.doesNotMatch(
        JSON.stringify(commands),
        /SYNTHETIC|utm_|fixture-owner/,
      );
      assert.equal(
        await b.page.evaluate(() => typeof window.gtag),
        "undefined",
      );
      assert.equal(b.unexpected.length, 0);
      await b.revoke();
      await b.context.close();
    });
    await test("철회: 분석 쿠키만 삭제, SESSION 유지, unload/대기 이벤트 전송 차단", async () => {
      const b = await context();
      await b.open();
      await b.context.addCookies([
        {
          name: "SESSION",
          value: "fixture",
          domain: "app.webter.store",
          path: "/",
          secure: true,
        },
      ]);
      await b.allow();
      await b.page.waitForFunction(() => document.cookie.includes("_ga="));
      await b.revoke();
      const before = b.attempts.length;
      await b.page.waitForTimeout(150);
      assert.equal(b.attempts.length, before);
      assert.ok(b.attempts.every((x) => !x.body.includes("SYNTHETIC_UNLOAD")));
      const jar = await b.context.cookies();
      assert.ok(jar.some((x) => x.name === "SESSION"));
      assert.ok(!jar.some((x) => x.name === "_ga"));
      await b.page.reload();
      await b.page.waitForTimeout(100);
      assert.equal(b.attempts.length, before);
      await b.context.close();
    });
    await test("모든 저장 실패+옛 granted: 재방문·새로고침 후 수집 재개 없음", async () => {
      const b = await context();
      await b.open();
      await b.page.evaluate(() =>
        localStorage.setItem("webter.analytics-consent.v1", "granted"),
      );
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.page.evaluate(() =>
        localStorage.setItem("webter.analytics-consent.v1", "granted"),
      );
      await b.context.addInitScript(() => {
        for (const m of ["getItem", "setItem", "removeItem"])
          Storage.prototype[m] = () => {
            throw Error("blocked");
          };
      });
      await b.page.evaluate(() => {
        for (const m of ["setItem", "removeItem"])
          Storage.prototype[m] = () => {
            throw Error("blocked");
          };
        Object.defineProperty(Document.prototype, "cookie", {
          get: () => "",
          set: () => {},
        });
      });
      await b.revoke();
      const before = b.attempts.length;
      await b.page.reload();
      await b.allow();
      await b.page.waitForTimeout(100);
      assert.equal(b.attempts.length, before);
      assert.equal(await b.page.locator("#webter-analytics-frame").count(), 0);
      await b.context.close();
    });
    await test("다중 탭: 한 탭 철회가 다른 탭 프레임을 제거", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      const second = await b.context.newPage();
      await second.goto(ORIGIN);
      await second.getByRole("button", { name: "허용", exact: true }).click();
      await second.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.revoke();
      await second.waitForFunction(
        () => !document.querySelector("#webter-analytics-frame"),
      );
      await b.context.close();
    });
    await test("BroadcastChannel 미지원: storage 이벤트로 다른 탭 철회 반영", async () => {
      const b = await context({ noBroadcast: true });
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      const other = await b.context.newPage();
      await other.goto(ORIGIN);
      await other.getByRole("button", { name: "허용", exact: true }).click();
      await other.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.revoke();
      await other.waitForFunction(
        () => !document.querySelector("#webter-analytics-frame"),
      );
      await b.context.close();
    });
    await test("철회 저장 실패: BroadcastChannel로 다른 탭의 수집도 중단", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      const other = await b.context.newPage();
      await other.goto(ORIGIN);
      await other.getByRole("button", { name: "허용", exact: true }).click();
      await other.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.page.evaluate(() => {
        Storage.prototype.setItem = Storage.prototype.removeItem = () => {
          throw Error("blocked");
        };
      });
      await b.revoke();
      await other.waitForFunction(
        () => !document.querySelector("#webter-analytics-frame"),
      );
      await b.context.close();
    });
    await test("실제 문서 뒤로/앞으로: 새 문서에서는 과거 허용을 자동 복원하지 않음", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.page.goto(ORIGIN + "/privacy");
      await b.page.goBack();
      await b.page.getByRole("button", { name: "허용", exact: true }).waitFor();
      nativeBfcacheObserved = await b.page.evaluate(
        () => window.__pageShowPersisted,
      );
      assert.equal(await b.page.locator("#webter-analytics-frame").count(), 0);
      await b.page.goForward();
      assert.equal(await b.page.locator("#webter-analytics-frame").count(), 0);
      await b.context.close();
    });
    for (const mode of ["failure", "admin", "pending"])
      await test(`세션 ${mode}: 수집 차단`, async () => {
        const b = await context({ mode });
        await b.open();
        await b.page.waitForTimeout(150);
        assert.equal(b.attempts.length, 0);
        await b.context.close();
      });
    await test("세션 확인 지연: 확인 전에는 허용 UI와 vendor 로딩 없음", async () => {
      const b = await context({ mode: "delayed" });
      await b.page.goto(ORIGIN);
      assert.equal(b.attempts.length, 0);
      await b.page.getByRole("button", { name: "허용", exact: true }).waitFor();
      await b.context.close();
    });
    await test("공개→알 수 없는 비공개 상세: 이전 프레임 제거, History 뒤로/앞으로도 URL 누출 없음", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.page.evaluate(() =>
        history.pushState(null, "", "/services/627?token=SYNTHETIC_PRIVATE"),
      );
      assert.equal(await b.page.locator("#webter-analytics-frame").count(), 0);
      const before = b.attempts.length;
      await b.page.goBack();
      await b.page.goForward();
      await b.page.waitForTimeout(150);
      assert.doesNotMatch(
        JSON.stringify(b.attempts.slice(before)),
        /SYNTHETIC_PRIVATE/,
      );
      await b.context.close();
    });
    await test("bfcache persisted 수명 이벤트: 재확인 전 프레임 제거", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.page.evaluate(() =>
        window.dispatchEvent(
          new PageTransitionEvent("pageshow", { persisted: true }),
        ),
      );
      assert.equal(await b.page.locator("#webter-analytics-frame").count(), 0);
      await b.context.close();
    });
    await test("민감 제목/referrer 상세: Clarity 0, GA는 ID 없는 분류 URL만 사용, 기존 VIEW 요청 유지", async () => {
      const b = await context();
      await b.page.goto(ORIGIN + "/services/123", {
        referer: ORIGIN + "/users/SYNTHETIC_PRIVATE",
      });
      await b.allow();
      await b.page.waitForFunction(() =>
        document
          .querySelector("#webter-analytics-frame")
          ?.contentWindow?.__analyticsCommands?.some(
            (x) => x[1] === "service_detail_viewed",
          ),
      );
      assert.ok((await b.page.title()).includes("SYNTHETIC_PRIVATE_TITLE"));
      const commands = await b.page
        .locator("#webter-analytics-frame")
        .evaluate((f) => f.contentWindow.__analyticsCommands);
      assert.doesNotMatch(JSON.stringify(commands), /SYNTHETIC|\/123/);
      assert.ok(b.official.length >= 1);
      await b.context.close();
    });
    for (const publicMode of ["failure", "private"])
      await test(`이전 목록이 공개여도 최신 상세 확인 ${publicMode}이면 차단`, async () => {
        const b = await context({ publicMode });
        await b.page.goto(ORIGIN + "/services/123");
        await b.page.waitForTimeout(250);
        assert.equal(
          await b.page
            .getByRole("button", { name: "허용", exact: true })
            .count(),
          0,
        );
        assert.equal(b.attempts.length, 0);
        await b.context.close();
      });
    await test("SPA 공개 상세: 동의를 유지하되 새 공개 확인 뒤 상세 이벤트와 페이지 조회 각 한 건", async () => {
      const b = await context();
      await b.open();
      await b.allow();
      await b.page.locator('a[href="/services/123"]').first().click();
      await b.page.waitForURL("**/services/123");
      await b.page.waitForFunction(() =>
        document
          .querySelector("#webter-analytics-frame")
          ?.contentWindow?.__analyticsCommands?.some(
            (x) => x[1] === "service_detail_viewed",
          ),
      );
      const commands = await b.page
        .locator("#webter-analytics-frame")
        .evaluate((f) => f.contentWindow.__analyticsCommands);
      assert.equal(commands.filter((x) => x[1] === "page_view").length, 1);
      assert.equal(
        commands.filter((x) => x[1] === "service_detail_viewed").length,
        1,
      );
      await b.context.close();
    });
    await test("지연 vendor 로딩 중 철회: 해제 뒤 요청/초기화 재개 없음", async () => {
      const b = await context({ vendorDelay: 300 });
      await b.open();
      await b.allow();
      await b.page.waitForSelector("#webter-analytics-frame", {
        state: "attached",
      });
      await b.revoke();
      await b.page.waitForTimeout(450);
      assert.equal(b.attempts.filter((x) => x.kind === "collect").length, 0);
      await b.context.close();
    });
    await test("도구 장애: 기본 탐색과 상세 조회는 계속 동작", async () => {
      const b = await context({ vendorFail: true });
      await b.open();
      await b.allow();
      await b.page.locator('a[href="/services/123"]').first().click();
      await b.page.waitForURL("**/services/123");
      assert.ok((await b.page.title()).includes("SYNTHETIC_PRIVATE_TITLE"));
      await b.context.close();
    });
    await test("localhost·QA host: 운영 설정을 모사해도 vendor 로딩 없음", async () => {
      for (const host of [LOCAL, "https://qa.webter.store"]) {
        const b = await context({ host });
        await b.page.goto(host);
        await b.page.waitForTimeout(150);
        // An opt-in on an unsupported host must still fail the runtime host gate.
        const allow = b.page.getByRole("button", { name: "허용", exact: true });
        if (await allow.count()) await allow.click();
        assert.equal(b.attempts.length, 0);
        await b.context.close();
      }
    });
  }
  const report = {
    browser: browser.version(),
    vendor:
      "mock script only; every vendor request intercepted; no external transmission",
    tests: results,
    nativeBfcache: {
      nativeRestorationObserved: nativeBfcacheObserved,
      lifecycleEventAlsoTested: true,
    },
  };
  await writeFile(
    process.env.ANALYTICS_BROWSER_REPORT ||
      "/private/tmp/webter-p06-browser-results.json",
    JSON.stringify(report, null, 2) + "\n",
  );
  console.log(`Browser scenarios: ${results.length} passed`);
} catch (error) {
  console.error(error.message);
  if (debug)
    console.error(
      JSON.stringify(
        {
          attempts: debug.attempts,
          errors: debug.errors,
          unexpected: debug.unexpected,
          frames: debug.page.frames().map((f) => f.url()),
          frameCount: await debug.page
            .locator("#webter-analytics-frame")
            .count(),
        },
        null,
        2,
      ),
    );
  process.exitCode = 1;
} finally {
  await browser?.close();
  next.kill("SIGTERM");
  await new Promise((ok) => fixture.close(ok));
}
