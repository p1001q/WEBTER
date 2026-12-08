import type { ReactNode } from "react";
import { cx } from "@/lib/cx";

/**
 * 사용자·팀 프로필과 마이페이지가 함께 쓰는 헤더 배치.
 * 왼쪽에 큰 프로필 이미지, 오른쪽에 위에서부터 [숫자 줄] → [이름 줄과 소개·연락처] → [외부 링크]가 놓인다.
 * side 가 있으면 왼쪽 내용(최대 560px, 넘으면 줄바꿈) 바로 오른쪽에 세로 구분선과 함께 보조 영역(예: 소속 팀)을 둔다. 없으면 자리를 만들지 않는다.
 */
export function ProfileHeaderLayout({
  avatar,
  avatarFooter,
  stats,
  title,
  links,
  side,
}: {
  avatar: ReactNode;
  /** 프로필 이미지 바로 아래(예: 공유 버튼) */
  avatarFooter?: ReactNode;
  stats?: ReactNode;
  /** 이름·아이디·동작 줄과 그 아래 소개·연락처 */
  title: ReactNode;
  links?: ReactNode;
  side?: ReactNode;
}) {
  return (
    <div
      className={cx(
        "grid items-center justify-start gap-x-6 gap-y-3 pt-8 pb-6",
        side
          ? "grid-cols-[auto_fit-content(560px)_auto] @max-[860px]/app:grid-cols-[auto_minmax(0,1fr)]"
          : "grid-cols-[auto_minmax(0,1fr)]",
      )}
    >
      <div className="col-start-1 row-start-2 translate-y-1.5 self-center">
        {avatar}
      </div>
      {avatarFooter && (
        <div className="col-start-1 row-start-3 flex justify-center self-center">
          {avatarFooter}
        </div>
      )}
      {stats && (
        <div className="col-start-2 row-start-1 min-w-0 translate-y-3">
          {stats}
        </div>
      )}
      <div className="col-start-2 row-start-2 flex min-w-0 flex-col gap-2">
        {title}
      </div>
      {links && (
        <div className="col-start-2 row-start-3 min-h-8 min-w-0">{links}</div>
      )}
      {side && (
        <div className="col-start-3 row-span-3 row-start-1 self-stretch border-l border-border pl-6 @max-[860px]/app:col-start-2 @max-[860px]/app:row-span-1 @max-[860px]/app:row-start-4 @max-[860px]/app:border-t @max-[860px]/app:border-l-0 @max-[860px]/app:pt-4 @max-[860px]/app:pl-0">
          {side}
        </div>
      )}
    </div>
  );
}

/** 프로필 이미지 아래 공유 버튼: 회색 동그라미가 항상 보인다 */
export const PROFILE_SHARE_CLASS =
  "size-9! rounded-full! border-0! bg-light! p-0! text-text-3! hover:bg-border! hover:text-ink!";

/** 프로필 숫자 줄의 한 항목(아이콘과 숫자) 공통 모양 */
export const PROFILE_STAT =
  "inline-flex items-center gap-1.5 text-15 font-extrabold text-ink";
