"use client";

import { EmptyState } from "@/components/ui/EmptyState";
import { useState } from "react";
import { collectionApi } from "@/api/collections";
import type { CollectionDetail, ServiceBrief } from "@/api/collectionTypes";
import { failureText, toApiError } from "@/api/errors";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { ReportButton } from "@/components/modals/ReportButton";
import { ShareButton } from "@/components/share/ShareButton";
import { pathFor } from "@/lib/routes";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { Button, buttonClass } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { MarkdownContent } from "@/components/ui/MarkdownContent";
import { Note } from "@/components/ui/Note";
import { cx } from "@/lib/cx";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { useLoad } from "@/lib/useLoad";
import { realAuth } from "@/api/auth/config";
import { recordCollectionServiceClick } from "@/api/real/collectionClick";
import { useOwnPageview } from "@/components/analytics/useOwnAnalytics";
import { useWt } from "@/providers/context";
import { CollectionFlatManager } from "./CollectionFlatManager";
import { flattenItems } from "@/domain/collectionTree";
import { ID_BY_CODE } from "@/api/real/codes";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { ViewToggle } from "@/components/service/ViewToggle";

/** 컬렉션 상세: 서비스 목록과 좋아요. 관리 도구는 관리 버튼을 누른 뒤에만 표시한다 */
export function CollectionDetailScreen({
  id,
  initialCollection,
}: {
  id: string;
  /** 서버가 로그인 없이 받은 공개 컬렉션(서버 HTML 용) */
  initialCollection?: CollectionDetail;
}) {
  const wt = useWt();
  const state = useLoad(
    () => collectionApi.get(id),
    `${id}|${wt.me?.id ?? ""}|${wt.myTeams.length}`,
    initialCollection,
  );
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="컬렉션을 찾을 수 없어요"
        notFoundDesc="삭제되었거나 비공개된 컬렉션이에요. 주소를 다시 확인해 주세요."
      >
        {(c) => <Detail c={c} reload={state.reload} />}
      </LoadView>
      <Footer />
    </>
  );
}

function ServiceRow({
  s,
  collectionId,
  card = false,
}: {
  card?: boolean;
  s: ServiceBrief;
  collectionId: string;
}) {
  return (
    <RouteLink
      to="detail"
      params={{ id: s.id }}
      onClick={() => {
        if (realAuth) recordCollectionServiceClick(collectionId, s.id);
      }}
      className={`flex min-w-0 gap-3 rounded-lg border border-border bg-card p-4 hover:border-border-strong ${card ? "h-full flex-col items-start" : "items-center"}`}
    >
      <span
        className={
          card
            ? "grid aspect-[16/9] w-full shrink-0 place-items-center overflow-hidden rounded-md bg-light"
            : "grid size-11 shrink-0 place-items-center overflow-hidden rounded-md bg-light"
        }
      >
        {s.iconUrl || s.thumbnailUrl ? (
          <SafeImg
            src={
              (card
                ? (s.thumbnailUrl ?? s.iconUrl)
                : (s.iconUrl ?? s.thumbnailUrl))!
            }
            className="size-full object-cover"
            fallback={<Icon name="grid" size={18} />}
          />
        ) : (
          <Icon name="grid" size={18} />
        )}
      </span>
      <span className="min-w-0 flex-1">
        <b className="block truncate">{s.name}</b>
        <span className="block truncate text-13 text-text-2">{s.tagline}</span>
        <span className="block truncate text-12 text-muted">
          {s.team
            ? s.team.name
            : s.owner
              ? `${s.owner.nickname} @${s.owner.username}`
              : ""}
          {s.availability === "UNAVAILABLE" && " · 운영 중지"}
        </span>
      </span>
    </RouteLink>
  );
}

function Detail({ c, reload }: { c: CollectionDetail; reload: () => void }) {
  const wt = useWt();
  useOwnPageview("COLLECTION", c.visibility === "PUBLIC" ? c.id : null);
  const [likeBusy, setLikeBusy] = useState(false);
  const [saveBusy, setSaveBusy] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [managing, setManaging] = useState(false);
  const [sort, setSort] = useState<"latest" | "oldest" | "popular">("latest");
  const [view, setView] = useState<"card" | "list">("card");
  const items = flattenItems(c.tree)
    .flatMap((i) => (i.service ? [i.service] : []))
    .filter(
      (s) =>
        !wt.listFilter.cats.length ||
        s.categories?.some((cat) =>
          wt.listFilter.cats.includes(ID_BY_CODE[cat] ?? cat),
        ),
    )
    .sort((a, b) =>
      sort === "popular"
        ? (b.likes ?? 0) - (a.likes ?? 0)
        : (sort === "latest" ? -1 : 1) *
          (a.createdAt ?? "").localeCompare(b.createdAt ?? ""),
    );
  const visible = c.serviceCount;
  const maker = c.team ? (
    c.team.moderated ? (
      <span className="inline-flex items-center gap-1.5">
        <TeamAvatar team={c.team} size={22} />
        {c.team.name}
      </span>
    ) : (
      <RouteLink
        to="team"
        params={{ id: c.team.id }}
        className="inline-flex items-center gap-1.5 hover:underline"
      >
        <TeamAvatar team={c.team} size={22} />
        {c.team.name}
      </RouteLink>
    )
  ) : c.owner ? (
    <RouteLink
      to="profile"
      params={{ id: c.owner.id }}
      className="inline-flex items-center gap-1.5 hover:underline"
    >
      <span className="inline-grid size-[22px] shrink-0 place-items-center overflow-hidden rounded-full border border-ink/6 bg-light text-11 font-bold text-ink">
        {c.ownerAvatarUrl ? (
          <SafeImg
            src={c.ownerAvatarUrl}
            className="size-full object-cover"
            fallback={c.owner.nickname.slice(0, 1)}
          />
        ) : (
          c.owner.nickname.slice(0, 1)
        )}
      </span>
      {c.owner.nickname}
    </RouteLink>
  ) : null;
  const toggleLike = () =>
    wt.requireLogin(async () => {
      setLikeBusy(true);
      try {
        if (c.liked) await collectionApi.unlike(c.id);
        else await collectionApi.like(c.id);
        reload();
      } catch (e) {
        wt.toast(failureText("좋아요를 처리하지", toApiError(e)), {
          err: true,
        });
      } finally {
        setLikeBusy(false);
      }
    }, "좋아요는 로그인한 회원만 누를 수 있어요.");
  const toggleSave = () =>
    wt.requireLogin(async () => {
      setSaveBusy(true);
      try {
        if (c.saved) await collectionApi.unsave(c.id);
        else await collectionApi.save(c.id);
        reload();
      } catch (e) {
        wt.toast(failureText("저장을 처리하지", toApiError(e)), {
          err: true,
        });
      } finally {
        setSaveBusy(false);
      }
    }, "컬렉션 저장은 로그인한 회원만 할 수 있어요.");
  // 로그인하지 않았으면 제한 안내 대신 로그인 유도(requireLogin)로 간다. 안내는 로그인한 회원에게만 보인다
  const likeBlocked = !!wt.me && !c.canLike && !c.liked;
  const saveBlocked = !!wt.me && !c.canSave && !c.saved;
  return (
    <div className="page-wrap">
      <div className="pt-6 pb-6">
        <RouteLink
          to="collections"
          className="mb-4 inline-flex w-fit items-center gap-1 text-13 text-muted hover:text-ink"
        >
          <Icon name="chevLeft" size={16} />
          모음터
        </RouteLink>
        {c.coverImageUrl && (
          <div className="mb-5 aspect-[16/5] w-full overflow-hidden rounded-lg bg-navy-50">
            <SafeImg
              src={c.coverImageUrl}
              className="size-full object-cover"
              fallback={null}
            />
          </div>
        )}
        <h1 className="m-0 flex flex-wrap items-center gap-2.5 text-28 font-extrabold tracking-[-0.02em]">
          {c.title}
          {c.visibility === "PRIVATE" && (
            <span className="rounded-pill bg-wine-50 px-2.5 py-1 text-12 font-bold text-wine">
              비공개
            </span>
          )}
        </h1>
        <p className="mt-1.5 mb-0 text-15 text-text-2">{c.summary}</p>
        <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2 text-14 text-muted">
          {maker}
          <span className="inline-flex items-center gap-1" title="서비스">
            <Icon name="layers" size={15} />
            {visible}
          </span>
          <button
            type="button"
            className={cx(
              "inline-flex items-center gap-1 rounded-pill px-1.5 py-1 tabular-nums transition-colors hover:bg-light disabled:opacity-50",
              c.liked ? "font-bold text-like" : "text-muted",
            )}
            disabled={likeBusy}
            aria-disabled={likeBlocked}
            aria-pressed={c.liked}
            aria-label={`좋아요 ${c.likeCount}`}
            title={c.liked ? "좋아요 취소" : "좋아요"}
            onClick={() =>
              likeBlocked
                ? wt.toast(
                    "내 컬렉션과 내 팀의 컬렉션에는 좋아요를 누를 수 없어요.",
                  )
                : toggleLike()
            }
          >
            <Icon name="heart" size={16} stroke={1.9} fill={c.liked} />
            {c.likeCount}
          </button>
          <button
            type="button"
            className={cx(
              "inline-flex items-center gap-1 rounded-pill px-1.5 py-1 tabular-nums transition-colors hover:bg-light disabled:opacity-50",
              c.saved ? "font-bold text-save" : "text-muted",
            )}
            disabled={saveBusy}
            aria-disabled={saveBlocked}
            aria-pressed={c.saved}
            aria-label={`저장 ${c.saveCount}`}
            title={c.saved ? "저장 취소" : "저장"}
            onClick={() =>
              saveBlocked
                ? wt.toast(
                    "내 컬렉션과 내 팀이 관리하는 컬렉션은 저장할 수 없어요.",
                  )
                : toggleSave()
            }
          >
            <Icon name="bookmark" size={16} stroke={1.9} fill={c.saved} />
            {c.saveCount}
          </button>
          <ShareButton
            iconOnly
            target={{
              type: "collection",
              id: c.id,
              path: pathFor("collection", { id: c.id }),
              title: c.title,
              isPublic: c.visibility === "PUBLIC",
              campaignOwner: c.manage != null && c.owner != null && !c.team,
            }}
          />
          {c.manage && (
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setManaging((v) => !v)}
            >
              {managing ? "관리 닫기" : "컬렉션 관리"}
            </Button>
          )}
          {c.manage && managing && (
            <RouteLink
              to="collectionEdit"
              params={{ id: c.id }}
              className={buttonClass({ variant: "ghost", size: "sm" })}
            >
              정보 수정
            </RouteLink>
          )}
          {!c.manage && (
            <ReportButton
              className="ml-auto"
              target={{
                targetType: "COLLECTION",
                targetId: c.id,
                label: c.title,
              }}
            >
              컬렉션 신고
            </ReportButton>
          )}
        </div>
        {c.moderation !== "NORMAL" && c.manage && (
          <Note tone="wine" className="mt-3">
            운영 검토로 숨겨진 컬렉션이에요. 공개로 바꿀 수 없어요.
          </Note>
        )}
      </div>
      <hr className="m-0 h-px border-0 bg-border" />
      {c.description && (
        <section className="mt-6" aria-label="상세 설명">
          <MarkdownContent images={false}>{c.description}</MarkdownContent>
        </section>
      )}
      {c.manage && managing && (
        <CollectionFlatManager
          c={c}
          reload={reload}
          onDelete={() => setDeleting(true)}
        />
      )}
      <section className="mt-6 mb-10" aria-label="포함한 서비스">
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
          <SegmentedControl
            label="정렬"
            value={sort}
            onChange={setSort}
            options={[
              ["latest", "최신순"],
              ["oldest", "과거순"],
              ["popular", "인기순"],
            ]}
          />
          <ViewToggle value={view} onChange={setView} />
        </div>
        {items.length === 0 ? (
          <EmptyState
            nubi
            title="조건에 맞는 서비스가 없어요"
            desc="필터를 바꿔 보세요."
          />
        ) : (
          <ul
            className={`m-0 grid list-none gap-4 p-0 ${view === "card" ? "grid-cols-3 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1" : "grid-cols-1"}`}
          >
            {items.map((service) => (
              <li key={service.id} className="min-w-0">
                <ServiceRow
                  s={service}
                  collectionId={c.id}
                  card={view === "card"}
                />
              </li>
            ))}
          </ul>
        )}
      </section>
      {deleting && (
        <ConfirmDeleteModal
          title="컬렉션을 삭제할까요?"
          body="컬렉션과 담은 서비스 연결이 삭제돼요. 원래 서비스는 그대로 남아요. 보유 한도는 다시 비워져요."
          onClose={() => setDeleting(false)}
          onConfirm={async () => {
            try {
              await collectionApi.remove(c.id);
              wt.toast("컬렉션을 삭제했어요.");
              wt.go("collections");
              return true;
            } catch (e) {
              wt.toast(failureText("컬렉션을 삭제하지", toApiError(e)), {
                err: true,
              });
              return false;
            }
          }}
        />
      )}
    </div>
  );
}
