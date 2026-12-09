"use client";

import { useState, type ReactNode } from "react";
import { collectionApi } from "@/api/collections";
import type { CollectionSummary } from "@/api/collectionTypes";
import { failureText, toApiError } from "@/api/errors";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";
import { shimmer } from "@/components/ui/Skeleton";
import { fmt } from "@/domain/format";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

/** 컬렉션을 만든 쪽의 이름(개인은 닉네임, 팀은 팀 이름·제재된 팀은 "비공개된 팀") */
export const collectionMakerName = (
  c: Pick<CollectionSummary, "owner" | "team">,
) => c.team?.name ?? c.owner?.nickname ?? "";

const reaction =
  "inline-flex items-center gap-1 rounded-pill px-1.5 py-1 text-[12.5px] tabular-nums transition-colors hover:bg-light disabled:cursor-not-allowed disabled:opacity-50 disabled:hover:bg-transparent aria-disabled:opacity-50";

/** 만든 쪽의 작은 프로필 이미지(개인은 프로필, 팀은 팀 이미지). 없으면 이름의 첫 글자 */
function MakerAvatar({ c }: { c: CollectionSummary }) {
  const src = c.team ? c.team.avatarUrl : (c.ownerAvatarUrl ?? null);
  const initial = collectionMakerName(c).trim()[0] ?? "?";
  return (
    <span
      className={cx(
        "inline-grid size-5 shrink-0 place-items-center overflow-hidden border border-ink/6 bg-navy-50 text-[10px] font-bold text-navy",
        c.team ? "rounded-[5px]" : "rounded-full",
      )}
      aria-hidden="true"
    >
      {src ? (
        <SafeImg
          src={src}
          sizes="20px"
          className="size-full object-cover"
          fallback={initial}
        />
      ) : (
        initial
      )}
    </span>
  );
}

/** 한 동작(좋아요 또는 저장)의 응답 값. from 은 응답을 받을 때의 목록 개수 */
interface Override {
  viewer: string | null;
  from: number;
  on: boolean;
  count: number;
}

/**
 * 컬렉션 한 장. 대표 이미지(없으면 기본 면), 제목·소개, 아래 줄에 만든 쪽(왼쪽)과 좋아요·저장(오른쪽).
 * 카드를 누르면 컬렉션으로 가고, 좋아요·저장은 카드에서 바로 누른다. 마우스를 올리면 서비스 카드처럼
 * 카드가 떠오르고 사진이 살짝 확대되며 서비스 수가 나타난다.
 */
export function CollectionCard({
  c,
  onSavedChange,
}: {
  c: CollectionSummary;
  onSavedChange?: (saved: boolean) => void;
}) {
  const wt = useWt();
  // 좋아요와 저장은 각자 응답만 반영한다(서로의 값을 이전 전체 상태로 덮어쓰지 않는다).
  // 응답을 받은 회원이 지금 회원과 다르거나 목록이 새로 받은 값과 어긋나면 임시 값은 쓰지 않는다.
  const viewer = wt.me?.id ?? null;
  const [likeOv, setLikeOv] = useState<Override | null>(null);
  const [saveOv, setSaveOv] = useState<Override | null>(null);
  const [busy, setBusy] = useState<{ like: boolean; save: boolean }>({
    like: false,
    save: false,
  });
  const useLike = likeOv?.viewer === viewer && likeOv.from === c.likeCount;
  const useSave = saveOv?.viewer === viewer && saveOv.from === c.saveCount;
  const liked = useLike ? likeOv.on : (c.liked ?? false);
  const saved = useSave ? saveOv.on : (c.saved ?? false);
  const likes = useLike ? likeOv.count : c.likeCount;
  const saves = useSave ? saveOv.count : c.saveCount;
  const setBusyKind = (kind: "like" | "save", v: boolean) =>
    setBusy((b) => ({ ...b, [kind]: v }));
  const toggle = (kind: "like" | "save") =>
    wt.requireLogin(
      async () => {
        if (busy[kind]) return;
        setBusyKind(kind, true);
        try {
          if (kind === "like") {
            const r = await (liked
              ? collectionApi.unlike(c.id)
              : collectionApi.like(c.id));
            setLikeOv({
              viewer,
              from: c.likeCount,
              on: r.liked,
              count: r.likeCount,
            });
          } else {
            const r = await (saved
              ? collectionApi.unsave(c.id)
              : collectionApi.save(c.id));
            setSaveOv({
              viewer,
              from: c.saveCount,
              on: r.saved,
              count: r.saveCount,
            });
            onSavedChange?.(r.saved);
          }
        } catch (e) {
          wt.toast(
            failureText(
              kind === "like" ? "좋아요를 처리하지" : "저장을 처리하지",
              toApiError(e),
            ),
            { err: true },
          );
        } finally {
          setBusyKind(kind, false);
        }
      },
      kind === "like"
        ? "좋아요는 로그인한 회원만 누를 수 있어요."
        : "저장은 로그인한 회원만 할 수 있어요.",
    );
  const likeBlocked = c.canLike === false && !liked && !!wt.me;
  const saveBlocked = c.canSave === false && !saved && !!wt.me;
  const flags: ReactNode[] = [];
  if (c.visibility === "PRIVATE")
    flags.push(
      <b key="p" className="text-wine">
        비공개
      </b>,
    );
  if (c.moderation !== "NORMAL")
    flags.push(
      <b key="m" className="text-wine">
        운영 숨김
      </b>,
    );
  return (
    <article className="group/card relative flex h-full min-w-0 flex-col overflow-hidden rounded-lg border border-border bg-card transition-[translate,box-shadow] duration-200 hover:-translate-y-1.5 hover:shadow-hover">
      <RouteLink
        to="collection"
        params={{ id: c.id }}
        className="flex min-w-0 flex-1 flex-col text-inherit focus-visible:outline-offset-[-2px]"
      >
        <div className="relative aspect-[16/9] w-full shrink-0 overflow-hidden bg-navy-50">
          {c.coverImageUrl && (
            <SafeImg
              src={c.coverImageUrl}
              className="absolute inset-0 size-full object-cover transition-transform duration-300 ease-out group-hover/card:scale-105"
              fallback={null}
            />
          )}
        </div>
        {/* 폴더: 뒤판(어두운 면)과 앞판(밝은 면)으로 나눠 윗면 탭이 보이게 한다. 좌측은 가장자리까지 채운다 */}
        <div className="relative z-[1] -mt-5 flex min-w-0 flex-1 flex-col bg-[#e6e2d8] pt-2.5">
          <span
            aria-hidden="true"
            className="absolute -top-3 left-0 h-3.5 w-[104px] rounded-tl-[14px] bg-[#e6e2d8] [clip-path:polygon(0_100%,0_0,82%_0,100%_100%)]"
          />
          <div className="flex min-w-0 flex-1 flex-col gap-1 rounded-t-[12px] bg-card px-4 pt-3 pb-2 shadow-[0_-2px_5px_rgb(36_36_36/0.06)]">
            <div className="flex h-4 items-center gap-2 text-12 text-muted">
              {flags}
              <span className="ml-auto font-semibold text-navy opacity-0 transition-opacity duration-[180ms] group-hover/card:opacity-100 group-focus-within/card:opacity-100 @max-[560px]/app:hidden [@media(hover:none)]:hidden">
                {c.serviceCount}개의 서비스
              </span>
            </div>
            <b className="truncate text-16">{c.title}</b>
            <span className="line-clamp-2 min-h-[2lh] text-13 text-text-2">
              {c.summary}
            </span>
          </div>
        </div>
      </RouteLink>
      <div className="flex min-h-11 items-center gap-2 border-t border-light px-4 py-2 text-12 text-muted">
        <span className="flex min-w-0 flex-1 items-center gap-1.5">
          <MakerAvatar c={c} />
          <span className="truncate">{collectionMakerName(c)}</span>
        </span>
        <div
          className="-mr-1.5 inline-flex items-center gap-1"
          aria-label="반응"
        >
          <button
            type="button"
            className={cx(
              reaction,
              liked ? "font-bold text-wine" : "font-medium text-text-3",
            )}
            aria-pressed={liked}
            aria-label={`좋아요 ${fmt(likes)}`}
            title={
              likeBlocked
                ? "내 컬렉션과 내 팀의 컬렉션에는 좋아요를 누를 수 없어요."
                : liked
                  ? "좋아요 취소"
                  : "좋아요"
            }
            disabled={busy.like}
            aria-disabled={likeBlocked}
            onClick={() =>
              likeBlocked
                ? wt.toast(
                    "내 컬렉션과 내 팀의 컬렉션에는 좋아요를 누를 수 없어요.",
                  )
                : toggle("like")
            }
          >
            <Icon name="heart" size={14} stroke={1.9} fill={liked} />
            {fmt(likes)}
          </button>
          <button
            type="button"
            className={cx(
              reaction,
              saved ? "font-bold text-save" : "font-medium text-text-3",
            )}
            aria-pressed={saved}
            aria-label={`저장 ${fmt(saves)}`}
            title={
              saveBlocked
                ? "내 컬렉션과 내 팀이 관리하는 컬렉션은 저장할 수 없어요."
                : saved
                  ? "저장 해제"
                  : "저장"
            }
            disabled={busy.save}
            aria-disabled={saveBlocked}
            onClick={() =>
              saveBlocked
                ? wt.toast(
                    "내 컬렉션과 내 팀이 관리하는 컬렉션은 저장할 수 없어요.",
                  )
                : toggle("save")
            }
          >
            <Icon name="bookmark" size={14} stroke={1.9} fill={saved} />
            {fmt(saves)}
          </button>
        </div>
      </div>
    </article>
  );
}

/** 컬렉션 목록을 불러오는 동안 보여 주는 자리 표시(카드와 같은 격자·높이) */
export function CollectionGridSkeleton() {
  return (
    <ul
      className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1"
      role="status"
      aria-label="컬렉션을 불러오는 중"
    >
      {[0, 1, 2, 3, 4, 5].map((i) => (
        <li key={i} className="min-w-0">
          <div className="flex h-full flex-col overflow-hidden rounded-lg border border-border bg-card">
            <div className={`${shimmer} aspect-[16/9] w-full`} />
            <div className="flex flex-col gap-2 px-4 pt-3 pb-2">
              <div className={`${shimmer} h-4 w-1/3 rounded-sm`} />
              <div className={`${shimmer} h-[2lh] w-full rounded-sm text-13`} />
            </div>
            <div className="mt-auto min-h-11 border-t border-light" />
          </div>
        </li>
      ))}
    </ul>
  );
}
