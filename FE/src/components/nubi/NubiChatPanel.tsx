"use client";

import {
  useEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type Ref,
} from "react";
import { Icon } from "@/components/ui/Icon";
import { cx } from "@/lib/cx";
import {
  MAX_INPUT,
  type Availability,
  type NubiMessage,
} from "@/lib/nubi/store";

const GREETING =
  "안녕하세요, 누비예요. WEBTER 소개와 사용법, 공개된 이용 정책을 안내해 드려요.";
const OFF_TEXT =
  "지금은 대화할 수 없어요. 서비스 둘러보기는 그대로 하실 수 있어요.";

interface Props {
  panelRef: Ref<HTMLDivElement>;
  messages: NubiMessage[];
  pending: boolean;
  availability: Availability;
  remaining: number | null;
  angry: boolean;
  /** 종료 안내 말풍선만 보여 줄 때의 문구(입력창 없음) */
  farewell: string | null;
  onSend: (text: string) => boolean;
  onRetry: () => void;
  onCollapse: () => void;
  onHide: () => void;
}

/** 누비 말풍선(이전 대화)과 입력창. 자리는 `NubiHost` 가 누비 위치에 맞춰 정한다. */
export function NubiChatPanel({
  panelRef,
  messages,
  pending,
  availability,
  remaining,
  angry,
  farewell,
  onSend,
  onRetry,
  onCollapse,
  onHide,
}: Props) {
  const [text, setText] = useState("");
  const log = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const last = messages[messages.length - 1];

  useEffect(() => {
    const el = log.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [messages.length, pending, farewell]);
  useEffect(() => {
    if (!farewell && availability !== "off") input.current?.focus();
  }, [farewell, availability]);

  // 대화창 바깥(누비 본체 제외)을 누르면 대화창을 접는다
  useEffect(() => {
    if (farewell) return;
    const onDown = (e: PointerEvent) => {
      const t = e.target as Element | null;
      if (!t) return;
      if (t.closest('[data-component="nubi-panel"], [data-component="nubi"]'))
        return;
      onCollapse();
    };
    document.addEventListener("pointerdown", onDown);
    return () => document.removeEventListener("pointerdown", onDown);
  }, [farewell, onCollapse]);

  const key = (e: KeyboardEvent) => {
    if (e.key === "Escape") {
      e.stopPropagation();
      onCollapse();
    }
  };
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (onSend(text)) setText("");
  };
  const tone = angry
    ? "border-[#e5483a]/45 bg-[#fff4f1]"
    : "border-border bg-shell";

  return (
    <div
      ref={panelRef}
      role="dialog"
      aria-label="누비 안내"
      onKeyDown={key}
      data-component="nubi-panel"
      className="fixed z-50 flex flex-col justify-end gap-2 text-ink"
      style={{ left: 0, bottom: 0, width: 280 }}
    >
      <div
        className={cx(
          "flex min-h-0 flex-col rounded-[14px] border shadow-[0_6px_22px_rgba(36,36,36,.1)]",
          tone,
        )}
        style={{ maxHeight: "var(--nubi-bubble-max, 280px)" }}
      >
        <div className="flex items-center justify-between px-3 pt-2 pb-1">
          <span className="text-12 font-bold text-text-2">누비</span>
        </div>
        <div
          ref={log}
          role="log"
          aria-live="polite"
          aria-label="누비와 나눈 대화"
          tabIndex={0}
          className="min-h-0 flex-1 overflow-y-auto px-3 pb-3 text-14 leading-[1.5]"
        >
          {farewell ? (
            <p className="m-0 text-text-2">{farewell}</p>
          ) : availability === "off" ? (
            <p className="m-0 text-text-2">{OFF_TEXT}</p>
          ) : (
            <>
              <p className="m-0 text-text-2">{GREETING}</p>
              {messages.map((m) => (
                <p
                  key={m.id}
                  data-role={m.role}
                  className={cx(
                    "mt-2 mb-0 w-fit max-w-[92%] rounded-[10px] px-2.5 py-1.5 whitespace-pre-wrap [overflow-wrap:anywhere]",
                    m.role === "user"
                      ? "ml-auto bg-navy-50 text-ink"
                      : m.error
                        ? "bg-light text-text-2"
                        : "border border-border bg-card text-ink",
                  )}
                >
                  {m.text}
                </p>
              ))}
              {pending && (
                <p
                  className="mt-2 mb-0 w-fit rounded-[10px] border border-border bg-card px-2.5 py-1.5 text-muted"
                  role="status"
                  aria-label="답변을 쓰는 중"
                >
                  <span className="nubi-typing" aria-hidden="true">
                    <i />
                    <i />
                    <i />
                  </span>
                </p>
              )}
              {last?.error && last.retryable && !pending && (
                <button
                  type="button"
                  onClick={onRetry}
                  className="mt-1.5 inline-flex h-7 items-center gap-1 rounded-pill border border-border bg-card px-2.5 text-12 font-semibold text-ink hover:bg-light"
                >
                  <Icon name="refresh" size={13} />
                  다시 시도
                </button>
              )}
            </>
          )}
        </div>
      </div>
      {!farewell && (
        <form
          onSubmit={submit}
          className={cx(
            "flex h-11 items-center gap-1.5 rounded-pill border pr-1.5 pl-3.5 shadow-[0_6px_22px_rgba(36,36,36,.1)]",
            tone,
          )}
        >
          <input
            ref={input}
            value={text}
            onChange={(e) => setText(e.target.value)}
            maxLength={MAX_INPUT}
            disabled={availability === "off"}
            enterKeyHint="send"
            autoComplete="off"
            aria-label="누비에게 질문하기"
            placeholder={
              availability === "off"
                ? "지금은 대화할 수 없어요"
                : "무엇이든 물어보세요"
            }
            className="min-w-0 flex-1 border-0 bg-transparent text-[16px] text-ink outline-none placeholder:text-muted disabled:cursor-not-allowed"
          />
          <button
            type="submit"
            disabled={pending || !text.trim() || availability === "off"}
            aria-label="보내기"
            className="grid size-8 shrink-0 place-items-center rounded-full bg-navy text-white transition-colors hover:bg-navy-700 disabled:cursor-not-allowed disabled:opacity-40"
          >
            <Icon name="arrowRight" size={16} />
          </button>
        </form>
      )}
      {!farewell && (
        <div className="flex items-center justify-between px-3 text-11 text-muted">
          <span>
            {availability !== "off" && remaining !== null
              ? `오늘 남은 질문 ${remaining}회`
              : ""}
          </span>
          <button
            type="button"
            onClick={onHide}
            className="cursor-pointer border-0 bg-transparent p-0 text-11 text-muted underline underline-offset-2 hover:text-ink"
          >
            누비 치우기
          </button>
        </div>
      )}
    </div>
  );
}
