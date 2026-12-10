"use client";

import { useState, type ReactNode } from "react";
import { realAuth } from "@/api/auth/config";
import { failureText, toApiError } from "@/api/errors";
import { fetchTeamServices } from "@/api/real/teamApi";
import { collectionApi } from "@/api/collections";
import { teamApi } from "@/api/teams";
import type { Page, TeamDetail, TeamMemberView } from "@/api/teamTypes";
import type { Service } from "@/api/types";
import { FollowSection } from "@/components/follow/FollowSection";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { useOwnPageview } from "@/components/analytics/useOwnAnalytics";
import { ReportButton } from "@/components/modals/ReportButton";
import { ShareButton } from "@/components/share/ShareButton";
import { pathFor } from "@/lib/routes";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { ServiceList } from "@/components/service/ServiceList";
import { CollectionCard } from "../../collections/_components/CollectionCard";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { CopyContactEmail } from "@/components/ui/CopyContactEmail";
import { CopyHandle } from "@/components/ui/CopyHandle";
import { EmptyState } from "@/components/ui/EmptyState";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { Tabs } from "@/components/ui/Tabs";
import {
  PROFILE_SHARE_CLASS,
  PROFILE_STAT,
  ProfileHeaderLayout,
} from "@/components/profile/ProfileHeaderLayout";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { fmtNum } from "@/domain/format";
import { LINK_ICON, LINK_LABEL } from "@/domain/options";
import { linkCheck, normalizeLink, trimLink } from "@/domain/profileLinks";
import { canManageTeam, lastOwnerBlock, ROLE_LABEL } from "@/domain/team";
import { useLoad } from "@/lib/useLoad";
import { usePagedList } from "@/lib/usePagedList";
import { useWt } from "@/providers/context";
import type { LinkKind } from "@/api/types";

type Tab = "services" | "collections" | "members";

/** 팀 프로필(공개). 구성원 명단은 비회원에게도 보인다. 제재된 팀은 이름·아이디·소개·연락 정보를 가린다 */
export function TeamProfileScreen({
  id,
  initialTeam,
  initialServices,
}: {
  id: string;
  /** 서버가 로그인 없이 받은 공개 팀 프로필(서버 HTML 용) */
  initialTeam?: TeamDetail;
  /** 서버가 받은 서비스 탭 첫 페이지 */
  initialServices?: Page<Service>;
}) {
  const wt = useWt();
  const state = useLoad(
    () => teamApi.get(id),
    `${id}|${wt.me?.id ?? ""}|${wt.myTeams.length}`,
    initialTeam,
  );
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="팀을 찾을 수 없어요"
        notFoundDesc="삭제되었거나 볼 수 없는 팀이에요. 주소를 다시 확인해 주세요."
      >
        {(team) => <Profile team={team} initialServices={initialServices} />}
      </LoadView>
      <Footer />
    </>
  );
}

function Profile({
  team,
  initialServices,
}: {
  team: TeamDetail;
  initialServices?: Page<Service>;
}) {
  const wt = useWt();
  const [tab, setTab] = useState<Tab>("services");
  const [leaving, setLeaving] = useState(false);
  useOwnPageview("TEAM", team.moderated ? null : team.id);
  const mine = team.role !== null;
  const links = team.links.flatMap(({ kind, url }) =>
    kind in LINK_LABEL && trimLink(url) && !linkCheck(kind as LinkKind, url)
      ? [[kind as LinkKind, url] as const]
      : [],
  );
  const services = usePagedList(
    (page) =>
      realAuth
        ? fetchTeamServices(team.id, page)
        : Promise.resolve({
            items: wt.publicServices.filter((s) => s.team?.id === team.id),
            page: 0,
            size: 20,
            total: wt.publicServices.filter((s) => s.team?.id === team.id)
              .length,
          }),
    `s|${team.id}`,
    initialServices,
  );
  const collections = usePagedList(
    (page) => collectionApi.ofTeam(team.id, page),
    `c|${team.id}|${wt.me?.id ?? ""}`,
  );
  const members = usePagedList(
    (page) =>
      teamApi.members(team.id, page).then((p) => ({
        ...p,
        items: p.items.map((m) => ({ ...m, id: m.user.id })),
      })),
    `m|${team.id}`,
  );
  // 구성원을 모두 받은 뒤에만 마지막 팀 소유자 여부를 화면에서 알려 준다(서버도 같은 규칙으로 거절한다)
  const leaveBlock =
    team.role && !members.hasMore && members.status === "ready"
      ? lastOwnerBlock(members.items, team.role, "leave")
      : null;
  // 사용자 프로필과 같은 배치: 큰 이미지 · 숫자 줄 · 이름 줄(팔로우·공유) · 소개 · 연락처 · 외부 링크
  const header = (counts: ReactNode, action: ReactNode) => (
    <ProfileHeaderLayout
      avatar={<TeamAvatar team={team} size={96} />}
      avatarFooter={
        !team.moderated ? (
          <ShareButton
            iconOnly
            className={PROFILE_SHARE_CLASS}
            target={{
              type: "team",
              id: team.id,
              path: pathFor("team", { id: team.id }),
              title: team.name,
            }}
          />
        ) : undefined
      }
      stats={
        <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-text-3">
          <span
            className={PROFILE_STAT}
            title="서비스"
            aria-label={`서비스 ${team.serviceCount}개`}
          >
            <Icon name="layers" size={18} className="text-text-3" />
            {fmtNum(team.serviceCount)}
          </span>
          <span
            className={PROFILE_STAT}
            title="컬렉션"
            aria-label={`컬렉션 ${team.collectionCount}개`}
          >
            <Icon name="folder" size={18} className="text-text-3" />
            {fmtNum(team.collectionCount)}
          </span>
          <span
            className={PROFILE_STAT}
            title="구성원"
            aria-label={`구성원 ${team.memberCount}명`}
          >
            <Icon name="user" size={18} className="text-text-3" />
            {fmtNum(team.memberCount)}
          </span>
          {counts && (
            <>
              <span aria-hidden="true" className="h-4 w-px bg-border-strong" />
              <span className="flex items-center gap-x-6">{counts}</span>
            </>
          )}
        </div>
      }
      title={
        <>
          <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
            <h1 className="m-0 flex flex-wrap items-baseline gap-2.5 text-28 font-extrabold tracking-[-0.02em]">
              {team.name}
              {team.publicId && <CopyHandle handle={team.publicId} />}
            </h1>
            {action}
          </div>
          {team.moderated && !mine && (
            <p className="m-0 text-text-2">
              운영 검토로 비공개된 팀이에요. 팀 서비스와 컬렉션은 그대로 보여요.
            </p>
          )}
          <p className="m-0 min-h-[1.5em] text-text-2">
            {team.bio || <span className="text-text-3">-</span>}
          </p>
          <div className="min-h-6">
            {team.contactEmail ? (
              <CopyContactEmail email={team.contactEmail} />
            ) : (
              <span className="text-text-3">-</span>
            )}
          </div>
        </>
      }
      links={
        links.length > 0 ? (
          <div
            className="flex flex-wrap gap-1.5"
            aria-label="외부 링크"
            data-component="profile-links"
          >
            {links.map(([k, url]) => (
              <a
                key={k}
                href={normalizeLink(url)}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex h-8 items-center gap-1.5 rounded-pill border border-border bg-card px-2.5 text-13 font-semibold hover:border-border-strong"
                aria-label={`${LINK_LABEL[k]} (외부 링크)`}
              >
                <Icon name={LINK_ICON[k]} size={15} />
                {LINK_LABEL[k]}
              </a>
            ))}
          </div>
        ) : (
          <span className="inline-flex h-8 items-center text-text-3">-</span>
        )
      }
    />
  );
  return (
    <div className="page-wrap">
      {team.moderated ? (
        header(null, null)
      ) : (
        <FollowSection
          kind="team"
          id={team.id}
          render={({ counts, action }) => header(counts, action)}
        />
      )}
      <hr className="m-0 h-px border-0 bg-border" />
      <section>
        <Tabs
          value={tab}
          onChange={setTab}
          items={[
            ["services", "서비스", services.total],
            ["collections", "컬렉션", team.collectionCount],
            ["members", "구성원", team.memberCount],
          ]}
          asideFlush
          trail={
            canManageTeam(team.role) ? (
              <RouteLink
                to="teamManage"
                params={{ id: team.id }}
                className="ml-2 text-13 font-medium whitespace-nowrap text-muted underline underline-offset-[3px] hover:text-ink"
              >
                팀 관리
              </RouteLink>
            ) : undefined
          }
          aside={
            <div className="flex items-center gap-4">
              {mine && (
                <button
                  type="button"
                  className="cursor-pointer border-0 bg-transparent p-0 text-13 font-semibold text-wine hover:underline"
                  onClick={() => setLeaving(true)}
                >
                  팀 탈퇴
                </button>
              )}
              {!team.moderated && !mine && (
                <ReportButton
                  target={{
                    targetType: "TEAM",
                    targetId: team.id,
                    label: team.name,
                  }}
                >
                  팀 신고
                </ReportButton>
              )}
            </div>
          }
        />
        {tab === "services" ? (
          <div className="mt-6">
            {services.status === "loading" ? (
              <p className="text-muted" aria-busy="true">
                불러오는 중…
              </p>
            ) : services.status === "error" ? (
              <div role="alert" className="py-8 text-center">
                <p className="mb-3 text-text-2">서비스를 불러오지 못했어요.</p>
                <Button variant="ghost" onClick={services.retry}>
                  다시 시도
                </Button>
              </div>
            ) : services.items.length ? (
              <>
                <ServiceList
                  items={services.items}
                  view={wt.view}
                  heading="h2"
                />
                <MoreButton list={services} />
              </>
            ) : (
              <EmptyState
                title="공개된 서비스가 없어요"
                desc="팀이 공개한 서비스가 생기면 이곳에 보여요."
                icon="grid"
              />
            )}
          </div>
        ) : tab === "collections" ? (
          <div className="mt-6">
            {collections.status === "loading" ? (
              <p className="text-muted" aria-busy="true">
                불러오는 중…
              </p>
            ) : collections.status === "error" ? (
              <div role="alert" className="py-8 text-center">
                <p className="mb-3 text-text-2">컬렉션을 불러오지 못했어요.</p>
                <Button variant="ghost" onClick={collections.retry}>
                  다시 시도
                </Button>
              </div>
            ) : collections.items.length ? (
              <>
                <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
                  {collections.items.map((c) => (
                    <li key={c.id} className="min-w-0">
                      <CollectionCard c={c} />
                    </li>
                  ))}
                </ul>
                <MoreButton list={collections} />
              </>
            ) : (
              <EmptyState
                title="공개된 컬렉션이 없어요"
                desc="팀이 공개한 컬렉션이 생기면 이곳에 보여요."
                icon="grid"
              />
            )}
          </div>
        ) : (
          <MemberList team={team} list={members} />
        )}
      </section>
      {leaving && (
        <ConfirmDeleteModal
          title="팀에서 탈퇴할까요?"
          body={
            leaveBlock ??
            `${team.name} 팀에서 나가요. 팀 서비스 관리 권한을 잃고, 다시 가입하려면 초대나 가입 코드가 필요해요.`
          }
          confirm="팀 탈퇴"
          onClose={() => setLeaving(false)}
          onConfirm={async () => {
            if (leaveBlock) {
              wt.toast(leaveBlock, { err: true });
              return false;
            }
            try {
              await teamApi.leave(team.id);
              void wt.reloadMyTeams();
              wt.toast("팀에서 탈퇴했어요.");
              wt.go("teams");
              return true;
            } catch (e) {
              wt.toast(failureText("팀에서 탈퇴하지", toApiError(e)), {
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

function MoreButton({
  list,
}: {
  list: { hasMore: boolean; more?: "loading" | "failed"; loadMore: () => void };
}) {
  if (!list.hasMore) return null;
  return (
    <div className="mt-8 text-center" data-component="list-more">
      {list.more === "failed" && (
        <p className="mb-3 text-text-2" role="alert">
          더 불러오지 못했어요.
        </p>
      )}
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
  );
}

function MemberList({
  team,
  list,
}: {
  team: TeamDetail;
  list: ReturnType<typeof usePagedList<TeamMemberView & { id: string }>>;
}) {
  return (
    <div className="mt-6">
      {list.status === "loading" ? (
        <p className="text-muted" aria-busy="true">
          불러오는 중…
        </p>
      ) : list.status === "error" ? (
        <div role="alert" className="py-8 text-center">
          <p className="mb-3 text-text-2">구성원을 불러오지 못했어요.</p>
          <Button variant="ghost" onClick={list.retry}>
            다시 시도
          </Button>
        </div>
      ) : (
        <>
          <ul
            className="m-0 grid list-none grid-cols-3 gap-2 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1"
            aria-label={`${team.name} 구성원`}
          >
            {list.items.map((m) => (
              <li
                key={m.user.id}
                className="flex items-center gap-3 rounded-lg border border-border bg-card px-4 py-3"
              >
                <RouteLink
                  to="profile"
                  params={{ id: m.user.id }}
                  className="flex min-w-0 flex-1 items-center gap-3 hover:underline"
                >
                  <Avatar
                    user={{
                      id: m.user.id,
                      nick: m.user.nickname,
                      handle: m.user.username,
                      color: "#E3E8F0",
                      bio: "",
                      links: [],
                      avatarImg: m.user.avatarUrl,
                    }}
                    size={40}
                  />
                  <span className="min-w-0">
                    <b className="block truncate">{m.user.nickname}</b>
                    <span className="font-mono text-12 text-muted">
                      @{m.user.username}
                    </span>
                  </span>
                </RouteLink>
                <span className="rounded-pill bg-light px-2.5 py-1 text-12 font-semibold">
                  {ROLE_LABEL[m.role]}
                </span>
              </li>
            ))}
          </ul>
          <MoreButton list={list} />
        </>
      )}
    </div>
  );
}
