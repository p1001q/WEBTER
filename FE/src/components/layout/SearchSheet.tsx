"use client";

import { useLayoutEffect, useRef, type CSSProperties } from "react";
import { createPortal } from "react-dom";
import { SearchIdlePanel } from "@/app/(main)/search/_components/SearchIdlePanel";
import { useScrollLock } from "@/lib/useScrollLock";
import { Footer } from "./Footer";
import { SearchLivePanel } from "./SearchLivePanel";

/** 시트가 놓일 자리와, 열기 직전 화면에서 푸터가 보이던 위치(안 보였으면 null) */
export interface SheetAnchor {
  top: number;
  left: number;
  /** 본문 오른쪽 끝에서 화면 오른쪽 끝까지의 거리(스크롤바 자리 포함) */
  right: number;
  footerTop: number | null;
  /** 본문 좌우 여백(px). 시트는 화면 전체 폭 기준 반응형 규칙을 못 받으므로 실제 값을 그대로 쓴다 */
  pad: number;
}

/** 현재 화면의 헤더·본문 위치를 읽어 시트의 기준 자리를 만든다 */
export function measureSheetAnchor(): SheetAnchor {
  const header = document.querySelector("header");
  const body = document.querySelector(".app-body > .min-w-0");
  const footer = document.querySelector("footer[data-nosnippet]");
  const fTop = footer?.getBoundingClientRect().top ?? null;
  return {
    top: header?.getBoundingClientRect().bottom ?? 0,
    left: body?.getBoundingClientRect().left ?? 0,
    right: body ? window.innerWidth - body.getBoundingClientRect().right : 0,
    footerTop: fTop != null && fTop < window.innerHeight ? fTop : null,
    pad: Number.parseFloat(
      getComputedStyle(
        footer?.querySelector(".page-wrap") ??
          document.querySelector(".page-wrap") ??
          document.body,
      ).paddingLeft,
    ),
  };
}

/**
 * 검색창을 누르면 헤더 아래에서 종이 한 장이 위에서 아래로 펼쳐지고, 푸터 종이는 아래에서 위로 올라와 맞붙는다.
 * 닫을 때는 반대로 돌아간다. 화면 이동이 아니라 현재 화면 위에 얹는 시트라 스크롤 위치가 그대로 유지된다.
 * 열기 전에 푸터가 이미 보이고 있었다면 푸터는 그 자리에서 조금만 움직인다.
 */
export function SearchSheet({
  anchor,
  leaving,
  query = "",
}: {
  anchor: SheetAnchor;
  leaving: boolean;
  /** 입력 중인 검색어. 있으면 추천·최근 검색어 대신 바로 결과를 보인다 */
  query?: string;
}) {
  useScrollLock();
  const footer = useRef<HTMLDivElement>(null);
  const root = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const f = footer.current;
    const r = root.current;
    if (!f || !r) return;
    r.style.setProperty("--footer-from", "0px");
    // 푸터 본체(여백 제외)가 놓일 자리. 열기 전에 푸터가 보였다면 그 자리에서 시작해 기존 푸터를 끌어올리는 모양이 된다
    const finalTop =
      f.querySelector("footer")?.getBoundingClientRect().top ??
      f.getBoundingClientRect().top;
    const from =
      anchor.footerTop != null
        ? anchor.footerTop - finalTop
        : Math.max(0, window.innerHeight - finalTop + 24);
    r.style.setProperty("--footer-from", `${from}px`);
  }, [anchor.footerTop]);
  return createPortal(
    <>
      {/* 반투명 헤더 뒤까지 먼저 아이보리로 채워, 헤더 아래로 다른 요소가 비쳐 보이지 않게 한다 */}
      <div
        aria-hidden="true"
        className={`fixed inset-x-0 top-0 z-20 bg-ivory ${leaving ? "search-band-out" : "search-band-in"}`}
        style={{ height: anchor.top }}
      />
      <div
        ref={root}
        className="fixed bottom-0 z-20 overflow-y-auto overscroll-contain [&_.page-wrap]:px-(--sheet-pad)!"
        style={
          {
            top: anchor.top,
            left: anchor.left,
            right: anchor.right,
            "--sheet-pad": `${Number.isFinite(anchor.pad) ? anchor.pad : 0}px`,
          } as CSSProperties
        }
        inert={leaving}
        // 시트 안의 링크·버튼을 눌러도 입력칸의 포커스가 먼저 빠져 시트가 닫히지 않게 한다
        onMouseDown={(e) => {
          if ((e.target as Element).closest("a, button")) e.preventDefault();
        }}
        data-component="search-sheet"
      >
        <div className="flex min-h-full flex-col @container/app">
          <div
            className={`flex-1 bg-ivory pb-4 ${leaving ? "search-paper-out" : "search-paper-in"}`}
          >
            <div className="page-wrap pt-6">
              {query.trim() ? (
                <SearchLivePanel q={query} />
              ) : (
                <SearchIdlePanel still />
              )}
            </div>
          </div>
          <div
            ref={footer}
            className={`flow-root bg-ivory ${leaving ? "search-footer-out" : "search-footer-in"}`}
          >
            <Footer />
          </div>
        </div>
      </div>
    </>,
    document.body,
  );
}
