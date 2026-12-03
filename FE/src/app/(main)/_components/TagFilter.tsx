"use client";

import type { CategoryId } from "@/api/types";
import { Chip } from "@/components/ui/Chip";
import { TAG_LIMIT, normalizeTag } from "@/domain/discovery";
import { usePopularTags } from "@/lib/useDiscovery";

/**
 * 카테고리 탐색의 태그 목록. 공개·운영 중 서비스에 실제로 등록된 태그를 서비스 수 순으로 최대 10개 보여 주고,
 * 태그 하나를 고르면 선택한 카테고리와 함께 맞는 서비스만 보인다(다시 누르면 해제).
 * 고른 태그와 상관없이 목록은 같고, 태그가 모자라도 다른 태그로 채우지 않는다.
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
  const { tags } = usePopularTags(cats, 1, TAG_LIMIT);
  if (!tags.length) return null;
  const picked = selected ? normalizeTag(selected) : null;
  return (
    <div
      className="mb-5 flex flex-wrap items-center gap-1.5"
      role="group"
      aria-label="태그"
    >
      <span className="mr-1 text-13 font-semibold text-muted">인기 태그</span>
      {tags.map((t) => {
        const on = picked === normalizeTag(t.name);
        return (
          <Chip
            key={t.name}
            size="sm"
            on={on}
            className="@max-[560px]/app:min-h-11"
            onClick={() => onSelect(on ? null : t.name)}
          >
            #{t.name}
            <span className="font-mono text-12 opacity-70">{t.services}</span>
          </Chip>
        );
      })}
    </div>
  );
}
