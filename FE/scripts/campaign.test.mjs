import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import QRCode from "qrcode";
import jsQR from "jsqr";
import { harness } from "./helpers/uiHarness.mjs";

process.env.API_INTERNAL_BASE_URL = "http://be.test";
process.env.NEXT_PUBLIC_API_BASE_URL = "http://be.test";
const h = harness();
const { shareUrl, readCampaignRef } = h.load("domain/shareTarget.ts");
const { safeInternalPath, resolveShortLink } = h.load("api/real/shortLink.ts");
const { promoLayout, wrapLines } = h.load("lib/promoImage.ts");

const realFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = realFetch;
});
const serve = (data, ok = true) => {
  const calls = [];
  globalThis.fetch = async (url) => {
    calls.push(String(url));
    return { ok, json: async () => ({ success: ok, data }) };
  };
  return calls;
};

test("재공유 주소는 처음 발급된 캠페인 ID 를 유지하고 잘못된 값은 붙이지 않는다", () => {
  assert.equal(
    shareUrl("https://w.test", "/services/3", "link", 12),
    "https://w.test/services/3?ref=share&cid=12",
  );
  assert.equal(
    shareUrl("https://w.test", "/services/3?v=a", "qr", 12),
    "https://w.test/services/3?v=a&ref=qr&cid=12",
  );
  assert.equal(
    shareUrl("https://w.test", "/services/3", "link", null),
    "https://w.test/services/3?ref=share",
  );
  assert.equal(
    shareUrl("https://w.test", "/services/3", "link", 0),
    "https://w.test/services/3?ref=share",
  );
  assert.equal(
    shareUrl("https://w.test", "/services/3", "link", -5),
    "https://w.test/services/3?ref=share",
  );
});

test("캠페인 주소 읽기: 유효한 ref 와 숫자 cid 가 모두 있을 때만, 경로는 ref 로 정한다", () => {
  assert.deepEqual(readCampaignRef("?ref=qr&cid=5"), { id: 5, path: "qr" });
  assert.deepEqual(readCampaignRef("?ref=share&cid=5"), {
    id: 5,
    path: "link",
  });
  assert.deepEqual(readCampaignRef("?ref=native_share&cid=9"), {
    id: 9,
    path: "link",
  });
  assert.equal(readCampaignRef("?cid=5"), null);
  assert.equal(readCampaignRef("?ref=evil&cid=5"), null);
  assert.equal(readCampaignRef("?ref=qr&cid=abc"), null);
  assert.equal(readCampaignRef("?ref=qr&cid=0"), null);
  assert.equal(readCampaignRef("?ref=qr&cid=1e3"), null);
  assert.equal(readCampaignRef("?ref=qr&cid=1234567890123456"), null);
  assert.equal(readCampaignRef(""), null);
});

test("이동 경로는 서버가 만든 WEBTER 내부 상세 경로만 허용한다(Open Redirect 방어)", () => {
  assert.equal(safeInternalPath("/services/12?ref=share"), true);
  assert.equal(safeInternalPath("/collections/7?ref=qr&cid=5"), true);
  assert.equal(
    safeInternalPath("/users/0a1b2c3d-0000-4000-8000-000000000000?ref=share"),
    true,
  );
  assert.equal(safeInternalPath("/teams/3?ref=share"), true);
  for (const bad of [
    "//evil.example/services/1?ref=share",
    "https://evil.example",
    "/\\evil.example",
    "/services/1/../../admin?ref=share",
    "/services/1?ref=share&next=https://evil.example",
    "/admin?ref=share",
    "/services/1",
    "/services/1?ref=evil",
    "javascript:alert(1)",
    "",
    null,
    undefined,
    42,
  ])
    assert.equal(safeInternalPath(bad), false, String(bad));
});

test("단축 링크 해석: 형식이 틀린 코드는 서버에 묻지 않고, 비정상 응답·외부 경로는 이용 불가", async () => {
  const calls = serve({ status: "OK", path: "/services/1?ref=share" });
  for (const code of ["", "short", "A".repeat(10), "../etc", "a b c d e f"])
    assert.equal((await resolveShortLink(code)).status, "UNAVAILABLE");
  assert.equal(calls.length, 0);

  const ok = await resolveShortLink("abcdefghjk");
  assert.deepEqual(ok, { status: "OK", path: "/services/1?ref=share" });
  assert.equal(calls[0], "http://be.test/api/short-links/abcdefghjk/resolve");

  serve({ status: "OK", path: "https://evil.example/" });
  assert.equal((await resolveShortLink("abcdefghjk")).status, "UNAVAILABLE");
  serve({ status: "OK", path: "//evil.example" });
  assert.equal((await resolveShortLink("abcdefghjk")).path, null);
  serve({ status: "HACKED", path: "/services/1?ref=share" });
  assert.equal((await resolveShortLink("abcdefghjk")).status, "UNAVAILABLE");
  serve({ status: "ENDED", path: "/services/1?ref=share" });
  assert.deepEqual(await resolveShortLink("abcdefghjk"), {
    status: "ENDED",
    path: null,
  });
  serve(null, false);
  assert.equal((await resolveShortLink("abcdefghjk")).status, "UNAVAILABLE");
  globalThis.fetch = async () => {
    throw new Error("down");
  };
  assert.equal((await resolveShortLink("abcdefghjk")).status, "UNAVAILABLE");
});

test("홍보 이미지 규격: 1:1 은 1080×1080, 9:16 은 1080×1920 이고 구성 요소가 캔버스 안에 겹치지 않는다", () => {
  const sq = promoLayout("square");
  const st = promoLayout("story");
  assert.deepEqual([sq.width, sq.height], [1080, 1080]);
  assert.deepEqual([st.width, st.height], [1080, 1920]);
  for (const L of [sq, st]) {
    for (const r of [L.thumb, L.qrCard, L.qr]) {
      assert.ok(r.x >= 0 && r.y >= 0, "음수 좌표");
      assert.ok(r.x + r.w <= L.width && r.y + r.h <= L.height, "캔버스 밖");
    }
    // QR 코드는 정사각형이고 흰 카드 안에 있다
    assert.equal(L.qr.w, L.qr.h);
    assert.ok(
      L.qr.x >= L.qrCard.x &&
        L.qr.y >= L.qrCard.y &&
        L.qr.x + L.qr.w <= L.qrCard.x + L.qrCard.w &&
        L.qr.y + L.qr.h <= L.qrCard.y + L.qrCard.h,
    );
    assert.ok(L.qr.w >= 290, "QR 코드가 너무 작다");
    // 썸네일과 QR 코드 카드는 세로로 겹치지 않는다
    assert.ok(L.thumb.y + L.thumb.h <= L.qrCard.y);
    // 문구는 썸네일 아래·QR 코드 카드 위(정사각형은 QR 코드 옆)에 둔다
    assert.ok(L.name.y > L.thumb.y + L.thumb.h);
    assert.ok(L.caption.y < L.height);
  }
  // 정사각형의 문구 영역은 QR 코드 카드와 가로로 겹치지 않는다
  assert.ok(sq.name.x + sq.name.maxWidth <= sq.qrCard.x);
  assert.ok(sq.tagline.x + sq.tagline.maxWidth <= sq.qrCard.x);
  // 스토리의 문구는 QR 코드 카드 위에서 끝난다
  const storyTextBottom =
    st.tagline.y + (st.tagline.lines - 1) * Math.round(st.tagline.size * 1.3);
  assert.ok(storyTextBottom < st.qrCard.y);
});

test("문구 줄바꿈: 폭을 넘으면 줄을 나누고 줄 수를 넘으면 …으로 줄인다", () => {
  const measure = (t) => Array.from(t).length * 10;
  assert.deepEqual(wrapLines(measure, "짧은 글", 200, 2), ["짧은 글"]);
  assert.deepEqual(wrapLines(measure, "가나다라마바사아자차", 50, 3), [
    "가나다라마",
    "바사아자차",
  ]);
  const cut = wrapLines(measure, "가".repeat(40), 100, 2);
  assert.equal(cut.length, 2);
  assert.ok(cut[1].endsWith("…"));
  assert.ok(measure(cut[1]) <= 100);
  assert.deepEqual(wrapLines(measure, "", 100, 2), []);
});

/**
 * 홍보 이미지의 QR 코드 영역을 화면과 같은 방식(1024 정사각 이미지, 여백 4칸, 가운데 로고 22% 박스를 최악의 경우 완전히 가림)으로
 * 픽셀로 만들어 배경·카드와 함께 캔버스 크기 버퍼에 놓고 실제 QR 코드 디코더로 읽는다.
 */
function composite(L, url, scaleDown = 1) {
  const qr = QRCode.create(url, { errorCorrectionLevel: "H" });
  const n = qr.modules.size;
  const total = n + 8;
  const data = new Uint8ClampedArray(L.width * L.height * 4);
  const fill = (r, g, b) => {
    for (let i = 0; i < data.length; i += 4) {
      data[i] = r;
      data[i + 1] = g;
      data[i + 2] = b;
      data[i + 3] = 255;
    }
  };
  fill(0xf5, 0xf6, 0xf8);
  const set = (x, y, v) => {
    const i = (y * L.width + x) * 4;
    data[i] = data[i + 1] = data[i + 2] = v;
  };
  for (let y = L.qrCard.y; y < L.qrCard.y + L.qrCard.h; y++)
    for (let x = L.qrCard.x; x < L.qrCard.x + L.qrCard.w; x++) set(x, y, 255);
  for (let y = 0; y < L.qr.h; y++)
    for (let x = 0; x < L.qr.w; x++) {
      const fx = x / L.qr.w;
      const fy = y / L.qr.h;
      const mx = Math.floor(fx * total) - 4;
      const my = Math.floor(fy * total) - 4;
      const inLogo = fx > 0.39 && fx < 0.61 && fy > 0.39 && fy < 0.61;
      const dark =
        !inLogo &&
        mx >= 0 &&
        my >= 0 &&
        mx < n &&
        my < n &&
        qr.modules.get(my, mx);
      set(L.qr.x + x, L.qr.y + y, dark ? 0x16 : 255);
    }
  if (scaleDown === 1) return { data, w: L.width, h: L.height };
  // 화면 표시·인쇄 축소를 가정한 박스 평균 축소
  const w = Math.floor(L.width / scaleDown);
  const hh = Math.floor(L.height / scaleDown);
  const out = new Uint8ClampedArray(w * hh * 4);
  for (let y = 0; y < hh; y++)
    for (let x = 0; x < w; x++) {
      let sum = 0;
      for (let dy = 0; dy < scaleDown; dy++)
        for (let dx = 0; dx < scaleDown; dx++)
          sum +=
            data[((y * scaleDown + dy) * L.width + x * scaleDown + dx) * 4];
      const v = sum / (scaleDown * scaleDown);
      const o = (y * w + x) * 4;
      out[o] = out[o + 1] = out[o + 2] = v;
      out[o + 3] = 255;
    }
  return { data: out, w, h: hh };
}

test("두 규격 모두 기본 QR 코드·캠페인 QR 코드 주소가 실제 QR 코드 디코더로 읽힌다(로고 가림·절반 축소 포함)", () => {
  const urls = [
    "https://app.webter.store/services/123456?ref=qr",
    "https://app.webter.store/services/123456?ref=qr&cid=987654",
    "https://app.webter.store/collections/42?v=abcdef0123&ref=qr&cid=31",
    "https://app.webter.store/c/abcdefghjk",
  ];
  for (const format of ["square", "story"]) {
    const L = promoLayout(format);
    for (const url of urls)
      for (const scale of [1, 2]) {
        const { data, w, h } = composite(L, url, scale);
        const result = jsQR(data, w, h);
        assert.ok(result, `${format} ${scale}x 디코드 실패: ${url}`);
        assert.equal(result.data, url);
      }
  }
});

test("대조: QR 코드 영역을 지우면 디코더가 읽지 못한다(디코드 테스트가 실제로 판별함)", () => {
  const L = promoLayout("square");
  const { data, w, h } = composite(L, "https://app.webter.store/c/abcdefghjk");
  for (let y = L.qr.y; y < L.qr.y + L.qr.h; y++)
    for (let x = L.qr.x; x < L.qr.x + L.qr.w; x++) {
      const i = (y * w + x) * 4;
      data[i] = data[i + 1] = data[i + 2] = 255;
    }
  assert.equal(jsQR(data, w, h), null);
});
