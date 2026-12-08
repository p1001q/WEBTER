/* 웹전 지갑·충전·이용권·하입 API 계약의 값 모양 */

export type WalletKind = "OPERATING" | "TEST";

export interface WalletSummary {
  operatingBalance: number;
  /** 승인된 테스트 계정만 값이 있다 */
  testBalance: number | null;
  testAccount: boolean;
  testMode: boolean;
}

export interface ChargeProduct {
  id: number;
  amountKrw: number;
  webjeon: number;
  onSale: boolean;
  sortOrder: number;
}

export interface WalletPrices {
  reportTicket: number;
  dayPass: number;
  monthPass: number;
  hype: number;
  reportTicketOnSale: boolean;
  dayPassOnSale: boolean;
  monthPassOnSale: boolean;
  hypeOnSale: boolean;
}

export interface WalletOverview {
  wallet: WalletSummary;
  chargeEnabled: boolean;
  products: ChargeProduct[];
  prices: WalletPrices;
}

export interface WalletTx {
  id: number;
  wallet: WalletKind;
  kind: "GRANT" | "CHARGE" | "SPEND" | "CANCEL" | "REVOKE" | "RESTORE";
  reason: string;
  amount: number;
  balanceAfter: number;
  memo: string | null;
  createdAt: string;
}

export interface WalletTxPage {
  items: WalletTx[];
  nextBefore: number | null;
}

export type OrderStatus =
  "PENDING" | "CONFIRMING" | "PAID" | "FAILED" | "CANCELING" | "CANCELED";

export interface ChargeOrder {
  orderId: string;
  amountKrw: number;
  webjeon: number;
  status: OrderStatus;
  createdAt: string;
  paidAt: string | null;
  cancelable: boolean;
  orderName: string;
}

export interface CheckoutOrder {
  order: ChargeOrder;
  customerKey: string;
}

export type PassProduct = "REPORT" | "DAY" | "MONTH";

export interface PassOverview {
  dayEndsAt: string | null;
  monthEndsAt: string | null;
  unusedReportTickets: number;
  reportsToday: number;
  dailyLimit: number;
}

export interface PassBought {
  product: PassProduct;
  price: number;
  balanceAfter: number;
  duplicate: boolean;
  overview: PassOverview;
}

export interface HypeBought {
  hypeId: number;
  serviceId: number;
  firstStartedAt: string;
  endsAt: string;
  extended: boolean;
  duplicate: boolean;
  balanceAfter: number;
}

export interface HypeMine {
  hypeId: number;
  serviceId: number;
  serviceName: string;
  status: "ACTIVE" | "ENDED" | "STOPPED" | "REFUNDED";
  endReason: string | null;
  firstStartedAt: string;
  endsAt: string;
  impressions: number;
  detailMoves: number;
  launches: number;
}

export interface WalletSettings {
  signupReward: number;
  firstServiceReward: number;
  reportTicketPrice: number;
  dayPassPrice: number;
  monthPassPrice: number;
  hypePrice: number;
  reportTicketOnSale: boolean;
  dayPassOnSale: boolean;
  monthPassOnSale: boolean;
  hypeOnSale: boolean;
}

export interface AdminWalletLookup {
  userId: string;
  username: string;
  nickname: string;
  operatingBalance: number;
  testBalance: number | null;
  testAccount: boolean;
  recent: WalletTx[];
}

export const TX_KIND_LABEL: Record<WalletTx["kind"], string> = {
  GRANT: "지급",
  CHARGE: "충전",
  SPEND: "차감",
  CANCEL: "취소",
  REVOKE: "회수",
  RESTORE: "복원",
};

export const TX_REASON_LABEL: Record<string, string> = {
  SIGNUP_REWARD: "신규 가입 보상",
  FIRST_SERVICE_REWARD: "첫 서비스 등록 보상",
  ADMIN_GRANT: "운영진 지급",
  ADMIN_REVOKE: "운영진 회수",
  TEST_CHARGE: "테스트 충전",
  TICKET_PURCHASE: "분석 이용권 구매",
  HYPE_PURCHASE: "하입 구매",
  ORDER_CANCEL: "충전 주문 취소",
  ORDER_CANCEL_REVERT: "충전 취소 실패 복원",
  PURCHASE_RESTORE: "구매 복원",
  HYPE_RESTORE: "하입 복원",
};

export const ORDER_STATUS_LABEL: Record<OrderStatus, string> = {
  PENDING: "결제 대기",
  CONFIRMING: "승인 확인 중",
  PAID: "충전 완료",
  FAILED: "결제 실패",
  CANCELING: "취소 처리 중",
  CANCELED: "취소됨",
};

export const HYPE_END_LABEL: Record<string, string> = {
  EXPIRED: "기간 종료",
  VISIBILITY: "비공개 전환",
  UNAVAILABLE: "운영 중지",
  SANCTION: "이용 제한",
  POLICY: "정책 위반 중단",
  WEBTER_FAULT: "WEBTER 오류 복원",
};
