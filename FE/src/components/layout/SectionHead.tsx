"use client";

import { Icon, type IconName } from "@/components/ui/Icon";

export function SectionHead({
  title,
  sub,
  icon,
  iconClass,
  onMore,
}: {
  title: string;
  icon?: IconName;
  /** 아이콘 색 클래스 */
  iconClass?: string;
  sub?: string;
  onMore?: () => void;
}) {
  return (
    <div className="mb-5 flex items-center gap-3 px-1.5">
      <h2 className="m-0 inline-flex items-center gap-2.5 text-22 font-extrabold text-navy tracking-[-0.02em] @max-[560px]/app:text-[19px]">
        {icon && (
          <Icon
            name={icon}
            size={28}
            stroke={2.2}
            className={iconClass ?? "text-gold-deep"}
          />
        )}
        {title}
      </h2>
      {sub && (
        <>
          <span
            aria-hidden="true"
            className="-mx-1 text-14 text-border-strong @max-[560px]/app:hidden"
          >
            -
          </span>
          <span className="text-14 text-muted @max-[560px]/app:hidden">
            {sub}
          </span>
        </>
      )}
      {onMore && (
        <button
          className="ml-auto py-1 text-14 font-semibold whitespace-nowrap text-muted hover:text-ink"
          onClick={onMore}
        >
          더보기 →
        </button>
      )}
    </div>
  );
}
