"use client";

import { collectionApi } from "@/api/collections";
import { Button } from "@/components/ui/Button";
import { usePagedList } from "@/lib/usePagedList";
import { useWtSession } from "@/providers/context";
import { CollectionCard } from "../../../collections/_components/CollectionCard";

/** 이 서비스를 담은 공개 컬렉션(공개·정상 상태만). 없거나 불러오지 못하면 조용히 숨긴다 */
export function ServiceCollections({ serviceId }: { serviceId: string }) {
  const wt = useWtSession();
  const list = usePagedList(
    (page) => collectionApi.ofService(serviceId, page),
    `${serviceId}|${wt.me?.id ?? ""}`,
  );
  if (list.status !== "ready" || list.items.length === 0) return null;
  return (
    <section className="mt-8" aria-label="이 서비스를 담은 컬렉션">
      <h2 className="m-0 mb-3 text-18 font-extrabold">
        이 서비스를 담은 컬렉션
      </h2>
      <ul className="m-0 grid list-none grid-cols-2 gap-4 p-0 @max-[560px]/app:grid-cols-1">
        {list.items.map((c) => (
          <li key={c.id} className="min-w-0">
            <CollectionCard c={c} />
          </li>
        ))}
      </ul>
      {list.hasMore && (
        <div className="mt-4 text-center">
          <Button
            variant="ghost"
            disabled={list.more === "loading"}
            onClick={list.loadMore}
          >
            {list.more === "loading" ? "불러오는 중…" : "더 보기"}
          </Button>
        </div>
      )}
    </section>
  );
}
