import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, settle } from "./helpers/uiHarness.mjs";
import { securityHeaders } from "../src/lib/securityHeaders.ts";

const NONCE = "abcdefghijklmnopqrstuvwxyz012345";

test("웹전 탭 데이터는 다시 그려져도 한 번만 요청하고 테스트 계정이 아니면 충전 목록을 받지 않는다", async (t) => {
  const calls = [];
  const h = harness({
    "@/api/real/walletApi": {
      walletApi: {
        overview: async () => {
          calls.push("overview");
          return { wallet: { testAccount: false }, products: [], prices: {} };
        },
        orders: async () => calls.push("orders"),
        passes: async () => calls.push("passes"),
        myHypes: async () => {
          calls.push("hypes");
          return [];
        },
      },
    },
  });
  t.after(() => h.dispose());
  const { useWalletData } = h.load("lib/useWalletData.ts");
  for (let i = 0; i < 3; i++) {
    h.render(() => useWalletData());
    await settle();
  }
  assert.deepEqual(calls.sort(), ["hypes", "overview"]);
});

test("테스트 계정이면 주문·이용권도 함께 받는다", async (t) => {
  const calls = [];
  const h = harness({
    "@/api/real/walletApi": {
      walletApi: {
        overview: async () => ({ wallet: { testAccount: true } }),
        orders: async () => (calls.push("orders"), []),
        passes: async () => (calls.push("passes"), null),
        myHypes: async () => (calls.push("hypes"), []),
      },
    },
  });
  t.after(() => h.dispose());
  const { useWalletData } = h.load("lib/useWalletData.ts");
  h.render(() => useWalletData());
  await settle();
  assert.deepEqual(calls.sort(), ["hypes", "orders", "passes"]);
});

test("간절한 공간 조회는 adoptServices 가 렌더마다 새로 만들어져도 다시 요청하지 않고 카테고리를 서버 코드로 보낸다", async (t) => {
  const urls = [];
  let wt;
  const h = harness({
    "@/api/auth/config": { realAuth: true },
    "@/api/auth/http": {
      getJson: async (url) => {
        urls.push(url);
        return { items: [], hypeIds: {}, active: 0 };
      },
      postJson: async () => ({}),
    },
    "@/providers/context": { useWt: () => wt },
  });
  t.after(() => h.dispose());
  const { useHypeCarousel } = h.load("lib/useHypeCarousel.ts");
  const adopted = [];
  const render = (cats) => {
    wt = { adoptServices: (found) => adopted.push(found) };
    return h.render(() => useHypeCarousel(cats));
  };
  for (let i = 0; i < 3; i++) {
    render(["play"]);
    await settle();
  }
  assert.equal(urls.length, 1);
  assert.match(urls[0], /^\/api\/hype\/carousel\?category=/);
  assert.equal(adopted.length, 1);
  const last = render(["play"]);
  assert.equal(last.status, "ready");
});

test("토스 결제위젯 도메인은 테스트 키가 설정된 환경에서만 CSP 에 열린다", () => {
  const off = securityHeaders({ nonce: NONCE, development: false })[
    "Content-Security-Policy"
  ];
  const on = securityHeaders({
    nonce: NONCE,
    development: false,
    tossWidget: true,
  })["Content-Security-Policy"];
  assert.doesNotMatch(off, /tosspayments/);
  assert.match(on, /frame-src 'self' https:\/\/\*\.tosspayments\.com/);
  assert.match(on, /connect-src [^;]*https:\/\/\*\.tosspayments\.com/);
  assert.doesNotMatch(on, /script-src[^;]*tosspayments/);
});

test("결제 모듈 로더는 테스트 키가 아니면 열지 않는다", async () => {
  const { loadTossPayments } = await import("../src/lib/tossWidget.ts");
  await assert.rejects(() => loadTossPayments("live_ck_x"), /테스트 키/);
});
