"use client";

import { Icon } from "@/components/ui/Icon";
import { useRecentKeywords } from "@/components/layout/useRecentKeywords";
import { shortKeyword } from "@/lib/recentKeywords";
import { useWtUi } from "@/providers/context";
import { SearchExamples } from "../../_components/SearchExamples";

/** 검색어를 입력하기 전의 화면: 추천 검색어 한 줄, 구분선, 최근 검색어 */
export function SearchIdlePanel({ still = false }: { still?: boolean }) {
  const wt = useWtUi();
  const recent = useRecentKeywords();
  const search = (keyword: string) => {
    recent.add(keyword);
    wt.go("search", { q: keyword });
  };
  return (
    <div className={still ? undefined : "animate-unfold"}>
      <SearchExamples onPick={recent.add} />
      <hr className="my-5 border-0 border-t border-border" />
      <h2 className="m-0 mb-3 text-14 font-bold">최근 검색어</h2>
      {recent.keywords.length === 0 ? (
        <p className="m-0 text-14 text-muted">최근 검색어가 없습니다.</p>
      ) : (
        <ul className="m-0 flex list-none flex-wrap gap-2 p-0">
          {recent.keywords.map((keyword) => (
            <li
              key={keyword}
              className="inline-flex items-center rounded-pill border border-border bg-card text-[13.5px] text-text-2 transition-colors duration-150 hover:border-gold"
            >
              <button
                type="button"
                className="rounded-l-pill py-[5px] pr-1 pl-3 hover:text-ink"
                aria-label={`${keyword} 검색`}
                // 입력칸의 포커스가 먼저 빠져 이 목록이 사라지지 않게 한다
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => search(keyword)}
              >
                {shortKeyword(keyword)}
              </button>
              <button
                type="button"
                className="mr-1 grid size-6 place-items-center rounded-full text-muted hover:bg-light hover:text-ink"
                aria-label={`${keyword} 삭제`}
                onMouseDown={(e) => e.preventDefault()}
                onClick={(e) => {
                  e.stopPropagation();
                  recent.remove(keyword);
                }}
              >
                <Icon name="close" size={12} stroke={2} />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
