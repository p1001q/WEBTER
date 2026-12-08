/* 토스페이먼츠 결제위젯 v2 SDK 로더와 사용하는 부분의 타입 */

export interface TossWidgetControl {
  destroy(): void;
}

export interface TossWidgets {
  setAmount(amount: { currency: "KRW"; value: number }): Promise<void>;
  renderPaymentMethods(o: {
    selector: string;
    variantKey?: string;
  }): Promise<TossWidgetControl>;
  renderAgreement(o: {
    selector: string;
    variantKey?: string;
  }): Promise<TossWidgetControl>;
  requestPayment(o: {
    orderId: string;
    orderName: string;
    successUrl: string;
    failUrl: string;
  }): Promise<void>;
}

interface TossPaymentsInstance {
  widgets(o: { customerKey: string }): TossWidgets;
}

declare global {
  interface Window {
    TossPayments?: (clientKey: string) => TossPaymentsInstance;
  }
}

const SDK = "https://js.tosspayments.com/v2/standard";
let loading: Promise<void> | null = null;

/** SDK 스크립트를 한 번만 불러오고, 테스트 키(test_)만 허용한다. */
export async function loadTossPayments(clientKey: string) {
  if (!clientKey.startsWith("test_"))
    throw new Error("테스트 키가 아니어서 결제창을 열지 않았어요.");
  loading ??= new Promise<void>((resolve, reject) => {
    if (window.TossPayments) return resolve();
    const s = document.createElement("script");
    s.src = SDK;
    s.async = true;
    s.onload = () => resolve();
    s.onerror = () => {
      loading = null;
      reject(new Error("결제 모듈을 불러오지 못했어요."));
    };
    document.head.appendChild(s);
  });
  await loading;
  if (!window.TossPayments) throw new Error("결제 모듈을 불러오지 못했어요.");
  return window.TossPayments(clientKey);
}
