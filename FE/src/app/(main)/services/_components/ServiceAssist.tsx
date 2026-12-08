"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { LaunchCheckModal } from "./LaunchCheckModal";
import { useAiUsage } from "./useAiUsage";

/**
 * 서비스 주소 검사 아래의 선택 도구 줄: WEBTER Launch Check(A-2). 주소 접속·유해성 검사를 통과한 뒤에만 보이고,
 * 쓰지 않아도 등록은 그대로 된다. 실서버 연결일 때만 그린다(목업에는 서버 기능이 없다).
 */
export function ServiceAssist({
  enabled,
  urlOk,
  url,
  serviceId,
}: {
  enabled: boolean;
  urlOk: boolean;
  url: string;
  serviceId?: string;
}) {
  const { usage, reload } = useAiUsage(enabled);
  const [open, setOpen] = useState<"check" | null>(null);
  if (!enabled || !urlOk || !usage || !usage.launchCheckAvailable) return null;
  return (
    <div
      className="flex flex-wrap items-center gap-2 pt-1"
      data-component="service-assist"
    >
      <Button size="sm" variant="ghost" onClick={() => setOpen("check")}>
        <Icon name="check" size={14} />
        Launch Check
      </Button>
      <span className="text-12 text-muted">
        선택 기능이에요. 점수와 무관하게 등록할 수 있어요.
      </span>
      {open === "check" && (
        <LaunchCheckModal
          url={url}
          serviceId={serviceId}
          remaining={usage.launchCheck.remaining}
          onClose={() => setOpen(null)}
          onUsed={reload}
        />
      )}
    </div>
  );
}
