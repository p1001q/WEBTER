"use client";

import { SEARCH_EXAMPLES } from "@/domain/options";
import { useWtUi } from "@/providers/context";

/** 추천 검색어 한 줄. 누르면 그 문구로 검색한다. 입력칸의 포커스가 먼저 빠지지 않게 마우스 누름 기본 동작을 막는다 */
export function SearchExamples({
  onPick,
}: {
  /** 검색을 실행하기 전에 알린다(최근 검색어 저장) */
  onPick?: (keyword: string) => void;
}) {
  const wt = useWtUi();
  return (
    <div className="flex min-w-0 items-center gap-3">
      <span className="shrink-0 text-13 font-semibold text-muted">
        추천 검색어
      </span>
      <div
        className="flex min-w-0 flex-nowrap gap-2 overflow-x-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
        aria-label="추천 검색어"
      >
        {SEARCH_EXAMPLES.map((ex) => (
          <button
            key={ex}
            type="button"
            className="shrink-0 rounded-pill border border-border bg-card px-3 py-[5px] text-[13.5px] whitespace-nowrap text-text-3 hover:border-gold hover:text-ink"
            onMouseDown={(e) => e.preventDefault()}
            onClick={() => {
              onPick?.(ex);
              wt.go("search", { q: ex });
            }}
          >
            {ex}
          </button>
        ))}
      </div>
    </div>
  );
}
