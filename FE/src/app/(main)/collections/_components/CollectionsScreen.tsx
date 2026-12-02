"use client";

import { useState } from "react";
import { collectionApi } from "@/api/collections";
import type { CollectionSort } from "@/api/collectionTypes";
import { Footer } from "@/components/layout/Footer";
import { Button, buttonClass } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { RouteLink } from "@/components/ui/RouteLink";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { usePagedList } from "@/lib/usePagedList";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { CollectionCard } from "./CollectionCard";

/** 모음터 탐색: 공개된 모음터를 최신순·인기순(좋아요 수)으로 본다 */
export function CollectionsScreen() {
  const wt = useWt();
  const [sort, setSort] = useState<CollectionSort>("LATEST");
  const list = usePagedList((page) => collectionApi.list(sort, "", page), sort);
  return (
    <>
      <div className="page-wrap">
        <ListHead
          title="모음터"
          desc="목적과 주제로 서비스를 묶어 소개하는 큐레이션이에요."
          action={
            <div className="ml-auto flex flex-wrap items-center gap-2">
              <SegmentedControl
                label="정렬"
                value={sort}
                onChange={setSort}
                options={[
                  ["LATEST", "최신"],
                  ["POPULAR", "인기"],
                ]}
              />
              <RouteLink
                to="collectionNew"
                className={buttonClass({ size: "sm" })}
              >
                모음터 만들기
              </RouteLink>
            </div>
          }
        />
        {list.status === "loading" ? (
          <p className="py-10 text-muted" aria-busy="true">
            불러오는 중…
          </p>
        ) : list.status === "error" ? (
          <div role="alert" className="py-12 text-center">
            <p className="mb-3 text-text-2">모음터를 불러오지 못했어요.</p>
            <Button variant="ghost" onClick={list.retry}>
              다시 시도
            </Button>
          </div>
        ) : list.items.length ? (
          <>
            <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
              {list.items.map((c) => (
                <li key={c.id} className="min-w-0">
                  <CollectionCard c={c} />
                </li>
              ))}
            </ul>
            {list.hasMore && (
              <div className="mt-8 text-center">
                <Button
                  variant="ghost"
                  disabled={list.more === "loading"}
                  onClick={list.loadMore}
                >
                  {list.more === "loading"
                    ? "불러오는 중…"
                    : list.more === "failed"
                      ? "다시 시도"
                      : "더 보기"}
                </Button>
              </div>
            )}
          </>
        ) : (
          <EmptyState
            icon="grid"
            title="공개된 모음터가 아직 없어요"
            desc="첫 모음터를 만들어 서비스를 소개해 보세요."
            action="모음터 만들기"
            onAction={() => wt.go("collectionNew")}
          />
        )}
      </div>
      <Footer />
    </>
  );
}
