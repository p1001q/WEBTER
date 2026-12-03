"use client";

import { collectionApi } from "@/api/collections";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { buttonClass } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { CollectionCard } from "./CollectionCard";

/** 내가 관리하는 컬렉션: 개인 컬렉션과 내가 팀 소유자·팀 관리자인 팀의 컬렉션(비공개 포함) */
export function MyCollectionsScreen() {
  const wt = useWt();
  const state = useLoad(() => collectionApi.mine(), wt.me?.id ?? "");
  return (
    <>
      <LoadView state={state} retry={state.retry}>
        {(data) => (
          <div className="page-wrap">
            <ListHead
              title="내 컬렉션"
              desc="내가 만든 컬렉션과 내가 관리하는 팀 컬렉션이에요."
              action={
                <RouteLink
                  to="collectionNew"
                  className={`${buttonClass({ size: "sm" })} ml-auto`}
                >
                  컬렉션 만들기
                </RouteLink>
              }
            />
            <Note className="mb-4">
              개인 컬렉션 {data.personalCount}/{data.personalLimit}개 · 팀
              컬렉션은 팀마다 {data.teamLimit}개까지(공개·비공개 합산)
            </Note>
            {data.items.length ? (
              <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
                {data.items.map((c) => (
                  <li key={c.id} className="min-w-0">
                    <CollectionCard c={c} />
                  </li>
                ))}
              </ul>
            ) : (
              <EmptyState
                icon="grid"
                title="아직 만든 컬렉션이 없어요"
                desc="서비스를 목적과 주제로 묶어 소개해 보세요."
                action="컬렉션 만들기"
                onAction={() => wt.go("collectionNew")}
              />
            )}
          </div>
        )}
      </LoadView>
      <Footer />
    </>
  );
}
