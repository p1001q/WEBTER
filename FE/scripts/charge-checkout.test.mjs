import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, settle, deferred } from "./helpers/uiHarness.mjs";

function setup(t, sdk) {
  process.env.NEXT_PUBLIC_TOSS_CLIENT_KEY = "test_checkout";
  let orders = 0,
    destroyed = 0,
    rendered = 0;
  const w = {
    setAmount: async () => {},
    renderPaymentMethods: async () => {
      rendered++;
      return { destroy: () => destroyed++ };
    },
    renderAgreement: async () => {
      rendered++;
      return { destroy: () => destroyed++ };
    },
  };
  const h = harness({
    "@/api/real/walletApi": {
      walletApi: {
        createOrder: async () => {
          orders++;
          return {
            customerKey: "test",
            order: { amountKrw: 1000, webjeon: 100 },
          };
        },
      },
    },
    "@/lib/tossWidget": {
      loadTossPayments: sdk ?? (async () => ({ widgets: () => w })),
    },
  });
  t.after(() => h.dispose());
  const { ChargeCheckout } = h.load(
    "app/(main)/mypage/_components/ChargeCheckout.tsx",
  );
  return {
    h,
    render: () => h.render(() => ChargeCheckout({ productId: 1 })),
    counts: () => ({ orders, destroyed, rendered }),
  };
}

test("결제 UI는 한 번 만들고 모달이 닫히면 결제수단·약관 위젯을 모두 해제한다", async (t) => {
  const x = setup(t);
  x.render();
  await settle();
  x.render();
  await settle();
  assert.deepEqual(x.counts(), { orders: 1, destroyed: 0, rendered: 2 });
  x.h.dispose();
  assert.equal(x.counts().destroyed, 2);
});

test("모달이 닫힌 뒤 SDK 로딩이 끝나도 폐기된 화면에 결제창을 그리지 않는다", async (t) => {
  const wait = deferred();
  let initialized = 0;
  const x = setup(t, () => wait.promise);
  x.render();
  await settle();
  x.h.dispose();
  wait.resolve({
    widgets: () => {
      initialized++;
      return {};
    },
  });
  await settle();
  assert.equal(initialized, 0);
});
