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
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { useLoad } from "@/lib/useLoad";
import { usePagedList } from "@/lib/usePagedList";
import { FollowSection } from "@/components/follow/FollowSection";
import { Footer } from "@/components/layout/Footer";
import { Restricted } from "@/components/layout/Restricted";
import { SectionHead } from "@/components/layout/SectionHead";
import { ServiceList } from "@/components/service/ServiceList";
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
import { useWt } from "@/providers/context";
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
  // 소속 팀(제재된 팀 제외)과 서비스 탭: 전체·개인·팀
  const teams = useLoad(() => teamApi.userTeams(id), id);
  const [scope, setScope] = useState<"all" | "personal" | "team">("all");
  const teamIds = new Set(
    teams.status === "ready" ? teams.data.map((t) => t.id) : [],
  );
  // 이 회원이 만든 공개 컬렉션과 이 회원이 소유자·관리자인 팀의 공개 컬렉션
  const collections = usePagedList(
    (page) => collectionApi.ofUser(id, page),
    `c|${id}`,
  );
  const scoped = usePagedList(
    async (page) => {
      if (realAuth) return fetchUserServices(id, scope, page);
      const items = wt.publicServices.filter((s) =>
        scope === "personal"
          ? s.owner === id
          : scope === "team"
            ? !!s.team && teamIds.has(s.team.id)
            : s.owner === id || (!!s.team && teamIds.has(s.team.id)),
      );
      return { items, page: 0, size: items.length, total: items.length };
    },
    `${id}|${scope}|${realAuth ? "" : teams.status}`,
    initialServices,
  );
  if (!u)
    return (
      <Restricted
        variant="notFound"
        title="사용자를 찾을 수 없어요"
        desc="탈퇴했거나 주소가 잘못되었어요."
      />
    );
  const list = wt.publicServices.filter((s) => s.owner === u.id);
  const recommendations = list.reduce((total, s) => total + wt.agg(s).up, 0);
  const isMe = !!wt.me && wt.me.id === u.id;
  const links = u.links.filter(
    ([kind, url]) => trimLink(url) && !linkCheck(kind, url),
  );
  return (
    <>
      <div className="page-wrap">
        <div className="flex flex-wrap items-center gap-6 pt-8 pb-6">
          <Avatar user={u} size={96} />
          <div className="flex min-w-[240px] flex-1 flex-col gap-1.5">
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
            {u.bio && <p className="m-0 text-text-2">{u.bio}</p>}
            {u.contactEmail?.trim() && (
              <CopyContactEmail email={u.contactEmail.trim()} />
            )}
            <div className="flex flex-wrap gap-5 text-14 text-muted">
              <span>
                등록한 서비스
                <b className="ml-0.5 font-extrabold text-ink">{list.length}</b>
              </span>
              <span>
                받은 추천
                <b className="ml-0.5 font-extrabold text-ink">
                  {fmtNum(recommendations)}
                </b>
              </span>
            </div>
            {!u.profileModerated && <FollowSection kind="user" id={u.id} />}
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
          {teams.status === "ready" && teams.data.length > 0 && (
            <div
              className="flex flex-wrap gap-1.5"
              aria-label="소속 팀"
              data-component="profile-teams"
            >
              {teams.data.map((t) => (
                <RouteLink
                  key={t.id}
                  to="team"
                  params={{ id: t.id }}
                  title={t.name}
                  aria-label={`${t.name} 팀`}
                >
                  <TeamAvatar team={t} size={36} />
                </RouteLink>
              ))}
            </div>
          )}
          <div className="flex gap-2">
            {!u.profileModerated && (
              <ShareButton
                target={{
                  type: "profile",
                  id: u.id,
                  path: pathFor("profile", { id: u.id }),
                  title: u.nick,
                }}
              />
            )}
            {!u.profileModerated && (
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
        <section className="mt-8">
          <SectionHead
            title="등록한 서비스"
            sub={scoped.status === "ready" ? `${scoped.total}개` : undefined}
          />
          <div className="mb-5">
            <SegmentedControl
              label="서비스 구분"
              value={scope}
              onChange={setScope}
              options={[
                ["all", "전체"],
                ["personal", "개인"],
                ["team", "팀"],
              ]}
            />
          </div>
          {scoped.status === "loading" ? (
            <p className="text-muted" aria-busy="true">
              불러오는 중…
            </p>
          ) : scoped.status === "error" ? (
            <div role="alert" className="py-8 text-center">
              <p className="mb-3 text-text-2">서비스를 불러오지 못했어요.</p>
              <Button variant="ghost" onClick={scoped.retry}>
                다시 시도
              </Button>
            </div>
          ) : scoped.items.length ? (
            <>
              {isMe && scope === "personal" ? (
                <MyServiceList key={u.id} kind="profile" items={scoped.items} />
              ) : (
                <ServiceList items={scoped.items} />
              )}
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
              title="공개된 서비스가 없어요"
              desc="공개된 서비스가 생기면 이곳에 보여요."
              icon="grid"
            />
          )}
        </section>
        {collections.status === "ready" && collections.items.length > 0 && (
          <section className="mt-8" aria-label="컬렉션">
            <SectionHead title="컬렉션" sub={`${collections.total}개`} />
            <ul className="m-0 grid list-none grid-cols-3 gap-4 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
              {collections.items.map((c) => (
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
                  {collections.more === "loading" ? "불러오는 중…" : "더 보기"}
                </Button>
              </div>
            )}
          </section>
        )}
      </div>
      <Footer />
    </>
  );
}
