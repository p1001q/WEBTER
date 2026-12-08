import { getJson, postJson, putJson } from "../auth/http";
import type {
  AdminWalletLookup,
  ChargeOrder,
  CheckoutOrder,
  ChargeProduct,
  HypeBought,
  HypeMine,
  PassBought,
  PassOverview,
  PassProduct,
  WalletKind,
  WalletOverview,
  WalletSettings,
  WalletSummary,
  WalletTxPage,
} from "../walletTypes";

const e = encodeURIComponent;

/** 마이페이지 웹전 API. 본인 지갑만 다룬다 */
export const walletApi = {
  overview: () => getJson<WalletOverview>("/api/wallet"),
  transactions: (wallet: WalletKind, before?: number | null) =>
    getJson<WalletTxPage>(
      `/api/wallet/transactions?wallet=${wallet}${before ? `&before=${before}` : ""}`,
    ),
  setTestMode: (enabled: boolean) =>
    putJson<WalletSummary>("/api/wallet/test-mode", { enabled }),
  orders: () => getJson<ChargeOrder[]>("/api/wallet/charge-orders"),
  createOrder: (productId: number) =>
    postJson<CheckoutOrder>("/api/wallet/charge-orders", { productId }),
  confirm: (paymentKey: string, orderId: string, amount: number) =>
    postJson<ChargeOrder>("/api/wallet/charge-orders/confirm", {
      paymentKey,
      orderId,
      amount,
    }),
  cancelOrder: (orderId: string) =>
    postJson<ChargeOrder>(`/api/wallet/charge-orders/${e(orderId)}/cancel`),
  passes: () => getJson<PassOverview>("/api/wallet/passes"),
  purchasePass: (product: PassProduct, requestKey: string) =>
    postJson<PassBought>("/api/wallet/passes/purchase", {
      product,
      requestKey,
    }),
  buyHype: (serviceId: number, requestKey: string) =>
    postJson<HypeBought>("/api/hype/purchase", { serviceId, requestKey }),
  myHypes: () => getJson<HypeMine[]>("/api/hype/mine"),
};

interface AdminSettings {
  settings: WalletSettings;
  products: ChargeProduct[];
}

/** 운영진 웹전 API */
export const adminWalletApi = {
  settings: () => getJson<AdminSettings>("/api/admin/wallet/settings"),
  updateSettings: (s: WalletSettings, reason: string) =>
    putJson<WalletSettings>("/api/admin/wallet/settings", { ...s, reason }),
  updateProduct: (
    id: number,
    p: { amountKrw: number; webjeon: number; onSale: boolean },
    reason: string,
  ) =>
    putJson<ChargeProduct>(`/api/admin/wallet/products/${id}`, {
      ...p,
      reason,
    }),
  lookup: (key: string) =>
    getJson<AdminWalletLookup>(`/api/admin/wallet/lookup?key=${e(key)}`),
  move: (
    action: "grant" | "revoke",
    body: {
      userId: string;
      wallet: WalletKind;
      amount: number;
      reason: string;
      requestKey: string;
    },
  ) => postJson<WalletSummary>(`/api/admin/wallet/${action}`, body),
  testAccounts: () =>
    getJson<
      {
        userId: string;
        username: string;
        nickname: string;
        approvedAt: string;
        testMode: boolean;
      }[]
    >("/api/admin/wallet/test-accounts"),
  approve: (userId: string, approved: boolean, reason: string) =>
    putJson<null>(`/api/admin/wallet/test-accounts/${e(userId)}`, {
      approved,
      reason,
    }),
  hypes: () => getJson<HypeMine[]>("/api/admin/wallet/hypes"),
  stopHype: (id: number, reason: string) =>
    postJson<null>(`/api/admin/wallet/hypes/${id}/stop`, { reason }),
  restoreHype: (id: number, reason: string) =>
    postJson<number>(`/api/admin/wallet/hypes/${id}/restore`, { reason }),
};
