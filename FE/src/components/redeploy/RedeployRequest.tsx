"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { redeployApi, type RedeploySummary } from "@/api/social";
import { Button } from "@/components/ui/Button";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";

/**
 * 운영 중지 서비스의 “다시 쓰고 싶어요” 요청. 방문자는 요청·취소하고, 제작자(팀이면 구성원)는 인원만 본다.
 * 요청자 명단은 제작자에게도 보이지 않는다. 요청은 알림용이며 실제 배포를 실행하지 않는다.
 * 서비스가 운영 중으로 돌아오면 요청이 완료되어 아무것도 그리지 않는다.
 */
export function RedeployRequest({
  sid,
  maker,
}: {
  sid: string;
  maker: boolean;
}) {
  const wt = useWt();
  const key = `${sid}|${wt.me?.id ?? ""}`;
  const state = useLoad(() => redeployApi.summary(sid), key);
  const [override, setOverride] = useState<{
    key: string;
    value: RedeploySummary;
  }>();
  const [busy, setBusy] = useState(false);
  const summary =
    override?.key === key
      ? override.value
      : state.status === "ready"
        ? state.data
        : null;
  if (!summary?.stopped) return null;
  const act = () =>
    wt.requireLogin(() => {
      if (busy) return;
      setBusy(true);
      const cancel = summary.viewerRequested;
      (cancel ? redeployApi.cancel(sid) : redeployApi.request(sid))
        .then(
          (next) => {
            setOverride({ key, value: next });
            wt.toast(
              cancel
                ? "요청을 취소했어요."
                : "요청을 보냈어요. 운영이 다시 시작되면 알려 드려요.",
            );
          },
          (e) =>
            wt.toast(
              failureText(
                cancel ? "요청을 취소하지" : "요청을 보내지",
                toApiError(e),
              ),
            ),
        )
        .finally(() => setBusy(false));
    }, "요청을 보내려면 로그인이 필요해요.");
  return (
    <span
      className="inline-flex flex-wrap items-center gap-2.5"
      data-component="redeploy-request"
    >
      <span className="text-13 text-text-2">
        다시 쓰고 싶은 사용자{" "}
        <b className="font-extrabold text-ink tabular-nums">
          {summary.requestCount}명
        </b>
      </span>
      {!maker && (
        <Button
          size="sm"
          variant={summary.viewerRequested ? "ghost" : "primary"}
          disabled={busy}
          onClick={act}
        >
          {summary.viewerRequested ? "요청 취소" : "다시 쓰고 싶어요"}
        </Button>
      )}
    </span>
  );
}
