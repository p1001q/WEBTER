"use client";

import { useState } from "react";
import { collectionApi } from "@/api/collections";
import { failureText, toApiError } from "@/api/errors";
import { LoadView } from "@/components/layout/LoadView";
import { EmptyState } from "@/components/ui/EmptyState";
import { MiniButton } from "@/components/ui/MiniButton";
import { Note } from "@/components/ui/Note";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { CollectionCard } from "../../collections/_components/CollectionCard";

/**
 * 내가 저장한 컬렉션(정책 P1-Q064). 저장한 서비스와 따로 보이고 폴더에는 넣지 않는다.
 * 비공개·운영 숨김이 된 컬렉션은 접근이 제한돼 저장 해제만 할 수 있으며, 다시 공개되면 그대로 보인다.
 */
export function SavedCollectionsPanel() {
  const wt = useWt();
  const [version, setVersion] = useState(0);
  const state = useLoad(
    () => collectionApi.savedCollections(),
    `${wt.me?.id ?? ""}:${version}`,
  );
  const unsave = async (id: string) => {
    try {
      await collectionApi.unsave(id);
      setVersion((v) => v + 1);
    } catch (e) {
      wt.toast(failureText("저장을 해제하지", toApiError(e)), { err: true });
    }
  };
  return (
    <LoadView state={state} retry={state.retry}>
      {(list) =>
        list.length ? (
          <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 pt-2 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
            {list.map((s) => (
              <li key={s.id} className="flex min-w-0 flex-col gap-1">
                {s.accessible && s.summary ? (
                  <CollectionCard c={s.summary} />
                ) : (
                  <Note tone="butter" className="h-full flex-col items-start">
                    지금은 볼 수 없는 컬렉션이에요. 다시 공개되면 그대로 보여요.
                  </Note>
                )}
                <MiniButton className="self-end" onClick={() => unsave(s.id)}>
                  저장 해제
                </MiniButton>
              </li>
            ))}
          </ul>
        ) : (
          <EmptyState
            nubi="restricted"
            title="저장한 컬렉션이 없어요"
            desc="마음에 드는 공개 컬렉션을 저장해 두고 다시 찾아보세요."
            action="컬렉션 둘러보기"
            onAction={() => wt.go("collections")}
            icon="bookmark"
          />
        )
      }
    </LoadView>
  );
}
