"use client";

import { useCallback, useState } from "react";
import { ApiError } from "@/api/errors";
import {
  CAMPAIGN_CHANNELS,
  CAMPAIGN_NAME_MAX,
  type Campaign,
  type CampaignChannel,
} from "@/api/campaignTypes";
import { campaignApi } from "@/api/real/campaignApi";
import { Button } from "@/components/ui/Button";
import { copyText } from "@/lib/copyText";
import { inputClass, selectClass } from "@/components/ui/field";
import { useWtUi } from "@/providers/context";

const STATUS_LABEL: Record<string, string> = {
  ACTIVE: "진행 중",
  INACTIVE: "꺼짐",
  ENDED: "종료",
  ADMIN_DISABLED: "운영 정책으로 비활성",
  EXPIRED: "만료",
};

function message(e: unknown): string {
  if (e instanceof ApiError) {
    if (e.code === "CAMPAIGN_403_02")
      return "운영 정책에 따라 비활성화되어 다시 켤 수 없어요.";
    if (e.code === "CAMPAIGN_403_01")
      return "팀 소유 서비스·컬렉션에는 캠페인을 만들 수 없어요.";
    if (e.code === "CAMPAIGN_409_01")
      return "진행 중인 캠페인은 한 대상에 최대 20개까지 만들 수 있어요.";
    if (e.code === "CAMPAIGN_409_02")
      return "종료된 캠페인은 다시 켤 수 없어요.";
    return e.message;
  }
  return "요청을 처리하지 못했어요.";
}

/**
 * 캠페인 관리(개인 소유 서비스·컬렉션 제작자). 캠페인마다 고유 추적 링크와 관리형 QR 코드 주소가 있다.
 * 홍보 채널은 제작자가 고른 라벨일 뿐 실제 접속 출처를 뜻하지 않고, QR 코드 유입은 QR 코드 주소 접속 수이지 스캔 수가 아니다.
 */
export function CampaignPanel({
  type,
  targetId,
  origin,
  campaigns,
  onChange,
}: {
  type: "SERVICE" | "COLLECTION";
  targetId: string;
  origin: string;
  campaigns: Campaign[] | null;
  onChange: (list: Campaign[]) => void;
}) {
  const wt = useWtUi();
  const [name, setName] = useState("");
  const [channel, setChannel] = useState<CampaignChannel>("SNS");
  const [endsAt, setEndsAt] = useState("");
  const [busy, setBusy] = useState(false);

  const replace = useCallback(
    (next: Campaign) =>
      onChange((campaigns ?? []).map((c) => (c.id === next.id ? next : c))),
    [campaigns, onChange],
  );
  const run = async (job: () => Promise<void>) => {
    if (busy) return;
    setBusy(true);
    try {
      await job();
    } catch (e) {
      wt.toast(message(e), { err: true });
    } finally {
      setBusy(false);
    }
  };

  const create = () =>
    run(async () => {
      const trimmed = name.trim();
      if (!trimmed)
        return wt.toast("캠페인 이름을 입력해 주세요.", { err: true });
      const created = await campaignApi.create({
        targetType: type,
        targetId,
        name: trimmed,
        channel,
        endsAt: endsAt ? new Date(`${endsAt}T23:59:59`).toISOString() : null,
      });
      onChange([created, ...(campaigns ?? [])]);
      setName("");
      setEndsAt("");
      wt.toast("캠페인을 만들었어요.");
    });

  const copy = (c: Campaign) =>
    run(async () => {
      try {
        await copyText(`${origin}${c.link.path}`);
        wt.toast("캠페인 링크를 복사했어요.");
      } catch {
        wt.toast("링크를 복사하지 못했어요.", { err: true });
      }
    });

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-border p-4">
      <p className="m-0 text-13 font-bold">홍보 캠페인</p>
      <p className="m-0 text-12 text-muted">
        캠페인마다 추적 링크와 QR 코드 주소가 따로 생겨요. 홍보 채널은 직접
        고르는 분류이고, QR 코드 유입은 QR 코드 주소로 접속한 수예요.
      </p>
      <div className="flex flex-wrap gap-2">
        <input
          className={`${inputClass} min-w-0 flex-1`}
          aria-label="캠페인 이름"
          maxLength={CAMPAIGN_NAME_MAX}
          placeholder={`캠페인 이름(최대 ${CAMPAIGN_NAME_MAX}자)`}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
        <select
          className={`${selectClass} w-auto`}
          aria-label="홍보 채널"
          value={channel}
          onChange={(e) => setChannel(e.target.value as CampaignChannel)}
        >
          {CAMPAIGN_CHANNELS.map((c) => (
            <option key={c.value} value={c.value}>
              {c.label}
            </option>
          ))}
        </select>
        <label className="inline-flex items-center gap-2 text-13 text-muted">
          종료일(선택)
          <input
            type="date"
            className={`${inputClass} w-auto`}
            value={endsAt}
            onChange={(e) => setEndsAt(e.target.value)}
          />
        </label>
        <Button size="sm" onClick={create} disabled={busy}>
          만들기
        </Button>
      </div>
      <p className="m-0 text-12 text-muted">
        종료일을 정하면 그날 23:59까지 링크·QR이 동작하고 이후 자동으로
        종료돼요. 비워 두면 직접 종료할 때까지 계속돼요.
      </p>
      {campaigns === null ? (
        <p className="m-0 text-13 text-muted">불러오는 중…</p>
      ) : campaigns.length === 0 ? (
        <p className="m-0 text-13 text-muted">아직 캠페인이 없어요.</p>
      ) : (
        <ul className="m-0 flex list-none flex-col gap-3 p-0">
          {campaigns.map((c) => (
            <CampaignRow
              key={`${c.id}|${c.name}|${c.channel}|${c.qr.expiresAt}`}
              c={c}
              busy={busy}
              onCopy={() => copy(c)}
              onRename={(n, ch) =>
                run(async () =>
                  replace(
                    await campaignApi.update(c.id, { name: n, channel: ch }),
                  ),
                )
              }
              onActive={(a) =>
                run(async () => replace(await campaignApi.setActive(c.id, a)))
              }
              onEnd={() =>
                run(async () => replace(await campaignApi.end(c.id)))
              }
              onQr={(a, exp) =>
                run(async () => replace(await campaignApi.setQr(c.id, a, exp)))
              }
            />
          ))}
        </ul>
      )}
    </div>
  );
}

function CampaignRow({
  c,
  busy,
  onCopy,
  onRename,
  onActive,
  onEnd,
  onQr,
}: {
  c: Campaign;
  busy: boolean;
  onCopy: () => void;
  onRename: (name: string, channel: CampaignChannel) => void;
  onActive: (active: boolean) => void;
  onEnd: () => void;
  onQr: (active: boolean, expiresAt: string | null) => void;
}) {
  const [name, setName] = useState(c.name);
  const [channel, setChannel] = useState<CampaignChannel>(c.channel);
  const [expiry, setExpiry] = useState(c.qr.expiresAt?.slice(0, 10) ?? "");
  const ended = c.status === "ENDED";
  const locked = c.status === "ADMIN_DISABLED";
  const dirty = name.trim() !== c.name || channel !== c.channel;
  return (
    <li className="flex flex-col gap-2 border-t border-border pt-3 first:border-t-0 first:pt-0">
      <div className="flex flex-wrap items-center gap-2">
        <input
          className={`${inputClass} min-w-0 flex-1`}
          aria-label="캠페인 이름 수정"
          maxLength={CAMPAIGN_NAME_MAX}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
        <select
          className={`${selectClass} w-auto`}
          aria-label="홍보 채널 수정"
          value={channel}
          onChange={(e) => setChannel(e.target.value as CampaignChannel)}
        >
          {CAMPAIGN_CHANNELS.map((o) => (
            <option key={o.value} value={o.value}>
              {o.label}
            </option>
          ))}
        </select>
        <Button
          size="sm"
          variant="ghost"
          disabled={busy || !dirty || !name.trim()}
          onClick={() => onRename(name.trim(), channel)}
        >
          저장
        </Button>
      </div>
      <p className="m-0 text-12 text-muted">
        상태: {STATUS_LABEL[c.status] ?? c.status} · QR 코드:{" "}
        {STATUS_LABEL[c.qr.status] ?? c.qr.status}
        {c.qr.expiresAt
          ? ` (만료 ${c.qr.expiresAt.slice(0, 10)})`
          : " (무기한)"}
        {c.endsAt ? ` · 종료일 ${c.endsAt.slice(0, 10)}` : ""}
      </p>
      <div className="flex flex-wrap items-center gap-2">
        <Button size="sm" variant="ghost" onClick={onCopy} disabled={busy}>
          링크 복사
        </Button>
        {!ended && (
          <Button
            size="sm"
            variant="ghost"
            disabled={busy || locked}
            onClick={() => onActive(c.status !== "ACTIVE")}
          >
            {c.status === "ACTIVE" ? "끄기" : "켜기"}
          </Button>
        )}
        {!ended && (
          <Button size="sm" variant="ghost" disabled={busy} onClick={onEnd}>
            종료
          </Button>
        )}
      </div>
      {!ended && (
        <div className="flex flex-wrap items-center gap-2 text-12">
          <span className="text-muted">QR 코드 만료일(선택)</span>
          <input
            type="date"
            className={`${inputClass} w-auto`}
            aria-label="QR 코드 만료일"
            value={expiry}
            disabled={c.qr.adminDisabled || locked}
            onChange={(e) => setExpiry(e.target.value)}
          />
          <Button
            size="sm"
            variant="ghost"
            disabled={busy || c.qr.adminDisabled || locked}
            onClick={() =>
              onQr(
                true,
                expiry ? new Date(`${expiry}T23:59:59`).toISOString() : null,
              )
            }
          >
            {c.qr.active ? "만료일 저장" : "QR 코드 켜기"}
          </Button>
          {c.qr.active && (
            <Button
              size="sm"
              variant="ghost"
              disabled={busy || c.qr.adminDisabled || locked}
              onClick={() => onQr(false, c.qr.expiresAt)}
            >
              QR 코드만 끄기
            </Button>
          )}
        </div>
      )}
    </li>
  );
}
