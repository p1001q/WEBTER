"use client";

import { useState } from "react";
import { collectionApi } from "@/api/collections";
import type { CollectionSort } from "@/api/collectionTypes";
import { Footer } from "@/components/layout/Footer";
import { Button, buttonClass } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Nubi } from "@/components/ui/Nubi";
import { RouteLink } from "@/components/ui/RouteLink";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Tabs } from "@/components/ui/Tabs";
import { usePagedList } from "@/lib/usePagedList";
import { useWt } from "@/providers/context";
import { inListTransition } from "@/lib/listTransition";
import { ListHead } from "../../_components/ListHead";
import { CollectionCard, CollectionGridSkeleton } from "./CollectionCard";

type Owner = "USER" | "TEAM";
const OWNER_TABS = [
  ["USER", "개인"],
  ["TEAM", "팀"],
] as const;

/** 모음터의 하위 탭(개인이 만든 컬렉션·팀이 만든 컬렉션)과 컬렉션 만들기 버튼 */
function OwnerTabs({
  value,
  onChange,
}: {
  value: Owner;
  onChange: (v: Owner) => void;
}) {
  return (
    <div className="mb-6 flex min-h-[61px] flex-col justify-end">
      <Tabs<Owner>
        sub
        asideFlush
        value={value}
        onChange={onChange}
        items={OWNER_TABS}
        aside={
          <RouteLink to="collectionNew" className={buttonClass({ size: "md" })}>
            컬렉션 만들기
          </RouteLink>
        }
      />
    </div>
  );
}

/** 컬렉션 탐색: 개인·팀이 만든 공개 컬렉션을 최신순·과거순·인기순(좋아요 수)으로 본다 */
export function CollectionsScreen() {
  const wt = useWt();
  const [sort, setSort] = useState<CollectionSort>("LATEST");
  const [owner, setOwner] = useState<Owner>("USER");
  const list = usePagedList(
    (page) => collectionApi.list(sort, "", page, owner),
    `${sort}|${owner}|${wt.me?.id ?? ""}`,
  );
  return (
    <>
      <div className="page-wrap">
        <ListHead
          title="모음터"
          desc="목적과 주제로 서비스를 컬렉션으로 모아 소개하는 공간이에요."
        />
        <OwnerTabs
          value={owner}
          onChange={(v) => inListTransition(() => setOwner(v))}
        />
        <div className="mb-5">
          <SegmentedControl
            label="정렬"
            value={sort}
            onChange={(v) => inListTransition(() => setSort(v))}
            options={[
              ["LATEST", "최신순"],
              ["OLDEST", "과거순"],
              ["POPULAR", "인기순"],
            ]}
          />
        </div>
        {list.status === "loading" ? (
          <CollectionGridSkeleton />
        ) : list.status === "error" ? (
          <div role="alert" className="py-12 text-center">
            <Nubi variant="error" />
            <p className="mb-3 text-text-2">컬렉션을 불러오지 못했어요.</p>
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
            title={
              owner === "TEAM"
                ? "팀이 만든 공개 컬렉션이 아직 없어요"
                : "개인이 만든 공개 컬렉션이 아직 없어요"
            }
            desc="첫 컬렉션을 만들어 서비스를 소개해 보세요."
            action="컬렉션 만들기"
            onAction={() => wt.go("collectionNew")}
          />
        )}
      </div>
      <Footer />
    </>
  );
}

/** 모음터로 이동하는 동안: 제목·설명·하위 탭·정렬은 그대로 두고 목록 자리만 자리 표시로 둔다 */
export function CollectionsLoading() {
  return (
    <div className="page-wrap">
      <ListHead
        title="모음터"
        desc="목적과 주제로 서비스를 컬렉션으로 모아 소개하는 공간이에요."
      />
      <OwnerTabs value="USER" onChange={() => {}} />
      <div className="mb-5">
        <SegmentedControl
          label="정렬"
          value="LATEST"
          onChange={() => {}}
          options={[
            ["LATEST", "최신순"],
            ["OLDEST", "과거순"],
            ["POPULAR", "인기순"],
          ]}
        />
      </div>
      <CollectionGridSkeleton />
    </div>
  );
}
