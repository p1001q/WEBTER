"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { useRoute } from "@/lib/useRoute";
import { SearchBar } from "./SearchBar";
import {
  measureSheetAnchor,
  SearchSheet,
  type SheetAnchor,
} from "./SearchSheet";

/**
 * 헤더 검색창. 다른 화면에서 누르면 화면을 이동하지 않고 현재 화면 위에 검색 시트(추천·최근 검색어)가 펼쳐진다.
 * 검색을 실행하면 검색 화면으로 이동하고 시트는 접힌다. 검색 화면에서는 시트 없이 그 화면의 입력칸을 쓴다.
 */
export function HeaderSearch() {
  const route = useRoute();
  const router = useRouter();
  useEffect(() => {
    router.prefetch("/search");
  }, [router]);
  const [anchor, setAnchor] = useState<SheetAnchor | null>(null);
  const [leaving, setLeaving] = useState(false);
  const [query, setQuery] = useState("");
  const close = () => {
    if (!anchor || leaving) return;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      setAnchor(null);
      return;
    }
    setLeaving(true);
  };
  useEffect(() => {
    if (!leaving) return;
    const t = setTimeout(() => {
      setLeaving(false);
      setAnchor(null);
    }, 300);
    return () => clearTimeout(t);
  }, [leaving]);
  const onSearch = route.name === "search";
  // 화면이 바뀌면(검색 실행·추천어 선택·푸터 링크) 시트를 접는다
  const routeKey = `${route.name}?${route.query.q ?? ""}`;
  const [lastKey, setLastKey] = useState(routeKey);
  if (lastKey !== routeKey) {
    setLastKey(routeKey);
    if (anchor && !leaving) setLeaving(true);
  }
  return (
    <>
      <SearchBar
        initial={onSearch ? (route.query.q ?? "") : ""}
        size="sm"
        autoFocus={onSearch && !route.query.q}
        onActivate={() => {
          if (onSearch) return;
          if (anchor) {
            setLeaving(false);
            return;
          }
          setAnchor(measureSheetAnchor());
        }}
        onBlurEmpty={close}
        onEscape={close}
        onQueryChange={setQuery}
      />
      {anchor && (
        <SearchSheet anchor={anchor} leaving={leaving} query={query} />
      )}
    </>
  );
}
