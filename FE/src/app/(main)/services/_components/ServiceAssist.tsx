"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { AutofillModal } from "./AutofillModal";
import { LaunchCheckModal } from "./LaunchCheckModal";
import type { FormState } from "./serviceFormState";
import { useAiUsage } from "./useAiUsage";

/**
 * 서비스 주소 검사 아래의 선택 도구 줄: AI 자동 채우기. 주소 접속·유해성 검사를 통과한 뒤에만 보이고,
 * 쓰지 않아도 등록은 그대로 된다. 실서버 연결일 때만 그린다(목업에는 서버 기능이 없다).
 */
export function ServiceAssist({
  enabled,
  urlOk,
  url,
  serviceId,
  form,
  onApply,
}: {
  enabled: boolean;
  urlOk: boolean;
  url: string;
  serviceId?: string;
  /** 현재 양식 값(AI 제안은 비어 있는 항목에만 반영한다) */
  form: FormState;
  onApply: (patch: Partial<FormState>) => void;
}) {
  const { usage, reload } = useAiUsage(enabled);
  const [open, setOpen] = useState(false);
  const [check, setCheck] = useState(false);
  if (!enabled || !urlOk) return null;
  const ai = !!usage?.aiAvailable;
  return (
    <div
      className="flex flex-wrap items-center gap-2 pt-1"
      data-component="service-assist"
    >
      {ai && (
        <Button size="sm" variant="ghost" onClick={() => setOpen(true)}>
          <Icon name="spark" size={14} />
          AI 자동 채우기
        </Button>
      )}
      <Button size="sm" variant="ghost" onClick={() => setCheck(true)}>
        <Icon name="gauge" size={14} />
        Launch Check
      </Button>
      <span className="text-12 text-muted">
        선택 기능이에요. 쓰지 않아도 등록할 수 있어요.
      </span>
      {check && <LaunchCheckModal url={url} onClose={() => setCheck(false)} />}
      {ai && usage && open && (
        <AutofillModal
          url={url}
          serviceId={serviceId}
          form={form}
          remaining={usage.autofill.remaining}
          onClose={() => setOpen(false)}
          onUsed={reload}
          onApply={onApply}
        />
      )}
    </div>
  );
}
