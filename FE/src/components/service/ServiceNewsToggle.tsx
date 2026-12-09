"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { serviceNewsApi } from "@/api/social";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";

/**
 * 서비스 상세의 새소식 알림 받기. 켜면 이 서비스에 제작 일지가 처음 공개되거나 버전이 추가될 때 알림을 받는다.
 * 비로그인은 누르면 로그인 안내가 뜨고, 상태는 로그인한 회원만 서버에서 받아 온다.
 */
export function ServiceNewsToggle({ sid }: { sid: string }) {
  const wt = useWt();
  const key = `${sid}|${wt.me?.id ?? ""}`;
  const state = useLoad(
    () =>
      wt.me
        ? serviceNewsApi.status(sid)
        : Promise.resolve({ subscribed: false }),
    key,
  );
  const [override, setOverride] = useState<{ key: string; on: boolean }>();
  const [busy, setBusy] = useState(false);
  const on =
    override?.key === key
      ? override.on
      : state.status === "ready" && state.data.subscribed;
  const act = () =>
    wt.requireLogin(() => {
      if (busy) return;
      setBusy(true);
      const next = !on;
      (next ? serviceNewsApi.subscribe(sid) : serviceNewsApi.unsubscribe(sid))
        .then(
          (r) => {
            setOverride({ key, on: r.subscribed });
            wt.toast(
              r.subscribed
                ? "새소식 알림을 받아요. 제작 일지나 새 버전이 올라오면 알려 드려요."
                : "새소식 알림을 해제했어요.",
            );
          },
          (e) =>
            wt.toast(
              failureText(
                next ? "알림을 설정하지" : "알림을 해제하지",
                toApiError(e),
              ),
            ),
        )
        .finally(() => setBusy(false));
    }, "새소식 알림을 받으려면 로그인이 필요해요.");
  return (
    <Button
      size="sm"
      variant={on ? "primary" : "ghost"}
      className={on ? "self-start" : "self-start bg-card"}
      aria-pressed={on}
      disabled={busy}
      onClick={act}
      data-component="service-news-toggle"
    >
      <Icon name="bell" size={14} fill={on} />
      {on ? "알림 받는 중" : "알림 받기"}
    </Button>
  );
}
