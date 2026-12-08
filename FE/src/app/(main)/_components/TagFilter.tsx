"use client";

import type { ReactNode } from "react";
import type { CategoryId } from "@/api/types";
import { shimmer } from "@/components/ui/Skeleton";
import { cx } from "@/lib/cx";
import { TAG_LIMIT, normalizeTag } from "@/domain/discovery";
import { usePopularTags } from "@/lib/useDiscovery";

/**
 * 카테고리 탐색의 태그 목록. 공개·운영 중 서비스에 실제로 등록된 태그를 서비스 수 순으로 최대 10개 보여 주고,
 * 태그 하나를 고르면 선택한 카테고리와 함께 맞는 서비스만 보인다(다시 누르면 해제).
 * 고른 태그와 상관없이 목록은 같고(선택한 태그가 목록에 없으면 해제할 수 있게 앞에 덧붙인다), 태그가 모자라도 다른 태그로 채우지 않는다.
 */
export function TagFilter({
  cats,
  selected,
  onSelect,
}: {
  cats: readonly CategoryId[];
  selected: string | null | undefined;
  onSelect: (tag: string | null) => void;
}) {
  const { tags, ready } = usePopularTags(cats, 1, TAG_LIMIT);
  const picked = selected ? normalizeTag(selected) : null;
  // 선택한 태그는 인기 목록이 비었거나 순위에 없어도 해제할 수 있게 남긴다
  const shown: { name: string; services?: number }[] =
    selected && picked && !tags.some((t) => normalizeTag(t.name) === picked)
      ? [{ name: selected.trim().replace(/^#+/, "").trim() }, ...tags]
      : tags;
  // 태그가 없거나 아직 받는 중이어도 같은 높이를 남겨, 아래 목록이 밀리지 않게 한다
  if (!shown.length)
    return <TagFilterSlot>{!ready && <TagSkeleton />}</TagFilterSlot>;
  return (
    <TagFilterSlot>
      <span className="mr-1 text-13 font-semibold whitespace-nowrap text-muted">
        인기 태그
      </span>
      {shown.map((t) => {
        const on = picked === normalizeTag(t.name);
        return (
          <button
            key={t.name}
            type="button"
            aria-pressed={on}
            className={cx(
              "inline-flex h-8 shrink-0 items-center gap-1 rounded-pill border-0 px-3 text-13 font-semibold transition-colors duration-200 @max-[560px]/app:min-h-11",
              on
                ? "bg-navy text-white"
                : "bg-transparent text-text-2 hover:bg-navy/10 hover:text-navy",
            )}
            onClick={() => onSelect(on ? null : t.name)}
          >
            #{t.name}
            {t.services !== undefined && (
              <span className="font-mono text-12 opacity-70">{t.services}</span>
            )}
          </button>
        );
      })}
    </TagFilterSlot>
  );
}

/** 한 줄 높이를 고정한 태그 영역. 넘치면 가로로만 스크롤된다 */
function TagFilterSlot({ children }: { children?: ReactNode }) {
  return (
    <div
      className="-mt-2 mb-5 flex h-9 flex-nowrap items-center gap-1.5 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      role="group"
      aria-label="태그"
    >
      {children}
    </div>
  );
}

/** 로딩 중 인기 태그 자리 표시 */
export function TagSkeleton() {
  return (
    <>
      <span className="mr-1 text-13 font-semibold whitespace-nowrap text-muted">
        인기 태그
      </span>
      {[64, 80, 72, 88, 68].map((w, i) => (
        <span
          key={i}
          className={`${shimmer} h-8 shrink-0 rounded-pill`}
          style={{ width: w }}
        />
      ))}
    </>
  );
}

/** 목록 화면 로딩 중에 쓰는 태그 영역 */
export function TagFilterLoading() {
  return (
    <TagFilterSlot>
      <TagSkeleton />
    </TagFilterSlot>
  );
}
