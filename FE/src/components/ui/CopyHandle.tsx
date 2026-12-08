"use client";

import { useRef } from "react";
import { copyText } from "@/lib/copyText";
import { useWtUi } from "@/providers/context";
import { Icon } from "./Icon";

/** 프로필의 아이디를 복사한다. 화면의 @ 표시는 복사 문자열에서 제외한다. */
export function CopyHandle({ handle }: { handle: string }) {
  const wt = useWtUi();
  const copying = useRef(false);
  const copy = async () => {
    if (copying.current) return;
    copying.current = true;
    try {
      await copyText(handle);
      wt.toast("아이디를 복사했어요.");
    } catch {
      wt.toast("아이디를 복사하지 못했어요. 다시 시도해 주세요.", {
        err: true,
      });
    } finally {
      copying.current = false;
    }
  };
  return (
    <button
      type="button"
      onClick={copy}
      title="아이디 복사"
      aria-label={`아이디 ${handle} 복사`}
      className="inline-flex max-w-full min-w-0 items-center gap-1.5 rounded-sm font-mono text-14 font-medium text-muted hover:text-ink"
    >
      <span className="truncate">@{handle}</span>
      <Icon name="copy" size={14} className="shrink-0" />
    </button>
  );
}
