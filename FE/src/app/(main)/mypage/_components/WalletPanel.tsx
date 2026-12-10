"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import { ChargeModal } from "./ChargeModal";
import { toApiError } from "@/api/errors";
import { walletApi } from "@/api/real/walletApi";
import {
  ORDER_STATUS_LABEL,
  TX_KIND_LABEL,
  TX_REASON_LABEL,
  type PassProduct,
  type WalletKind,
  type WalletTx,
} from "@/api/walletTypes";
import { ServiceCard } from "@/components/service/ServiceCard";
import { Icon } from "@/components/ui/Icon";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Note } from "@/components/ui/Note";
import { PanelEmpty } from "@/components/ui/PanelEmpty";
import { Switch } from "@/components/ui/Switch";
import { boxClass } from "@/components/ui/box";
import { isMaker } from "@/domain/maker";
import { cx } from "@/lib/cx";
import { useWalletData, type WalletData } from "@/lib/useWalletData";
import { useWt } from "@/providers/context";

const won = (n: number) => n.toLocaleString("ko-KR");
const when = (iso: string) =>
  new Date(iso).toLocaleString("ko-KR", {
    month: "numeric",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });

/** 마이페이지 웹전 탭: 잔액·거래 내역·하입·(테스트 계정) 테스트 충전과 분석 이용권 */
export function WalletPanel() {
  const { data, error, reload } = useWalletData();
  if (error)
    return (
      <Note tone="wine" role="alert">
        {error.message}
        <Button size="sm" variant="ghost" onClick={() => void reload()}>
          다시 시도
        </Button>
      </Note>
    );
  if (!data) return <p role="status">불러오는 중이에요.</p>;
  return <WalletBody data={data} reload={reload} />;
}

function WalletBody({
  data,
  reload,
}: {
  data: WalletData;
  reload: () => Promise<void>;
}) {
  const { wallet, chargeEnabled, products } = data.overview;
  // 충전 모달(상품을 미리 골라서 열 수도 있다). 열려 있는 동안 undefined 가 아니다
  const [charge, setCharge] = useState<{ product?: number } | null>(null);
  const canCharge = chargeEnabled && products.length > 0;
  return (
    <div className="grid gap-8">
      <section aria-label="웹전 잔액" className="grid gap-3">
        <h2 className="m-0 text-18 font-bold">내 웹전</h2>
        <div className="flex flex-wrap items-stretch gap-3">
          <Balance
            label="웹전"
            value={wallet.operatingBalance}
            action={
              canCharge ? (
                <Button size="sm" onClick={() => setCharge({})}>
                  충전하기
                </Button>
              ) : undefined
            }
          />
          {wallet.testAccount && (
            <Balance label="테스트 웹전" value={wallet.testBalance ?? 0} />
          )}
        </div>
        <p className="m-0 text-13 text-muted">
          웹전은 WEBTER 안에서만 쓰는 포인트예요. 현금으로 바꾸거나 다른
          회원에게 보낼 수 없어요.
          {wallet.testAccount &&
            " 테스트 결제로 충전한 웹전은 내 웹전이 아니라 테스트 웹전에 쌓여요."}
        </p>
      </section>
      <HypeSection data={data} reload={reload} />
      {wallet.testAccount && (
        <TestSection
          data={data}
          reload={reload}
          onCharge={(product) => setCharge({ product })}
        />
      )}
      <History />
      {charge && (
        <ChargeModal
          products={products}
          initialProductId={charge.product}
          onClose={() => setCharge(null)}
        />
      )}
    </div>
  );
}

function Balance({
  label,
  value,
  action,
}: {
  label: string;
  value: number;
  action?: ReactNode;
}) {
  return (
    <div
      className={cx(
        boxClass,
        "flex min-w-[200px] items-center gap-4 px-5 py-4 shadow-card",
      )}
    >
      <div>
        <div className="text-13 text-muted">{label}</div>
        <div className="mt-1 flex items-center gap-1.5 text-[26px] font-extrabold tracking-[-0.02em] text-ink tabular-nums">
          <Icon name="coin" size={24} className="text-gold-deep" />
          {won(value)}
        </div>
      </div>
      {action && <div className="ml-auto">{action}</div>}
    </div>
  );
}

function History() {
  return (
    <section aria-label="거래 내역" className="grid gap-3">
      <h2 className="m-0 text-18 font-bold">거래 내역</h2>
      <TxList kind="OPERATING" />
    </section>
  );
}

function TxList({ kind }: { kind: WalletKind }) {
  const [state, setState] = useState<{
    items: WalletTx[];
    next: number | null;
    loaded: boolean;
    error?: string;
  }>({ items: [], next: null, loaded: false });
  const started = useRef(false);
  const load = async (before?: number | null) => {
    try {
      const page = await walletApi.transactions(kind, before);
      setState((s) => ({
        items: before ? [...s.items, ...page.items] : page.items,
        next: page.nextBefore,
        loaded: true,
      }));
    } catch (e) {
      setState((s) => ({ ...s, loaded: true, error: toApiError(e).message }));
    }
  };
  if (!started.current) {
    started.current = true;
    void load();
  }
  if (!state.loaded) return <p role="status">불러오는 중이에요.</p>;
  if (state.error && !state.items.length)
    return (
      <Note tone="wine" role="alert">
        {state.error}
      </Note>
    );
  if (!state.items.length)
    return (
      <EmptyState
        nubi
        title="아직 웹전 거래 내역이 없어요"
        desc="웹전을 쓰면 이곳에 기록돼요."
      />
    );
  return (
    <div className="grid gap-2">
      <ul className={cx(boxClass, "m-0 list-none divide-y divide-light p-0")}>
        {state.items.map((t) => (
          <li key={t.id} className="flex items-center gap-3 px-4 py-3 text-14">
            <span className="w-10 shrink-0 text-12 font-semibold text-muted">
              {TX_KIND_LABEL[t.kind]}
            </span>
            <span className="min-w-0 flex-1">
              <span className="block truncate font-semibold">
                {TX_REASON_LABEL[t.reason] ?? t.reason}
              </span>
              <span className="block text-12 text-text-3">
                {when(t.createdAt)}
                {t.memo ? ` · ${t.memo}` : ""}
              </span>
            </span>
            <span
              className={cx(
                "shrink-0 font-bold tabular-nums",
                t.amount > 0 ? "text-navy" : "text-wine",
              )}
            >
              {t.amount > 0 ? "+" : ""}
              {won(t.amount)}
            </span>
            <span className="hidden w-20 shrink-0 text-right text-12 text-text-3 tabular-nums sm:block">
              잔액 {won(t.balanceAfter)}
            </span>
          </li>
        ))}
      </ul>
      {state.next && (
        <div className="flex justify-center">
          <Button
            size="sm"
            variant="ghost"
            onClick={() => void load(state.next)}
          >
            더 보기
          </Button>
        </div>
      )}
    </div>
  );
}

/** 구매 요청 키. 같은 구매를 다시 시도할 때는 같은 키를 써 한 번만 차감되게 하고, 성공하면 비운다 */
function useRequestKeys() {
  const keys = useRef(new Map<string, string>());
  return {
    get: (id: string) => {
      let key = keys.current.get(id);
      if (!key) {
        key = crypto.randomUUID();
        keys.current.set(id, key);
      }
      return key;
    },
    done: (id: string) => keys.current.delete(id),
  };
}

/** 하입 종료까지 남은 시간(시:분:초). 끝나면 "종료"로 보인다 */
function Countdown({ endsAt }: { endsAt: string }) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(t);
  }, []);
  const left = Math.max(
    0,
    Math.floor((new Date(endsAt).getTime() - now) / 1000),
  );
  const p = (n: number) => String(n).padStart(2, "0");
  return (
    <span className="block font-mono text-13 font-semibold text-ink tabular-nums">
      {left > 0
        ? `${p(Math.floor(left / 3600))}:${p(Math.floor((left % 3600) / 60))}:${p(left % 60)}`
        : "종료"}
    </span>
  );
}

function HypeSection({
  data,
  reload,
}: {
  data: WalletData;
  reload: () => Promise<void>;
}) {
  const wt = useWt();
  const keys = useRequestKeys();
  const [busy, setBusy] = useState<string | null>(null);
  const [message, setMessage] = useState<{
    tone: "navy" | "wine";
    text: string;
  }>();
  const { prices } = data.overview;
  const mine = wt.services.filter(
    (s) => s.use === "live" && isMaker(s, wt.me?.id, wt.myTeamIds),
  );
  const active = new Map(
    data.hypes
      .filter((h) => h.status === "ACTIVE")
      .map((h) => [String(h.serviceId), h]),
  );
  const buy = async (serviceId: string) => {
    setBusy(serviceId);
    setMessage(undefined);
    try {
      const r = await walletApi.buyHype(Number(serviceId), keys.get(serviceId));
      keys.done(serviceId);
      setMessage({
        tone: "navy",
        text: r.extended
          ? "하입을 24시간 연장했어요."
          : "하입을 시작했어요. 홈의 간절한 공간 탭에 노출돼요.",
      });
      await reload();
    } catch (e) {
      setMessage({ tone: "wine", text: toApiError(e).message });
    } finally {
      setBusy(null);
    }
  };
  return (
    <section aria-label="하입" className="grid gap-3">
      <div className="flex items-center gap-3">
        <h2 className="m-0 flex items-center gap-2 text-20 font-extrabold">
          <Icon name="trendUp" size={22} className="text-gold-deep" />
          하입
        </h2>
        <span className="inline-flex items-center gap-1 text-16 font-extrabold tabular-nums">
          <Icon name="coin" size={18} className="text-gold-deep" />
          {prices.hype}
        </span>
      </div>
      <p className="m-0 text-13 leading-[1.7] text-muted">
        공개되어 있고 운영 중인 내 서비스를 홈 간절한 공간 탭에 24시간
        노출해요(광고 표시).
        <br />
        이미 하입 중이면 종료 시각에서 24시간이 늘어나요.
        <br />
        노출·클릭 횟수는 보장하지 않고, 구매해도 추천·저장·인기 점수는 오르지
        않아요.
        <br />
        구매 후에는 취소·반환되지 않아요.
      </p>
      {!prices.hypeOnSale && (
        <Note>지금은 하입을 새로 신청하거나 연장할 수 없어요.</Note>
      )}
      {message && (
        <Note
          tone={message.tone}
          role={message.tone === "wine" ? "alert" : "status"}
        >
          {message.text}
        </Note>
      )}
      {mine.length === 0 ? (
        <PanelEmpty>하입할 수 있는 운영 중인 서비스가 없어요.</PanelEmpty>
      ) : (
        <ul className="m-0 flex list-none snap-x gap-4 overflow-x-auto p-0 pb-3">
          {mine.map((s) => {
            const h = active.get(s.id);
            return (
              <li
                key={s.id}
                className="flex w-[280px] shrink-0 snap-start flex-col [&>article]:flex-1"
              >
                <ServiceCard
                  hidePrice
                  s={s}
                  heading="h3"
                  actionNote={
                    h ? (
                      <Countdown endsAt={h.endsAt} />
                    ) : (
                      // 하입 중인 카드와 높이를 맞추려고 같은 크기의 빈 자리를 둔다
                      <span
                        aria-hidden="true"
                        className="invisible font-mono text-13"
                      >
                        00:00:00
                      </span>
                    )
                  }
                  action={
                    <Button
                      size="sm"
                      variant={h ? "ghost" : "primary"}
                      className="shrink-0"
                      disabled={busy !== null || !prices.hypeOnSale}
                      onClick={() => void buy(s.id)}
                    >
                      {h ? "하입 연장" : "하입하기"}
                      <span className="inline-flex items-center gap-1 tabular-nums">
                        <Icon name="coin" size={14} />
                        {prices.hype}
                      </span>
                    </Button>
                  }
                />
                {/* 노출·상세·이용하기 성과는 카드 바깥 아래에 둔다 */}
                <p className="m-0 mt-2 px-1 text-12 text-text-3 tabular-nums">
                  {h
                    ? `노출 ${won(h.impressions)} · 상세 ${won(h.detailMoves)} · 이용하기 ${won(h.launches)}`
                    : "-"}
                </p>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

function TestSection({
  data,
  reload,
  onCharge,
}: {
  data: WalletData;
  reload: () => Promise<void>;
  onCharge: (productId: number) => void;
}) {
  const { wallet, products, prices, chargeEnabled } = data.overview;
  const keys = useRequestKeys();
  const [busy, setBusy] = useState<string | null>(null);
  const [message, setMessage] = useState<{
    tone: "navy" | "wine";
    text: string;
  }>();
  const run = async (id: string, job: () => Promise<string>) => {
    setBusy(id);
    setMessage(undefined);
    try {
      setMessage({ tone: "navy", text: await job() });
      await reload();
    } catch (e) {
      setMessage({ tone: "wine", text: toApiError(e).message });
    } finally {
      setBusy(null);
    }
  };
  const passes = data.passes;
  const buy = (product: PassProduct, label: string) =>
    run(product, async () => {
      await walletApi.purchasePass(product, keys.get(product));
      keys.done(product);
      return `${label}을 구매했어요.`;
    });
  const products3: [PassProduct, string, number, boolean][] = [
    ["REPORT", "리포트 1회권", prices.reportTicket, prices.reportTicketOnSale],
    ["DAY", "분석 24시간권", prices.dayPass, prices.dayPassOnSale],
    ["MONTH", "분석 30일권", prices.monthPass, prices.monthPassOnSale],
  ];
  return (
    <section aria-label="테스트 계정" className="grid gap-4">
      <h2 className="m-0 text-18 font-bold">테스트 계정</h2>
      <Note tone="butter">
        토스페이먼츠 테스트 결제로 테스트 웹전을 충전하며 실제 결제는 일어나지
        않아요. 테스트 웹전은 분석 이용권 검증에만 쓰고, 내 웹전을 늘리거나
        하입을 사는 데는 쓸 수 없어요.
      </Note>
      {message && (
        <Note
          tone={message.tone}
          role={message.tone === "wine" ? "alert" : "status"}
        >
          {message.text}
        </Note>
      )}
      <Switch
        on={wallet.testMode}
        label="테스트 모드로 분석 권한 확인하기"
        desc="켜면 리포트에 이용권이 필요해요. 끄면 평소처럼 무료로 쓸 수 있어요."
        onChange={(on) =>
          void run("mode", async () => {
            await walletApi.setTestMode(on);
            return on ? "테스트 모드를 켰어요." : "테스트 모드를 껐어요.";
          })
        }
        disabled={busy !== null}
      />
      <div className="grid gap-2">
        <h3 className="m-0 text-15 font-bold">테스트 충전</h3>
        {chargeEnabled && products.length ? (
          <div className="flex flex-wrap gap-2">
            {products.map((p) => (
              <Button key={p.id} variant="ghost" onClick={() => onCharge(p.id)}>
                {won(p.amountKrw)}원 → {won(p.webjeon)}웹전
              </Button>
            ))}
          </div>
        ) : (
          <p className="m-0 text-13 text-muted">
            지금은 테스트 충전을 사용할 수 없어요.
          </p>
        )}
        {data.orders.length > 0 && (
          <ul
            className={cx(boxClass, "m-0 list-none divide-y divide-light p-0")}
          >
            {data.orders.slice(0, 10).map((o) => (
              <li
                key={o.orderId}
                className="flex items-center gap-3 px-4 py-3 text-14"
              >
                <span className="min-w-0 flex-1">
                  <span className="block font-semibold">
                    {won(o.amountKrw)}원 → {won(o.webjeon)}웹전
                  </span>
                  <span className="block text-12 text-text-3">
                    {when(o.createdAt)} · {ORDER_STATUS_LABEL[o.status]}
                  </span>
                </span>
                {o.cancelable && (
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={busy !== null}
                    onClick={() =>
                      void run(o.orderId, async () => {
                        await walletApi.cancelOrder(o.orderId);
                        return "충전을 전체 취소했어요.";
                      })
                    }
                  >
                    전체 취소
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
        <p className="m-0 text-12 text-text-3">
          충전한 웹전을 하나도 쓰지 않았을 때만 전체 취소할 수 있어요(부분 취소
          없음). 사용할 때는 무료로 받은 웹전부터 쓰여요.
        </p>
      </div>
      <div className="grid gap-2">
        <h3 className="m-0 text-15 font-bold">분석 이용권</h3>
        <p className="m-0 text-13 text-muted">
          {passes?.dayEndsAt ? `24시간권 ${when(passes.dayEndsAt)}까지 · ` : ""}
          {passes?.monthEndsAt
            ? `30일권 ${when(passes.monthEndsAt)}까지 · `
            : ""}
          리포트 1회권 {passes?.unusedReportTickets ?? 0}개 · 오늘 새 리포트{" "}
          {passes?.reportsToday ?? 0}/{passes?.dailyLimit ?? 10}
        </p>
        <div className="flex flex-wrap gap-2">
          {products3.map(([code, label, price, on]) => (
            <Button
              key={code}
              variant="ghost"
              disabled={busy !== null || !on}
              onClick={() => void buy(code, label)}
            >
              {label} · {price}웹전
            </Button>
          ))}
        </div>
        <p className="m-0 text-12 text-text-3">
          구매 후 단순 변심 취소는 안 돼요. 같은 리포트(대상·기간)는 24시간 안에
          PDF·CSV를 다시 받아도 차감되지 않아요.
        </p>
      </div>
    </section>
  );
}
