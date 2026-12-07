"use client";

import { collectionApi } from "@/api/collections";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Nubi } from "@/components/ui/Nubi";
import { usePagedList } from "@/lib/usePagedList";
import { CollectionCard } from "../../collections/_components/CollectionCard";

/** 컬렉션 검색 결과: 제목·소개·만든 쪽 이름으로 찾는다(공개·정상 컬렉션만) */
export function CollectionResults({ q }: { q: string }) {
  const list = usePagedList((page) => collectionApi.list("LATEST", q, page), q);
  if (list.status === "loading")
    return (
      <p className="py-8 text-muted" aria-busy="true">
        검색하고 있어요…
      </p>
    );
  if (list.status === "error")
    return (
      <div role="alert" className="py-10 text-center">
        <Nubi variant="error" />
        <p className="mb-3 text-text-2">
          컬렉션 검색 결과를 불러오지 못했어요.
        </p>
        <Button variant="ghost" onClick={list.retry}>
          다시 시도
        </Button>
      </div>
    );
  if (!list.items.length)
    return (
      <EmptyState
        nubi
        title="검색 결과가 없어요"
        desc="컬렉션 제목이나 소개로 검색해 보세요."
        icon="grid"
      />
    );
  return (
    <>
      <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
        {list.items.map((c) => (
          <li key={c.id} className="min-w-0">
            <CollectionCard c={c} />
          </li>
        ))}
      </ul>
      {list.hasMore && (
        <div className="mt-6 text-center">
          <Button
            variant="ghost"
            disabled={list.more === "loading"}
            onClick={list.loadMore}
          >
            {list.more === "loading" ? "불러오는 중…" : "더 보기"}
          </Button>
        </div>
      )}
    </>
  );
}
