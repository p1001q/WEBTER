"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import type { Service, User } from "@/api/types";
import type { Page } from "@/api/teamTypes";
import { fetchUserServices } from "@/api/real/teamApi";
import { collectionApi } from "@/api/collections";
import { teamApi } from "@/api/teams";
import { CollectionCard } from "../../../collections/_components/CollectionCard";
import { Button } from "@/components/ui/Button";
import { Tabs } from "@/components/ui/Tabs";
import { useLoad } from "@/lib/useLoad";
import { usePagedList } from "@/lib/usePagedList";
import { FollowSection } from "@/components/follow/FollowSection";
import { Footer } from "@/components/layout/Footer";
import { Restricted } from "@/components/layout/Restricted";
import { Avatar } from "@/components/ui/Avatar";
import { CopyContactEmail } from "@/components/ui/CopyContactEmail";
import { CopyHandle } from "@/components/ui/CopyHandle";
import { EmptyState } from "@/components/ui/EmptyState";
import { useOwnPageview } from "@/components/analytics/useOwnAnalytics";
import { ReportButton } from "@/components/modals/ReportButton";
import { ShareButton } from "@/components/share/ShareButton";
import { pathFor } from "@/lib/routes";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { fmtNum } from "@/domain/format";
import { LINK_ICON, LINK_LABEL } from "@/domain/options";
import { linkCheck, normalizeLink, trimLink } from "@/domain/profileLinks";
import { setActiveSearchTab } from "@/lib/searchTab";
import { useWt } from "@/providers/context";
import { TeamBadges } from "./TeamBadges";
import { MyServiceList } from "../../../mypage/_components/MyServiceList";

/** 제작자 프로필: 소개·연락 이메일·외부 링크·등록한 서비스 */
export function ProfileScreen({
  id,
  initialUser,
  initialServices,
}: {
  id: string;
  /** 서버가 로그인 없이 받은 공개 프로필(서버 HTML 용). 앱 상태로 다시 받기 전까지 쓴다 */
  initialUser?: User;
  /** 서버가 받은 서비스 탭 첫 페이지(전체) */
  initialServices?: Page<Service>;
}) {
  const wt = useWt();
  const { loadProfile } = wt;
  const [loaded, setLoaded] = useState(false);
  // 실제 서버 연결에서는 서버가 가진 소개·외부 링크를 가져와 채운다(실패해도 이미 있는 정보로 보여 준다)
  useEffect(() => {
    loadProfile(id)
      .catch(() => {})
      .finally(() => setLoaded(true));
  }, [id, loadProfile]);
  const fromState = Object.hasOwn(wt.users, id) ? wt.users[id] : undefined;
  const u = (loaded ? fromState : undefined) ?? initialUser ?? fromState;
  useOwnPageview("PROFILE", u && !u.profileModerated ? u.id : null);
  // 팀원으로 속한 팀(제재된 팀 제외)
  const teams = useLoad(() => teamApi.userTeams(id), id);
  const [tab, setTab] = useState<"services" | "collections">("services");
  const [svScope, setSvScope] = useState<"all" | "personal" | "team">("all");
  const [coScope, setCoScope] = useState<"made" | "included">("made");
  const teamIds = new Set(
    teams.status === "ready" ? teams.data.map((t) => t.id) : [],
  );
  // 이 회원이 만든 공개 컬렉션과 이 회원이 소유자·관리자인 팀의 공개 컬렉션
  const collections = usePagedList(
    (page) => collectionApi.ofUser(id, page, coScope),
    `c|${id}|${coScope}|${wt.me?.id ?? ""}`,
  );
  const scoped = usePagedList(
    async (page) => {
      if (realAuth) return fetchUserServices(id, svScope, page);
      const items = wt.publicServices.filter((s) =>
        svScope === "personal"
          ? s.owner === id
          : svScope === "team"
            ? !!s.team && teamIds.has(s.team.id)
            : s.owner === id || (!!s.team && teamIds.has(s.team.id)),
      );
      return { items, page: 0, size: items.length, total: items.length };
    },
    `${id}|${svScope}|${realAuth ? "" : teams.status}`,
    svScope === "all" ? initialServices : undefined,
  );
  // 서비스 탭에서만 사이드바가 용도 필터로 동작한다
  useEffect(() => {
    setActiveSearchTab(tab === "services" ? "profile-services" : null);
    return () => setActiveSearchTab(null);
  }, [tab]);
  if (!u)
    return (
      <Restricted
        variant="notFound"
        title="사용자를 찾을 수 없어요"
        desc="탈퇴했거나 주소가 잘못되었어요."
      />
    );
  const list = wt.publicServices.filter((s) => s.owner === u.id);
  // 실제 서버 연결에서는 서버가 공개 개인·팀 서비스와 좋아요 관계로 센 공식 집계를 쓴다(받아 온 목록 일부로 다시 세지 않는다)
  const serviceCount = realAuth && u.stats ? u.stats.serviceCount : list.length;
  const recommendations =
    realAuth && u.stats
      ? u.stats.receivedLikes
      : list.reduce((total, s) => total + wt.agg(s).up, 0);
  const isMe = !!wt.me && wt.me.id === u.id;
  const links = u.links.filter(
    ([kind, url]) => trimLink(url) && !linkCheck(kind, url),
  );
  const shownCollections = collections.items;
  const stat =
    "inline-flex items-center gap-1.5 text-15 font-extrabold text-ink";
  const header = (counts: React.ReactNode, action: React.ReactNode) => (
    <>
      <div className="col-start-2 row-start-1 flex min-w-0 translate-y-3 flex-col gap-2">
        <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-text-3">
          <span
            className={stat}
            title="등록한 서비스"
            aria-label={`등록한 서비스 ${serviceCount}개`}
          >
            <Icon name="layers" size={18} className="text-text-3" />
            {fmtNum(serviceCount)}
          </span>
          <span
            className={stat}
            title="받은 좋아요"
            aria-label={`받은 좋아요 ${recommendations}개`}
          >
            <Icon name="heart" size={18} className="text-like" />
            {fmtNum(recommendations)}
          </span>
          {counts && (
            <>
              <span aria-hidden="true" className="h-4 w-px bg-border-strong" />
              <span className="flex items-center gap-x-6">{counts}</span>
            </>
          )}
        </div>
      </div>
      <div className="col-start-2 row-start-2 flex min-w-0 flex-col gap-2">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
          <h1 className="m-0 flex flex-wrap items-baseline gap-2.5 text-28 font-extrabold tracking-[-0.02em]">
            {u.nick}
            <CopyHandle handle={u.handle} />
            {isMe && (
              <RouteLink
                to="mypage"
                params={{ tab: "settings" }}
                className="text-13 font-medium text-muted underline underline-offset-[3px] hover:text-ink"
              >
                프로필 설정
              </RouteLink>
            )}
          </h1>
          {!isMe && action}
        </div>
        {u.bio && <p className="m-0 text-text-2">{u.bio}</p>}
        {u.contactEmail?.trim() && (
          <CopyContactEmail email={u.contactEmail.trim()} />
        )}
      </div>
      <div className="col-start-2 row-start-3 min-w-0">
        {links.length > 0 && (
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
        )}
      </div>
    </>
  );
  return (
    <>
      <div className="page-wrap">
        <div className="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-x-6 gap-y-3 pt-8 pb-6">
          <div className="col-start-1 row-start-2 translate-y-1.5 self-center">
            <Avatar user={u} size={96} />
          </div>
          {!u.profileModerated && (
            <div className="col-start-1 row-start-3 flex justify-center self-center">
              <ShareButton
                iconOnly
                className="size-9! rounded-full! border-0! bg-transparent! p-0! text-text-3! hover:bg-light! hover:text-ink!"
                target={{
                  type: "profile",
                  id: u.id,
                  path: pathFor("profile", { id: u.id }),
                  title: u.nick,
                }}
              />
            </div>
          )}
          {u.profileModerated ? (
            header(null, null)
          ) : (
            <FollowSection
              kind="user"
              id={u.id}
              render={({ counts, action }) => header(counts, action)}
            />
          )}
          <div className="col-start-2 row-start-4 flex gap-2 justify-self-end">
            {!u.profileModerated && !isMe && (
              <ReportButton
                target={{
                  targetType: "PROFILE",
                  targetId: u.id,
                  label: u.nick,
                }}
              >
                프로필 신고
              </ReportButton>
            )}
          </div>
        </div>
        <hr className="m-0 h-px border-0 bg-border" />
        <Tabs<"services" | "collections">
          value={tab}
          onChange={setTab}
          items={[
            ["services", "서비스"],
            ["collections", "컬렉션"],
          ]}
        />
        {tab === "services" && (
          <section aria-label="서비스">
            <Tabs<"all" | "personal" | "team">
              sub
              value={svScope}
              onChange={setSvScope}
              items={[
                ["all", "전체"],
                ["personal", "개인"],
                ["team", "팀"],
              ]}
            />
            <div className="pt-5">
              {svScope === "team" && teams.status === "ready" && (
                <TeamBadges teams={teams.data} />
              )}
              {scoped.status === "loading" ? (
                <p className="text-muted" aria-busy="true">
                  불러오는 중…
                </p>
              ) : scoped.status === "error" ? (
                <div role="alert" className="py-8 text-center">
                  <p className="mb-3 text-text-2">
                    서비스를 불러오지 못했어요.
                  </p>
                  <Button variant="ghost" onClick={scoped.retry}>
                    다시 시도
                  </Button>
                </div>
              ) : scoped.items.length ? (
                <>
                  <MyServiceList
                    key={`${u.id}|${svScope}`}
                    kind="profile"
                    items={scoped.items}
                  />
                  {scoped.hasMore && (
                    <div className="mt-8 text-center">
                      <Button
                        variant="ghost"
                        disabled={scoped.more === "loading"}
                        onClick={scoped.loadMore}
                      >
                        {scoped.more === "loading" ? "불러오는 중…" : "더 보기"}
                      </Button>
                    </div>
                  )}
                </>
              ) : (
                <EmptyState
                  title={
                    svScope === "team"
                      ? "팀 서비스가 없어요"
                      : "공개된 서비스가 없어요"
                  }
                  desc="공개된 서비스가 생기면 이곳에 보여요."
                />
              )}
            </div>
          </section>
        )}
        {tab === "collections" && (
          <section aria-label="컬렉션">
            <Tabs<"made" | "included">
              sub
              value={coScope}
              onChange={setCoScope}
              items={[
                ["made", "만든 컬렉션"],
                ["included", "속한 컬렉션"],
              ]}
            />
            <div className="pt-5">
              {collections.status === "loading" ? (
                <p className="text-muted" aria-busy="true">
                  불러오는 중…
                </p>
              ) : shownCollections.length ? (
                <>
                  <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
                    {shownCollections.map((c) => (
                      <li key={c.id} className="min-w-0">
                        <CollectionCard c={c} />
                      </li>
                    ))}
                  </ul>
                  {collections.hasMore && (
                    <div className="mt-6 text-center">
                      <Button
                        variant="ghost"
                        disabled={collections.more === "loading"}
                        onClick={collections.loadMore}
                      >
                        {collections.more === "loading"
                          ? "불러오는 중…"
                          : "더 보기"}
                      </Button>
                    </div>
                  )}
                </>
              ) : (
                <EmptyState
                  title={
                    coScope === "included"
                      ? "속한 컬렉션이 없어요"
                      : "공개된 컬렉션이 없어요"
                  }
                  desc="공개된 컬렉션이 생기면 이곳에 보여요."
                />
              )}
            </div>
          </section>
        )}
      </div>
      <Footer />
    </>
  );
}
