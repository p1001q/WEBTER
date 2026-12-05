import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_SITE_URL = "https://app.webter.test";
process.env.NEXT_PUBLIC_VERCEL_ENV = "production";
delete process.env.SITE_NOINDEX;
const h = harness();
const { fetchPublicService, serviceMetadata } = h.load(
  "api/real/serviceMeta.ts",
);

const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});

const serve = (status, data) => {
  const calls = [];
  globalThis.fetch = async (url, init) => {
    calls.push({ url: String(url), init });
    return {
      ok: status < 400,
      status,
      json: async () => ({ success: status < 400, data }),
    };
  };
  return calls;
};

const pub = {
  id: "12",
  name: "타이머",
  tagline: "집중 시간을 재요",
  thumbnailUrl: "https://cdn.test/t.png",
  iconUrl: "https://cdn.test/i.png",
  visibility: "PUBLIC",
  availability: "AVAILABLE",
};

test("공개 서비스를 로그인 없이 읽고 요청 간 데이터 캐시를 쓰지 않는다", async () => {
  const calls = serve(200, pub);
  const r = await fetchPublicService("12");
  assert.equal(r.state, "ok");
  assert.equal(r.data.name, "타이머");
  assert.equal(calls[0].url, "http://be.test/api/services/12");
  assert.equal(calls[0].init.cache, "no-store");
  assert.equal(calls[0].init.next, undefined);
  assert.equal(calls[0].init.credentials, undefined);
  assert.equal(calls[0].init.headers, undefined);
});

test("비공개·제재·삭제(404)와 숫자가 아닌 id 는 missing, 일시 장애는 error 로 구분한다", async () => {
  serve(200, { ...pub, visibility: "TEMP_HIDDEN" });
  assert.equal((await fetchPublicService("12")).state, "missing");
  serve(404, null);
  assert.equal((await fetchPublicService("12")).state, "missing");
  serve(503, null);
  assert.equal((await fetchPublicService("12")).state, "error");
  serve(429, null);
  assert.equal((await fetchPublicService("12")).state, "error");
  const calls = serve(200, pub);
  assert.equal((await fetchPublicService("12/../auth")).state, "missing");
  assert.equal(calls.length, 0);
  globalThis.fetch = async () => {
    throw new Error("down");
  };
  assert.equal((await fetchPublicService("12")).state, "error");
});

test("운영 중지 서비스도 공개 상태면 정상이고 등록된 한 줄 소개를 유지한다", async () => {
  serve(200, { ...pub, availability: "UNAVAILABLE" });
  const r = await fetchPublicService("12");
  assert.equal(r.state, "ok");
  const m = serviceMetadata(r.data);
  assert.equal(m.description, pub.tagline);
  assert.equal(m.robots.index, true);
});

test("제목·canonical·OG·트위터 카드에 이름·소개·이미지를 담고 브랜드 접미사가 겹치지 않는다", () => {
  const m = serviceMetadata(pub);
  assert.deepEqual(m.title, { absolute: "타이머 | 웹터" });
  assert.equal(m.description, "집중 시간을 재요");
  assert.equal(m.alternates.canonical, "/services/12");
  assert.equal(m.openGraph.title, "타이머 | 웹터");
  assert.equal(m.twitter.title, "타이머 | 웹터");
  assert.deepEqual(m.openGraph.images, [{ url: "https://cdn.test/t.png" }]);
  assert.equal(m.twitter.card, "summary_large_image");
  assert.deepEqual(serviceMetadata({ ...pub, name: "My WEBTER 도구" }).title, {
    absolute: "My WEBTER 도구 | 웹터",
  });
});

test("이미지가 없으면 기본 공유 이미지를 넣는다", () => {
  const bare = serviceMetadata({
    ...pub,
    thumbnailUrl: null,
    iconUrl: "/local.png",
  });
  assert.equal(bare.openGraph.images[0].url, "/og-default.png");
  assert.deepEqual(bare.twitter.images, ["/og-default.png"]);
});
