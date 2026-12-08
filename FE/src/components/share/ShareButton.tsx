"use client";

import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Modal } from "@/components/ui/Modal";
import { selectClass } from "@/components/ui/field";
import {
  readCampaignRef,
  shareUrl,
  type ShareMethod,
  type ShareTargetType,
} from "@/domain/shareTarget";
import { realAuth } from "@/api/auth/config";
import type { Campaign } from "@/api/campaignTypes";
import { campaignApi } from "@/api/real/campaignApi";
import { CampaignPanel } from "@/components/share/CampaignPanel";
import { PromoImagePanel } from "@/components/share/PromoImagePanel";
import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { ownTrack } from "@/components/analytics/OwnAnalytics";
import { copyText } from "@/lib/copyText";
import { makeQrPng } from "@/lib/qrImage";
import { useWtUi } from "@/providers/context";

interface ShareTarget {
  type: ShareTargetType;
  /** 대상의 불변 식별자 */
  id: string;
  /** 기존 상세 주소(쿼리 포함 가능). 불변 식별자 기반 경로여야 한다 */
  path: string;
  title: string;
  /** 공개 대상일 때만 외부 분석 이벤트를 보낸다 */
  isPublic?: boolean;
  /** 개인 소유 서비스·컬렉션의 제작자에게만 캠페인 관리와 캠페인 QR 코드 선택을 보여 준다(서버가 소유권을 다시 검증한다) */
  campaignOwner?: boolean;
  /** 서비스일 때 기본 SNS 홍보 이미지에 쓰는 등록 정보 */
  promo?: { name: string; tagline: string; thumbUrl: string | null };
}

const LABEL: Record<ShareTargetType, string> = {
  service: "서비스",
  collection: "컬렉션",
  profile: "프로필",
  team: "팀",
};

/** 공유 버튼. 누르면 링크 복사·QR 코드·기기 공유를 한곳에서 제공한다 */
export function ShareButton({
  target,
  iconOnly = false,
  className,
  iconSize = 15,
  iconStroke,
}: {
  target: ShareTarget;
  iconOnly?: boolean;
  className?: string;
  iconSize?: number;
  iconStroke?: number;
}) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button
        variant="ghost"
        size="sm"
        aria-label={`${LABEL[target.type]} 공유`}
        data-tip="공유"
        className={className}
        onClick={() => setOpen(true)}
      >
        <Icon name="external" size={iconSize} stroke={iconStroke} />
        {iconOnly ? null : "공유"}
      </Button>
      {open && <ShareDialog target={target} onClose={() => setOpen(false)} />}
    </>
  );
}

function ShareDialog({
  target,
  onClose,
}: {
  target: ShareTarget;
  onClose: () => void;
}) {
  const wt = useWtUi();
  const [origin] = useState(() => window.location.origin);
  const [manualUrl, setManualUrl] = useState<string | null>(null);
  const [qr, setQr] = useState<{ url: string; blob: Blob } | null>(null);
  const [qrFailed, setQrFailed] = useState(false);
  const busy = useRef(false);
  const canNative = typeof navigator !== "undefined" && "share" in navigator;
  // 캠페인 주소로 들어온 사람이 다시 공유하면 처음 발급된 캠페인 식별(cid)을 이어 붙인다
  const [inherited] = useState(
    () => readCampaignRef(window.location.search)?.id ?? null,
  );
  const manage =
    realAuth &&
    target.campaignOwner === true &&
    (target.type === "service" || target.type === "collection");
  const [campaigns, setCampaigns] = useState<Campaign[] | null>(null);
  const [showCampaigns, setShowCampaigns] = useState(false);
  const [qrChoice, setQrChoice] = useState<"default" | number>("default");
  useEffect(() => {
    if (!manage) return;
    let alive = true;
    campaignApi
      .list(target.type === "service" ? "SERVICE" : "COLLECTION", target.id)
      .then((list) => alive && setCampaigns(list))
      .catch(() => alive && setCampaigns([]));
    return () => {
      alive = false;
    };
  }, [manage, target.type, target.id]);
  // 켜져 있는 캠페인의 QR 코드만 고를 수 있다. 선택한 캠페인이 꺼지거나 종료되면 기본 QR 코드로 돌아간다
  const qrChoices = (campaigns ?? []).filter(
    (c) => c.status === "ACTIVE" && c.qr.active,
  );
  const chosen =
    qrChoice === "default"
      ? null
      : (qrChoices.find((c) => c.id === qrChoice) ?? null);
  const qrTarget = chosen
    ? `${origin}${chosen.qr.path}`
    : shareUrl(origin, target.path, "qr", inherited);

  useEffect(() => {
    let alive = true;
    let objectUrl: string | null = null;
    makeQrPng(qrTarget)
      .then((blob) => {
        if (!alive) return;
        objectUrl = URL.createObjectURL(blob);
        setQr({ url: objectUrl, blob });
      })
      .catch(() => alive && setQrFailed(true));
    return () => {
      alive = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [qrTarget]);

  const emit = (
    name: "share_link_copied" | "qr_downloaded" | "native_share_completed",
    method: string,
  ) => {
    if (target.isPublic === false) return;
    // 자체 상세 분석(별도 동의)에도 기록한다. 외부 분석과는 독립이다
    ownTrack({
      type: name,
      targetType: target.type.toUpperCase() as "SERVICE",
      targetId: target.id,
      shareMethod:
        method === "link" || method === "qr" ? method : "native_share",
    });
    trackAnalyticsEvent(name, {
      target_type: target.type,
      share_method: method,
    });
  };

  const copy = async () => {
    if (busy.current) return;
    busy.current = true;
    const url = shareUrl(origin, target.path, "link", inherited);
    try {
      await copyText(url);
      emit("share_link_copied", "link");
      wt.toast("링크를 복사했어요.");
    } catch {
      setManualUrl(url);
      wt.toast("링크를 복사하지 못했어요. 주소를 직접 복사해 주세요.", {
        err: true,
      });
    } finally {
      busy.current = false;
    }
  };

  const download = () => {
    if (!qr) return;
    const a = document.createElement("a");
    a.href = qr.url;
    a.download = `webter-${target.type}-qr.png`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    emit("qr_downloaded", "qr");
  };

  const nativeShare = async () => {
    if (busy.current) return;
    busy.current = true;
    const method: ShareMethod = "native_share";
    try {
      await navigator.share({
        title: target.title,
        url: shareUrl(origin, target.path, method, inherited),
      });
      emit("native_share_completed", "native_share");
    } catch (e) {
      // 사용자가 공유 창을 닫은 것은 오류가 아니다
      if (!(e instanceof DOMException && e.name === "AbortError"))
        wt.toast("공유하지 못했어요. 링크 복사를 이용해 주세요.", {
          err: true,
        });
    } finally {
      busy.current = false;
    }
  };

  return (
    <Modal onClose={onClose} width={400} labelledBy="share-title">
      <div className="flex flex-col gap-4 p-5">
        <h2 id="share-title" className="m-0 text-18 font-bold">
          {target.type === "profile"
            ? `${target.title}의 프로필 공유`
            : `${LABEL[target.type]} 공유`}
        </h2>
        {target.type !== "profile" && (
          <p className="m-0 line-clamp-2 text-14 text-muted">{target.title}</p>
        )}
        <div className="flex flex-wrap gap-2">
          <Button variant="ghost" size="sm" onClick={copy}>
            <Icon name="copy" size={15} />
            링크 복사
          </Button>
          {canNative && (
            <Button variant="ghost" size="sm" onClick={nativeShare}>
              <Icon name="external" size={15} />
              기기로 공유
            </Button>
          )}
        </div>
        {manualUrl && (
          <input
            readOnly
            value={manualUrl}
            aria-label="공유 주소"
            className="h-ctl-md w-full rounded-md border border-border bg-card px-3 font-mono text-13 select-all"
            onFocus={(e) => e.currentTarget.select()}
          />
        )}
        <div className="flex flex-col items-center gap-3 rounded-lg border border-border p-4">
          {manage && (
            <select
              className={`${selectClass} w-full`}
              aria-label="QR 코드 선택"
              value={chosen ? chosen.id : "default"}
              onChange={(e) =>
                setQrChoice(
                  e.target.value === "default"
                    ? "default"
                    : Number(e.target.value),
                )
              }
            >
              <option value="default">기본 QR 코드(무기한)</option>
              {qrChoices.map((c) => (
                <option key={c.id} value={c.id}>
                  캠페인 QR 코드 · {c.name}
                </option>
              ))}
            </select>
          )}
          {qr ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img
              src={qr.url}
              alt={`${target.title} QR 코드`}
              width={200}
              height={200}
              className="size-[200px]"
            />
          ) : (
            <div className="grid size-[200px] place-items-center text-13 text-muted">
              {qrFailed ? "QR 코드를 만들지 못했어요." : "QR 코드만드는 중…"}
            </div>
          )}
          <Button variant="ghost" size="sm" onClick={download} disabled={!qr}>
            <Icon name="upload" size={15} />
            QR 코드 이미지 저장
          </Button>
        </div>
        {manage && target.type === "service" && target.promo && (
          <PromoImagePanel
            name={target.promo.name}
            tagline={target.promo.tagline}
            thumbUrl={target.promo.thumbUrl}
            qrUrl={qrTarget}
          />
        )}
        {manage && (
          <>
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setShowCampaigns((v) => !v)}
            >
              {showCampaigns ? "홍보 캠페인 관리 닫기" : "홍보 캠페인 관리"}
            </Button>
            {showCampaigns && (
              <CampaignPanel
                type={target.type === "service" ? "SERVICE" : "COLLECTION"}
                targetId={target.id}
                origin={origin}
                campaigns={campaigns}
                onChange={setCampaigns}
              />
            )}
          </>
        )}
      </div>
    </Modal>
  );
}
