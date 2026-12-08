"use client";

import { useRef } from "react";
import { copyText } from "@/lib/copyText";
import { useWtUi } from "@/providers/context";
import { Icon } from "./Icon";

/** 프로필의 연락 이메일 주소와 복사 버튼. 메일 앱을 여는 링크(mailto:)는 두지 않는다. */
export function CopyContactEmail({ email }: { email: string }) {
  const wt = useWtUi();
  const copying = useRef(false);
  const copy = async () => {
    if (copying.current) return;
    copying.current = true;
    try {
      await copyText(email);
      wt.toast("이메일을 복사했어요.");
    } catch {
      wt.toast("이메일을 복사하지 못했어요. 다시 시도해 주세요.", {
        err: true,
      });
    } finally {
      copying.current = false;
    }
  };
  return (
    <div
      className="flex max-w-full min-w-0 items-center gap-1.5 text-14 text-text-2"
      data-component="profile-contact-email"
    >
      <span className="sr-only">연락 이메일</span>
      <span className="truncate select-all">{email}</span>
      <button
        type="button"
        onClick={copy}
        title="이메일 복사"
        aria-label={`연락 이메일 ${email} 복사`}
        className="inline-flex shrink-0 items-center gap-1 rounded-sm text-13 font-medium text-muted hover:text-ink"
      >
        <Icon name="copy" size={14} />
        복사
      </button>
    </div>
  );
}
