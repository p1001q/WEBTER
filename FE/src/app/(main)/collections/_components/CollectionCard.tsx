"use client";

import type { CollectionSummary } from "@/api/collectionTypes";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";

/** 컬렉션을 만든 쪽의 이름(개인은 닉네임, 팀은 팀 이름·제재된 팀은 "비공개된 팀") */
export const collectionMakerName = (
  c: Pick<CollectionSummary, "owner" | "team">,
) => c.team?.name ?? c.owner?.nickname ?? "";

/** 컬렉션 한 장. 대표 이미지(없으면 기본 면), 제목·소개, 만든 쪽, 서비스·좋아요 수 */
export function CollectionCard({ c }: { c: CollectionSummary }) {
  return (
    <RouteLink
      to="collection"
      params={{ id: c.id }}
      className="flex h-full min-w-0 flex-col overflow-hidden rounded-lg border border-border bg-card hover:border-border-strong"
    >
      <div className="aspect-[16/7] w-full shrink-0 bg-navy-50">
        {c.coverImageUrl && (
          <SafeImg
            src={c.coverImageUrl}
            className="size-full object-cover"
            fallback={null}
          />
        )}
      </div>
      <div className="flex min-w-0 flex-1 flex-col gap-1 p-4">
        <b className="truncate text-16">{c.title}</b>
        <span className="line-clamp-2 min-h-[2lh] text-13 text-text-2">
          {c.summary}
        </span>
        <span className="mt-auto flex flex-wrap pt-1 items-center gap-x-3 text-12 text-muted">
          <span className="truncate">{collectionMakerName(c)}</span>
          <span>서비스 {c.serviceCount}</span>
          <span className="inline-flex items-center gap-1">
            <Icon name="heart" size={12} />
            {c.likeCount}
          </span>
          <span className="inline-flex items-center gap-1">
            <Icon name="bookmark" size={12} />
            {c.saveCount}
          </span>
          {c.visibility === "PRIVATE" && <b className="text-wine">비공개</b>}
          {c.moderation !== "NORMAL" && <b className="text-wine">운영 숨김</b>}
        </span>
      </div>
    </RouteLink>
  );
}
