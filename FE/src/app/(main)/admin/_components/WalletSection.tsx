"use client";

import { useRef, useState, type FormEvent } from "react";
import { toApiError } from "@/api/errors";
import { adminWalletApi } from "@/api/real/walletApi";
import {
  HYPE_END_LABEL,
  TX_KIND_LABEL,
  TX_REASON_LABEL,
  type AdminWalletLookup,
  type ChargeProduct,
  type HypeMine,
  type WalletKind,
  type WalletSettings,
} from "@/api/walletTypes";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { Switch } from "@/components/ui/Switch";
import { boxClass } from "@/components/ui/box";
import {
  fieldClass,
  inputClass,
  labelClass,
  selectClass,
} from "@/components/ui/field";
import { AdminQuery, dateTime } from "./AdminShared";

const won = (n: number) => n.toLocaleString("ko-KR");

/** 웹전·하입 관리: 보상량·상품 가격·판매 여부, 지급·회수, 테스트 계정 승인, 하입 현황. 모든 변경은 사유와 함께 조치 이력에 남는다. */
export function WalletSection() {
  return (
    <div className="grid gap-6">
      <AdminQuery load={adminWalletApi.settings}>
        {(d) => <Settings initial={d.settings} products={d.products} />}
      </AdminQuery>
      <Lookup />
      <TestAccounts />
      <AdminQuery load={adminWalletApi.hypes}>
        {(list) => <Hypes initial={list} />}
      </AdminQuery>
    </div>
  );
}

function useAction() {
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const run = async (job: () => Promise<string>) => {
    if (busy) return;
    setBusy(true);
    setMsg(null);
    try {
      setMsg({ ok: true, text: await job() });
    } catch (e) {
      setMsg({ ok: false, text: toApiError(e).message });
    } finally {
      setBusy(false);
    }
  };
  return { busy, msg, run };
}

function Msg({ msg }: { msg: { ok: boolean; text: string } | null }) {
  if (!msg) return null;
  return (
    <Note tone={msg.ok ? "navy" : "wine"} role={msg.ok ? "status" : "alert"}>
      {msg.text}
    </Note>
  );
}

function Num({
  label,
  value,
  onChange,
}: {
  label: string;
  value: number;
  onChange: (n: number) => void;
}) {
  return (
    <label className={fieldClass}>
      <span className={labelClass}>{label}</span>
      <input
        className={inputClass}
        type="number"
        min={0}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
      />
    </label>
  );
}

function Reason({
  value,
  onChange,
}: {
  value: string;
  onChange: (v: string) => void;
}) {
  return (
    <label className={fieldClass}>
      <span className={labelClass}>사유(필수)</span>
      <input
        className={inputClass}
        maxLength={200}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        required
      />
    </label>
  );
}

function Settings({
  initial,
  products,
}: {
  initial: WalletSettings;
  products: ChargeProduct[];
}) {
  const [s, setS] = useState(initial);
  const [reason, setReason] = useState("");
  const { busy, msg, run } = useAction();
  const set = <K extends keyof WalletSettings>(k: K, v: WalletSettings[K]) =>
    setS((cur) => ({ ...cur, [k]: v }));
  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!reason.trim()) return;
    void run(async () => {
      await adminWalletApi.updateSettings(s, reason.trim());
      setReason("");
      return "보상·가격 설정을 저장했어요. 이후 거래에만 적용돼요.";
    });
  };
  const sale = (
    label: string,
    k:
      "reportTicketOnSale" | "dayPassOnSale" | "monthPassOnSale" | "hypeOnSale",
  ) => <Switch on={s[k]} onChange={(v) => set(k, v)} label={`${label} 판매`} />;
  return (
    <form className={`${boxClass} grid gap-4 p-4`} onSubmit={submit}>
      <h3 className="m-0 text-16 font-bold">보상·상품 가격·판매 여부</h3>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-3">
        <Num
          label="신규 가입 보상"
          value={s.signupReward}
          onChange={(n) => set("signupReward", n)}
        />
        <Num
          label="첫 서비스 등록 보상"
          value={s.firstServiceReward}
          onChange={(n) => set("firstServiceReward", n)}
        />
        <Num
          label="리포트 1회권"
          value={s.reportTicketPrice}
          onChange={(n) => set("reportTicketPrice", n)}
        />
        <Num
          label="분석 24시간권"
          value={s.dayPassPrice}
          onChange={(n) => set("dayPassPrice", n)}
        />
        <Num
          label="분석 30일권"
          value={s.monthPassPrice}
          onChange={(n) => set("monthPassPrice", n)}
        />
        <Num
          label="하입 24시간"
          value={s.hypePrice}
          onChange={(n) => set("hypePrice", n)}
        />
      </div>
      <div className="flex flex-wrap gap-x-6 gap-y-2">
        {sale("리포트 1회권", "reportTicketOnSale")}
        {sale("분석 24시간권", "dayPassOnSale")}
        {sale("분석 30일권", "monthPassOnSale")}
        {sale("하입", "hypeOnSale")}
      </div>
      <p className="m-0 text-12 text-text-3">
        판매 중지는 신규·연장 구매만 막고 이미 산 이용권·하입은 만료까지
        유지돼요.
      </p>
      <Reason value={reason} onChange={setReason} />
      <Msg msg={msg} />
      <div>
        <Button type="submit" disabled={busy || !reason.trim()}>
          저장
        </Button>
      </div>
      <h3 className="m-0 mt-2 text-16 font-bold">테스트 충전 상품</h3>
      <div className="grid gap-3">
        {products.map((p) => (
          <ProductRow key={p.id} product={p} />
        ))}
      </div>
    </form>
  );
}

function ProductRow({ product }: { product: ChargeProduct }) {
  const [p, setP] = useState(product);
  const [reason, setReason] = useState("");
  const { busy, msg, run } = useAction();
  return (
    <div className="grid gap-2 border-t border-light pt-3">
      <div className="grid grid-cols-2 items-end gap-3 lg:grid-cols-4">
        <Num
          label="결제 금액(원)"
          value={p.amountKrw}
          onChange={(n) => setP({ ...p, amountKrw: n })}
        />
        <Num
          label="지급 웹전"
          value={p.webjeon}
          onChange={(n) => setP({ ...p, webjeon: n })}
        />
        <Switch
          on={p.onSale}
          onChange={(v) => setP({ ...p, onSale: v })}
          label="판매"
        />
      </div>
      <div className="grid grid-cols-[1fr_auto] items-end gap-3">
        <Reason value={reason} onChange={setReason} />
        <Button
          type="button"
          variant="ghost"
          disabled={busy || !reason.trim()}
          onClick={() =>
            void run(async () => {
              await adminWalletApi.updateProduct(p.id, p, reason.trim());
              setReason("");
              return "상품을 저장했어요. 이미 만든 주문에는 적용되지 않아요.";
            })
          }
        >
          상품 저장
        </Button>
      </div>
      <Msg msg={msg} />
    </div>
  );
}

function Lookup() {
  const [key, setKey] = useState("");
  const [found, setFound] = useState<AdminWalletLookup | null>(null);
  const [amount, setAmount] = useState(10);
  const [wallet, setWallet] = useState<WalletKind>("OPERATING");
  const [reason, setReason] = useState("");
  const { busy, msg, run } = useAction();
  const requestKey = useRef<string | null>(null);
  const search = (e: FormEvent) => {
    e.preventDefault();
    void run(async () => {
      setFound(await adminWalletApi.lookup(key.trim()));
      return "조회했어요.";
    });
  };
  const move = (action: "grant" | "revoke") =>
    run(async () => {
      if (!found) return "";
      // 같은 조작의 재시도는 한 번만 반영되도록 요청 키를 유지하고, 성공하면 비운다
      requestKey.current ??= crypto.randomUUID();
      await adminWalletApi.move(action, {
        userId: found.userId,
        wallet,
        amount,
        reason: reason.trim(),
        requestKey: requestKey.current,
      });
      requestKey.current = null;
      setReason("");
      setFound(await adminWalletApi.lookup(found.userId));
      return action === "grant" ? "지급했어요." : "회수했어요.";
    });
  return (
    <div className={`${boxClass} grid gap-3 p-4`}>
      <h3 className="m-0 text-16 font-bold">회원 웹전 조회·지급·회수</h3>
      <form className="flex flex-wrap items-end gap-2" onSubmit={search}>
        <label className={fieldClass}>
          <span className={labelClass}>공개 아이디 또는 회원 ID</span>
          <input
            className={inputClass}
            value={key}
            onChange={(e) => setKey(e.target.value)}
            required
          />
        </label>
        <Button type="submit" variant="ghost" disabled={busy || !key.trim()}>
          조회
        </Button>
      </form>
      <Msg msg={msg} />
      {found && (
        <div className="grid gap-3">
          <p className="m-0 text-14">
            <b>{found.nickname}</b> (@{found.username}) · 내 웹전{" "}
            {won(found.operatingBalance)}
            {found.testAccount
              ? ` · 테스트 웹전 ${won(found.testBalance ?? 0)}`
              : ""}
          </p>
          <div className="grid grid-cols-2 items-end gap-3 lg:grid-cols-4">
            <label className={fieldClass}>
              <span className={labelClass}>지갑</span>
              <select
                className={selectClass}
                value={wallet}
                onChange={(e) => setWallet(e.target.value as WalletKind)}
              >
                <option value="OPERATING">내 웹전(운영)</option>
                <option value="TEST" disabled={!found.testAccount}>
                  테스트 웹전
                </option>
              </select>
            </label>
            <Num label="수량" value={amount} onChange={setAmount} />
            <div className="col-span-2">
              <Reason value={reason} onChange={setReason} />
            </div>
          </div>
          <div className="flex gap-2">
            <Button
              disabled={busy || !reason.trim() || amount < 1}
              onClick={() => void move("grant")}
            >
              지급
            </Button>
            <Button
              variant="danger"
              disabled={busy || !reason.trim() || amount < 1}
              onClick={() => void move("revoke")}
            >
              회수
            </Button>
          </div>
          <p className="m-0 text-12 text-text-3">
            잔액이 부족하면 일부만 회수하지 않고 전체를 거절해요.
          </p>
          <ul className="m-0 list-none divide-y divide-light p-0 text-13">
            {found.recent.map((t) => (
              <li key={t.id} className="flex gap-3 py-1.5">
                <span className="w-16 text-muted">
                  {t.wallet === "TEST" ? "테스트" : "운영"}
                </span>
                <span className="w-10 font-semibold">
                  {TX_KIND_LABEL[t.kind]}
                </span>
                <span className="min-w-0 flex-1 truncate">
                  {TX_REASON_LABEL[t.reason] ?? t.reason}
                  {t.memo ? ` · ${t.memo}` : ""}
                </span>
                <span className="tabular-nums">
                  {t.amount > 0 ? "+" : ""}
                  {won(t.amount)}
                </span>
                <span className="text-text-3">{dateTime(t.createdAt)}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}

function TestAccounts() {
  return (
    <AdminQuery load={adminWalletApi.testAccounts}>
      {(list) => <TestAccountList initial={list} />}
    </AdminQuery>
  );
}

function TestAccountList({
  initial,
}: {
  initial: Awaited<ReturnType<typeof adminWalletApi.testAccounts>>;
}) {
  const [list, setList] = useState(initial);
  const [userId, setUserId] = useState("");
  const [reason, setReason] = useState("");
  const { busy, msg, run } = useAction();
  const refresh = async () => setList(await adminWalletApi.testAccounts());
  const change = (id: string, approved: boolean) =>
    run(async () => {
      await adminWalletApi.approve(id, approved, reason.trim());
      setReason("");
      await refresh();
      return approved ? "테스트 계정으로 승인했어요." : "승인을 철회했어요.";
    });
  return (
    <div className={`${boxClass} grid gap-3 p-4`}>
      <h3 className="m-0 text-16 font-bold">테스트 계정</h3>
      <p className="m-0 text-12 text-text-3">
        승인된 계정만 테스트 지갑 충전과 이용권 테스트 모드를 쓸 수 있어요.
        철회해도 지갑과 거래 내역은 남아요.
      </p>
      <div className="grid grid-cols-1 items-end gap-3 lg:grid-cols-[1fr_1fr_auto]">
        <label className={fieldClass}>
          <span className={labelClass}>회원 ID</span>
          <input
            className={inputClass}
            value={userId}
            onChange={(e) => setUserId(e.target.value)}
          />
        </label>
        <Reason value={reason} onChange={setReason} />
        <Button
          disabled={busy || !reason.trim() || !userId.trim()}
          onClick={() => void change(userId.trim(), true)}
        >
          승인
        </Button>
      </div>
      <Msg msg={msg} />
      <ul className="m-0 list-none divide-y divide-light p-0 text-13">
        {list.map((a) => (
          <li key={a.userId} className="flex items-center gap-3 py-2">
            <span className="min-w-0 flex-1 truncate">
              <b>{a.nickname}</b> (@{a.username}) · {a.userId}
            </span>
            <span className="text-text-3">
              {a.testMode ? "테스트 모드" : "일반 모드"}
            </span>
            <Button
              size="sm"
              variant="ghost"
              disabled={busy || !reason.trim()}
              onClick={() => void change(a.userId, false)}
            >
              철회
            </Button>
          </li>
        ))}
        {list.length === 0 && (
          <li className="py-2 text-muted">승인된 테스트 계정이 없어요.</li>
        )}
      </ul>
    </div>
  );
}

function Hypes({ initial }: { initial: HypeMine[] }) {
  const [list, setList] = useState(initial);
  const [reason, setReason] = useState("");
  const { busy, msg, run } = useAction();
  const act = (id: number, kind: "stop" | "restore") =>
    run(async () => {
      if (kind === "stop") await adminWalletApi.stopHype(id, reason.trim());
      const refunded =
        kind === "restore"
          ? await adminWalletApi.restoreHype(id, reason.trim())
          : 0;
      setReason("");
      setList(await adminWalletApi.hypes());
      return kind === "stop"
        ? "하입을 중단했어요. 웹전은 반환하지 않아요."
        : `복원했어요(반환 ${won(refunded)}웹전).`;
    });
  return (
    <div className={`${boxClass} grid gap-3 p-4`}>
      <h3 className="m-0 text-16 font-bold">하입 현황</h3>
      <p className="m-0 text-12 text-text-3">
        악성 홍보·정책 위반은 강제 중단(미반환), WEBTER 귀책 오류는 확인 후
        복원(반환)해요. 비공개·운영 중지·제재·삭제는 자동으로 즉시 종료돼요.
      </p>
      <Reason value={reason} onChange={setReason} />
      <Msg msg={msg} />
      <ul className="m-0 list-none divide-y divide-light p-0 text-13">
        {list.map((h) => (
          <li key={h.hypeId} className="flex flex-wrap items-center gap-3 py-2">
            <span className="min-w-0 flex-1">
              <b>
                #{h.hypeId} {h.serviceName}
              </b>
              <span className="block text-text-3">
                {h.status === "ACTIVE"
                  ? "노출 중"
                  : (HYPE_END_LABEL[h.endReason ?? ""] ?? h.status)}{" "}
                · 종료 {dateTime(h.endsAt)} · 노출 {won(h.impressions)} · 상세{" "}
                {won(h.detailMoves)} · 이용하기 {won(h.launches)}
              </span>
            </span>
            {h.status === "ACTIVE" && (
              <Button
                size="sm"
                variant="danger"
                disabled={busy || !reason.trim()}
                onClick={() => void act(h.hypeId, "stop")}
              >
                강제 중단
              </Button>
            )}
            {h.status !== "REFUNDED" && (
              <Button
                size="sm"
                variant="ghost"
                disabled={busy || !reason.trim()}
                onClick={() => void act(h.hypeId, "restore")}
              >
                귀책 복원
              </Button>
            )}
          </li>
        ))}
        {list.length === 0 && (
          <li className="py-2 text-muted">하입 기록이 없어요.</li>
        )}
      </ul>
    </div>
  );
}
