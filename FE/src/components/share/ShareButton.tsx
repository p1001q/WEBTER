"use client";

import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Modal } from "@/components/ui/Modal";
import {
  shareUrl,
  type ShareMethod,
  type ShareTargetType,
} from "@/domain/shareTarget";
import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { ownTrack } from "@/components/analytics/OwnAnalytics";
import { copyText } from "@/lib/copyText";
import { makeQrPng } from "@/lib/qrImage";
import { useWt } from "@/providers/context";

interface ShareTarget {
  type: ShareTargetType;
  /** 대상의 불변 식별자 */
  id: string;
  /** 기존 상세 주소(쿼리 포함 가능). 불변 식별자 기반 경로여야 한다 */
  path: string;
  title: string;
  /** 공개 대상일 때만 외부 분석 이벤트를 보낸다 */
  isPublic?: boolean;
}

const LABEL: Record<ShareTargetType, string> = {
  service: "서비스",
  collection: "모음터",
  profile: "프로필",
  team: "팀",
};

/** 공유 버튼. 누르면 링크 복사·QR·기기 공유를 한곳에서 제공한다 */
export function ShareButton({
  target,
  iconOnly = false,
}: {
  target: ShareTarget;
  iconOnly?: boolean;
}) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button
        variant="ghost"
        size="sm"
        aria-label={`${LABEL[target.type]} 공유`}
        title="공유"
        onClick={() => setOpen(true)}
      >
        <Icon name="link" size={15} />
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
  const wt = useWt();
  const [origin] = useState(() => window.location.origin);
  const [manualUrl, setManualUrl] = useState<string | null>(null);
  const [qr, setQr] = useState<{ url: string; blob: Blob } | null>(null);
  const [qrFailed, setQrFailed] = useState(false);
  const busy = useRef(false);
  const canNative = typeof navigator !== "undefined" && "share" in navigator;
  const qrTarget = shareUrl(origin, target.path, "qr");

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
    const url = shareUrl(origin, target.path, "link");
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
        url: shareUrl(origin, target.path, method),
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
          {LABEL[target.type]} 공유
        </h2>
        <p className="m-0 line-clamp-2 text-14 text-muted">{target.title}</p>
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
              {qrFailed ? "QR을 만들지 못했어요." : "QR 만드는 중…"}
            </div>
          )}
          <Button variant="ghost" size="sm" onClick={download} disabled={!qr}>
            <Icon name="upload" size={15} />
            QR 이미지 저장
          </Button>
        </div>
      </div>
    </Modal>
  );
}
