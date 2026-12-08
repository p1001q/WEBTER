"use client";

import { collectionApi } from "@/api/collections";
import type { CollectionSort } from "@/api/collectionTypes";
import { SectionHead } from "@/components/layout/SectionHead";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { CollectionCard } from "../collections/_components/CollectionCard";

const HOME_COUNT = 3;

function Row({ sort, title }: { sort: CollectionSort; title: string }) {
  const wt = useWt();
  const state = useLoad(
    () => collectionApi.list(sort, "", 0),
    `${sort}|${wt.me?.id ?? ""}`,
  );
  // 받지 못했거나 아직 없으면 홈에서는 조용히 건너뛴다(모음터에서 다시 시도할 수 있다)
  if (state.status !== "ready" || state.data.items.length === 0) return null;
  return (
    <section className="mt-12" data-component={`home-collections-${sort}`}>
      <SectionHead
        title={title}
        icon={sort === "POPULAR" ? "layers" : "folder"}
        iconClass={sort === "POPULAR" ? "text-[#e0a000]" : "text-[#2fa3e6]"}
        sub="서비스를 묶어 소개해요"
        onMore={() => wt.go("collections")}
      />
      <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
        {state.data.items.slice(0, HOME_COUNT).map((c) => (
          <li key={c.id} className="min-w-0">
            <CollectionCard c={c} />
          </li>
        ))}
      </ul>
    </section>
  );
}

/** 홈의 모음터 일부 노출: 인기(좋아요 순)와 최신 */
export function HomeCollections() {
  return (
    <>
      <Row sort="POPULAR" title="인기 컬렉션" />
      <Row sort="LATEST" title="새로 올라온 컬렉션" />
    </>
  );
}
