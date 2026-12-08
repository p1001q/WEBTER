"use client";

import { useEffect, useRef, useState } from "react";
import { toApiError } from "@/api/errors";
import { walletApi } from "@/api/real/walletApi";
import type { ChargeOrder } from "@/api/walletTypes";
import { Footer } from "@/components/layout/Footer";
import { Button, buttonClass } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { boxClass } from "@/components/ui/box";
import { loadTossPayments, type TossWidgets } from "@/lib/tossWidget";

const CLIENT_KEY = process.env.NEXT_PUBLIC_TOSS_CLIENT_KEY ?? "";
const won = (n: number) => n.toLocaleString("ko-KR");

interface Props {
  product?: string;
  paymentKey?: string;
  orderId?: string;
  amount?: string;
  failed: boolean;
  message?: string;
}

/**
 * 토스페이먼츠 테스트 결제 충전. 상품을 고르면 서버가 주문을 만들고(금액은 서버 값) 결제창을 보여 주며,
 * 결제창이 돌아오면 서버가 승인·검증한 뒤에만 웹전이 지급된다. 테스트 키 전용이라 실제 결제는 일어나지 않는다.
 */
export function ChargeScreen(props: Props) {
  return (
    <>
      <div className="page-wrap grid max-w-[720px] gap-5 py-8">
        <h1 className="m-0 text-28 font-extrabold">웹전 테스트 충전</h1>
        <Note tone="butter">
          토스페이먼츠 테스트 결제예요. 실제로 돈이 빠져나가지 않으며, 충전된
          웹전은 테스트 웹전 지갑에만 들어가요.
        </Note>
        {props.paymentKey && props.orderId && props.amount ? (
          <Confirm
            paymentKey={props.paymentKey}
            orderId={props.orderId}
            amount={Number(props.amount)}
          />
        ) : props.failed ? (
          <Result
            tone="wine"
            title="결제가 완료되지 않았어요"
            desc={props.message ?? "결제를 취소했거나 진행하지 못했어요."}
          />
        ) : props.product ? (
          <Checkout productId={Number(props.product)} />
        ) : (
          <Result
            tone="wine"
            title="충전할 상품을 골라 주세요"
            desc="마이페이지 웹전 탭에서 상품을 선택해 주세요."
          />
        )}
      </div>
      <Footer />
    </>
  );
}

function BackLink() {
  return (
    <a className={buttonClass({ variant: "ghost" })} href="/mypage?tab=wallet">
      웹전 탭으로 돌아가기
    </a>
  );
}

function Result({
  tone,
  title,
  desc,
  extra,
}: {
  tone: "navy" | "wine";
  title: string;
  desc: string;
  extra?: React.ReactNode;
}) {
  return (
    <div
      className={`${boxClass} grid gap-3 p-5`}
      role={tone === "wine" ? "alert" : "status"}
    >
      <h2 className="m-0 text-18 font-bold">{title}</h2>
      <p className="m-0 text-14 text-text-2">{desc}</p>
      <div className="flex flex-wrap gap-2">
        {extra}
        <BackLink />
      </div>
    </div>
  );
}

function Checkout({ productId }: { productId: number }) {
  const [order, setOrder] = useState<ChargeOrder | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ready, setReady] = useState(false);
  const [paying, setPaying] = useState(false);
  const [payError, setPayError] = useState<string | null>(null);
  const widgets = useRef<TossWidgets | null>(null);
  const started = useRef(false);
  const customerKey = useRef("");
  useEffect(() => {
    // 개발 모드 효과 이중 실행에서도 주문·결제창은 한 번만 만든다
    if (started.current) return;
    started.current = true;
    (async () => {
      if (!CLIENT_KEY)
        throw new Error("결제 설정이 없어 테스트 결제를 열 수 없어요.");
      const made = await walletApi.createOrder(productId);
      customerKey.current = made.customerKey;
      setOrder(made.order);
      const toss = await loadTossPayments(CLIENT_KEY);
      const w = toss.widgets({ customerKey: made.customerKey });
      await w.setAmount({ currency: "KRW", value: made.order.amountKrw });
      await Promise.all([
        w.renderPaymentMethods({
          selector: "#payment-method",
          variantKey: "DEFAULT",
        }),
        w.renderAgreement({ selector: "#agreement", variantKey: "AGREEMENT" }),
      ]);
      widgets.current = w;
      setReady(true);
    })().catch((e: unknown) => setError(toApiError(e).message));
  }, [productId]);
  if (error)
    return <Result tone="wine" title="결제창을 열지 못했어요" desc={error} />;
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
      <div id="payment-method" />
      <div id="agreement" />
      <div className="flex flex-wrap gap-2">
        <Button
          size="lg"
          disabled={!ready || paying}
          onClick={() => void pay()}
        >
          {paying ? "결제창으로 이동 중" : "테스트 결제하기"}
        </Button>
        <BackLink />
      </div>
    </div>
  );
}

function Confirm({
  paymentKey,
  orderId,
  amount,
}: {
  paymentKey: string;
  orderId: string;
  amount: number;
}) {
  const [state, setState] = useState<
    | { kind: "wait" }
    | { kind: "ok"; order: ChargeOrder }
    | { kind: "fail"; message: string; retry: boolean }
  >({ kind: "wait" });
  const started = useRef(false);
  const run = async () => {
    setState({ kind: "wait" });
    try {
      const order = await walletApi.confirm(paymentKey, orderId, amount);
      setState({ kind: "ok", order });
    } catch (e) {
      const err = toApiError(e);
      setState({
        kind: "fail",
        message: err.message,
        // 결과를 확인하지 못한 경우(네트워크·결제 대기)만 같은 요청을 다시 보낼 수 있다
        retry: err.kind === "network" || err.kind === "server",
      });
    }
  };
  useEffect(() => {
    // 같은 주문의 승인은 한 번만 요청한다(새로고침해도 서버가 한 번만 지급한다)
    if (started.current) return;
    started.current = true;
    void run();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  if (state.kind === "wait")
    return (
      <p role="status">결제를 확인하고 있어요. 이 화면을 닫지 말아 주세요.</p>
    );
  if (state.kind === "ok")
    return (
      <Result
        tone="navy"
        title="충전이 완료됐어요"
        desc={`테스트 웹전 ${won(state.order.webjeon)}개가 지급됐어요.`}
      />
    );
  return (
    <Result
      tone="wine"
      title="충전을 완료하지 못했어요"
      desc={state.message}
      extra={
        state.retry && (
          <Button onClick={() => void run()}>결제 결과 다시 확인</Button>
        )
      }
    />
  );
}
