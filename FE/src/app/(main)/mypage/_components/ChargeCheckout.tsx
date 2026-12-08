"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { toApiError } from "@/api/errors";
import { walletApi } from "@/api/real/walletApi";
import type { ChargeOrder } from "@/api/walletTypes";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { boxClass } from "@/components/ui/box";
import {
  loadTossPayments,
  type TossWidgetControl,
  type TossWidgets,
} from "@/lib/tossWidget";

const CLIENT_KEY = process.env.NEXT_PUBLIC_TOSS_CLIENT_KEY ?? "";
const won = (n: number) => n.toLocaleString("ko-KR");

/**
 * 선택한 충전 상품의 토스페이먼츠 테스트 결제창. 서버가 주문을 만들고(금액은 서버 값) 결제창을 보여 주며,
 * 결제창이 돌아오면 충전 페이지에서 서버가 승인·검증한 뒤에만 웹전이 지급된다. 충전 페이지와 웹전 탭의 모달이 함께 쓴다.
 * footer 는 결제 버튼 옆에 두는 이동 버튼이다.
 */
export function ChargeCheckout({
  productId,
  footer,
}: {
  productId: number;
  footer?: ReactNode;
}) {
  const [order, setOrder] = useState<ChargeOrder | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ready, setReady] = useState(false);
  const [paying, setPaying] = useState(false);
  const [payError, setPayError] = useState<string | null>(null);
  const widgets = useRef<TossWidgets | null>(null);
  const orderRequest = useRef<ReturnType<typeof walletApi.createOrder> | null>(
    null,
  );
  const id = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const paymentId = `payment-${id}`;
  const agreementId = `agreement-${id}`;
  useEffect(() => {
    let active = true;
    const controls: TossWidgetControl[] = [];
    const keep = (control: TossWidgetControl) => {
      if (active) controls.push(control);
      else control.destroy();
    };
    (async () => {
      if (!CLIENT_KEY)
        throw new Error("결제 설정이 없어 테스트 결제를 열 수 없어요.");
      orderRequest.current ??= walletApi.createOrder(productId);
      const made = await orderRequest.current;
      if (!active) return;
      setOrder(made.order);
      const toss = await loadTossPayments(CLIENT_KEY);
      if (!active) return;
      const w = toss.widgets({ customerKey: made.customerKey });
      await w.setAmount({ currency: "KRW", value: made.order.amountKrw });
      if (!active) return;
      await Promise.all([
        w
          .renderPaymentMethods({
            selector: `#${paymentId}`,
            variantKey: "DEFAULT",
          })
          .then(keep),
        w
          .renderAgreement({
            selector: `#${agreementId}`,
            variantKey: "AGREEMENT",
          })
          .then(keep),
      ]);
      if (!active) return;
      widgets.current = w;
      setReady(true);
    })().catch((e: unknown) => {
      controls.splice(0).forEach((control) => control.destroy());
      if (active) setError(toApiError(e).message);
    });
    return () => {
      active = false;
      widgets.current = null;
      controls.forEach((control) => control.destroy());
    };
  }, [productId, paymentId, agreementId]);
  if (error)
    return (
      <div className="grid gap-3">
        <Note tone="wine" role="alert">
          결제창을 열지 못했어요. {error}
        </Note>
        {footer && <div className="flex flex-wrap gap-2">{footer}</div>}
      </div>
    );
  const pay = async () => {
    if (!order || !widgets.current) return;
    setPaying(true);
    setPayError(null);
    try {
      await widgets.current.requestPayment({
        orderId: order.orderId,
        orderName: order.orderName,
        successUrl: `${window.location.origin}/mypage/charge`,
        failUrl: `${window.location.origin}/mypage/charge?failed=1`,
      });
    } catch (e) {
      // 결제 수단 선택이 덜 됐거나 사용자가 결제창을 닫은 경우: 결제창은 그대로 두고 안내만 보여 준다
      setPayError((e as Error).message || "결제를 진행하지 못했어요.");
      setPaying(false);
    }
  };
  return (
    <div className="grid gap-4">
      {order && (
        <div className={`${boxClass} px-4 py-3.5`}>
          <div className="text-13 text-muted">충전 상품</div>
          <div className="text-20 font-extrabold">
            {won(order.amountKrw)}원 → 웹전 {won(order.webjeon)}개
          </div>
        </div>
      )}
      {payError && (
        <Note tone="wine" role="alert">
          {payError}
        </Note>
      )}
      <div id={paymentId} />
      <div id={agreementId} />
      <div className="flex flex-wrap gap-2">
        <Button
          size="lg"
          disabled={!ready || paying}
          onClick={() => void pay()}
        >
          {paying ? "결제창으로 이동 중" : "테스트 결제하기"}
        </Button>
        {footer}
      </div>
    </div>
  );
}
