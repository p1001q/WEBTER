"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import {
  notificationSettingsApi,
  OPTIONAL_NOTIFICATION_LABEL,
  type NotificationSettings,
  type OptionalNotificationType,
} from "@/api/social";
import { Switch } from "@/components/ui/Switch";
import { boxClass } from "@/components/ui/box";
import { Button } from "@/components/ui/Button";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";

/**
 * 알림 수신 설정. 선택형 7종을 종류별로 켜고 끈다(기본은 모두 켜짐). 끄면 그 뒤에 생기는 알림만 받지 않고, 이미 받은 알림은
 * 남으며, 다시 켜도 꺼 둔 동안의 알림은 보내지 않는다. 계정 보안·신고/제재·비공개 문의 답변·필수 운영 안내는 끌 수 없다.
 */
export function NotificationSettingsPanel() {
  const wt = useWt();
  const state = useLoad(() => notificationSettingsApi.get(), wt.me?.id ?? "");
  const [local, setLocal] = useState<
    Partial<Record<OptionalNotificationType, boolean>>
  >({});
  const [busy, setBusy] = useState<OptionalNotificationType | null>(null);
  const change = (type: OptionalNotificationType, enabled: boolean) => {
    if (busy) return;
    setBusy(type);
    notificationSettingsApi
      .set(type, enabled)
      .then(
        () => setLocal((old) => ({ ...old, [type]: enabled })),
        (e) => wt.toast(failureText("알림 설정을 바꾸지", toApiError(e))),
      )
      .finally(() => setBusy(null));
  };
  return (
    <section
      className={`${boxClass} mb-4 p-5`}
      aria-label="알림 설정"
      data-component="notification-settings"
    >
      <h2 className="m-0 mb-1 text-16 font-extrabold">알림 설정</h2>
      <p className="m-0 mb-4 text-13 text-muted">
        끄면 그 뒤에 생기는 알림부터 받지 않아요. 이미 받은 알림은 그대로 남고,
        다시 켜도 꺼 둔 동안의 알림은 보내지 않아요.
      </p>
      {state.status === "loading" ? (
        <p className="text-muted" aria-busy="true">
          불러오는 중…
        </p>
      ) : state.status === "error" ? (
        <div role="alert">
          <p className="mb-3 text-text-2">설정을 불러오지 못했어요.</p>
          <Button size="sm" variant="ghost" onClick={state.retry}>
            다시 시도
          </Button>
        </div>
      ) : (
        <>
          <ul className="m-0 flex list-none flex-col gap-3.5 p-0">
            {state.data.optional.map((o) => (
              <li key={o.type}>
                <Switch
                  on={local[o.type] ?? o.enabled}
                  disabled={busy === o.type}
                  label={OPTIONAL_NOTIFICATION_LABEL[o.type].label}
                  desc={OPTIONAL_NOTIFICATION_LABEL[o.type].desc}
                  onChange={(v) => change(o.type, v)}
                />
              </li>
            ))}
          </ul>
          <RequiredNote settings={state.data} />
        </>
      )}
    </section>
  );
}

function RequiredNote({ settings }: { settings: NotificationSettings }) {
  if (settings.required.length === 0) return null;
  return (
    <p className="m-0 mt-5 border-t border-light pt-4 text-13 text-muted">
      계정 보안 안내, 신고·제재 안내, 비공개 문의 답변, 필수 운영 안내는 꺼도
      항상 받아요. 이메일이나 앱 푸시로는 보내지 않고 WEBTER 알림함에서만 알려
      드려요.
    </p>
  );
}
