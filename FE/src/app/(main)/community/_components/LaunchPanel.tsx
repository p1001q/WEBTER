"use client";

import { useEffect, useState } from "react";
import {
  communityApi,
  type LaunchCard,
  type LaunchTarget,
} from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import {
  counterClass,
  fieldClass,
  inputClass,
  labelClass,
  selectClass,
} from "@/components/ui/field";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { LAUNCH_MESSAGE_MAX } from "@/domain/community";
import { fmtDate } from "@/domain/format";
import { useWtUi } from "@/providers/context";

/** 발송 뒤 글에 붙는 출시 서비스 카드. 서비스가 지금 공개 상태가 아니면 내용을 보여 주지 않는다 */
export function LaunchedCard({ launch }: { launch: LaunchCard }) {
  return (
    <section
      aria-label="출시 서비스"
      className="rounded-lg border border-navy bg-navy-25 p-5"
    >
      <h2 className="m-0 mb-1 text-[17px] font-extrabold">출시됐어요</h2>
      {launch.message && (
        <p className="m-0 mb-3 text-14 break-words whitespace-pre-wrap">
          {launch.message}
        </p>
      )}
      {launch.service ? (
        <RouteLink
          to="detail"
          params={{ id: launch.service.id }}
          className="inline-flex items-center gap-2 font-bold hover:underline"
        >
          {launch.service.name}
          <span className="text-13 font-normal text-muted">
            {launch.service.tagline}
          </span>
        </RouteLink>
      ) : (
        <p className="m-0 text-13 text-muted">지금은 볼 수 없는 서비스예요.</p>
      )}
      <p className="m-0 mt-2 text-12 text-muted">
        {fmtDate(launch.sentAt)} 출시 알림을 보냈어요
      </p>
    </section>
  );
}

/**
 * 작성자만 보는 출시 알림 발송 패널. 내가 관리하는 공개·운영 중 서비스를 고르고 짧은 메시지를 적은 뒤,
 * 수신 인원을 확인하고 한 번만 보낸다. 자동 발송과 재발송은 없다.
 */
export function LaunchPanel({
  postId,
  onSent,
}: {
  postId: string;
  onSent: () => void;
}) {
  const wt = useWtUi();
  const [targets, setTargets] = useState<LaunchTarget[] | null>(null);
  const [serviceId, setServiceId] = useState("");
  const [message, setMessage] = useState("");
  const [count, setCount] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    let live = true;
    communityApi.launchTargets().then(
      (t) => live && setTargets(t),
      () => live && setTargets([]),
    );
    return () => {
      live = false;
    };
  }, []);

  const check = async () => {
    setBusy(true);
    try {
      const p = await communityApi.launchPreview(postId);
      setCount(p.recipientCount);
    } catch (e) {
      wt.toast(failureText("수신 인원을 확인하지", toApiError(e)));
    } finally {
      setBusy(false);
    }
  };
  const send = async () => {
    if (count === null || !serviceId) return;
    if (
      !window.confirm(
        `${count}명에게 출시 알림을 보낼까요? 글당 한 번만 보낼 수 있고 다시 보낼 수 없어요.`,
      )
    )
      return;
    setBusy(true);
    try {
      await communityApi.launch(postId, {
        serviceId,
        message: message.trim(),
        expectedRecipients: count,
      });
      wt.toast("출시 알림을 보냈어요.");
      onSent();
    } catch (e) {
      const err = toApiError(e);
      // 수신 인원이 바뀌었으면 다시 확인하게 한다
      if (err.code === "COMMUNITY_409_11") setCount(null);
      wt.toast(failureText("출시 알림을 보내지", err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section
      aria-labelledby="launch-title"
      className="rounded-lg border border-border bg-card px-5 py-3"
    >
      <h2 id="launch-title" className="m-0 text-[17px] font-extrabold">
        <button
          type="button"
          aria-expanded={open}
          aria-controls="launch-body"
          onClick={() => setOpen((o) => !o)}
          className="flex w-full cursor-pointer items-center justify-between gap-2 border-0 bg-transparent p-0 py-1 text-left text-inherit"
        >
          출시 알림 보내기
          <Icon
            name="chevDown"
            size={18}
            className={`transition-transform duration-300 ${open ? "" : "rotate-90"}`}
          />
        </button>
      </h2>
      <div
        id="launch-body"
        className={`grid transition-[grid-template-rows,opacity] duration-300 ease-[cubic-bezier(0.2,0.8,0.2,1)] ${open ? "grid-rows-[1fr] opacity-100" : "grid-rows-[0fr] opacity-0"}`}
        inert={!open}
      >
        <div className="min-h-0 overflow-hidden">
          <p className="m-0 mt-2 mb-4 text-13 text-muted">
            서비스를 출시했다면 알림을 신청한 회원에게 한 번 알릴 수 있어요.
            알림을 받지 않도록 설정한 회원에게는 가지 않아요.
          </p>
          {targets && targets.length === 0 ? (
            <Note tone="butter">
              출시 서비스로 고를 수 있는 공개·운영 중 서비스가 없어요. 서비스를
              먼저 등록해 주세요.
            </Note>
          ) : (
            <div className="flex flex-col gap-4">
              <label className={fieldClass}>
                <span className={labelClass}>출시한 서비스</span>
                <select
                  className={selectClass}
                  value={serviceId}
                  onChange={(e) => {
                    setServiceId(e.target.value);
                    setCount(null);
                  }}
                >
                  <option value="">서비스를 골라 주세요</option>
                  {(targets ?? []).map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </label>
              <label className={fieldClass}>
                <span className={labelClass}>
                  출시 메시지{" "}
                  <small className="text-12 font-medium text-muted">선택</small>
                  <span className={counterClass}>
                    {message.length}/{LAUNCH_MESSAGE_MAX}
                  </span>
                </span>
                <input
                  className={inputClass}
                  value={message}
                  maxLength={LAUNCH_MESSAGE_MAX}
                  onChange={(e) => setMessage(e.target.value)}
                  placeholder="짧게 소식을 전해 주세요"
                />
              </label>
              {count !== null && (
                <Note tone="navy" role="status">
                  {count}명에게 알림이 가요.
                </Note>
              )}
              <div className="flex gap-2">
                {count === null ? (
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={busy || !serviceId}
                    onClick={() => void check()}
                  >
                    수신 인원 확인
                  </Button>
                ) : (
                  <Button size="sm" disabled={busy} onClick={() => void send()}>
                    {busy ? "보내는 중" : "알림 보내기"}
                  </Button>
                )}
              </div>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
