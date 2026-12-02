"use client";

import { useEffect } from "react";
import { Footer } from "@/components/layout/Footer";
import { Restricted } from "@/components/layout/Restricted";
import { SectionHead } from "@/components/layout/SectionHead";
import { ServiceList } from "@/components/service/ServiceList";
import { Avatar } from "@/components/ui/Avatar";
import { CopyContactEmail } from "@/components/ui/CopyContactEmail";
import { CopyHandle } from "@/components/ui/CopyHandle";
import { EmptyState } from "@/components/ui/EmptyState";
import { ReportButton } from "@/components/modals/ReportButton";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { fmtNum } from "@/domain/format";
import { LINK_ICON, LINK_LABEL } from "@/domain/options";
import { linkCheck, normalizeLink, trimLink } from "@/domain/profileLinks";
import { useWt } from "@/providers/context";
import { MyServiceList } from "../../../mypage/_components/MyServiceList";

/** 제작자 프로필: 소개·연락 이메일·외부 링크·등록한 서비스 */
export function ProfileScreen({ id }: { id: string }) {
  const wt = useWt();
  const { loadProfile } = wt;
  // 실제 서버 연결에서는 서버가 가진 소개·외부 링크를 가져와 채운다(실패해도 이미 있는 정보로 보여 준다)
  useEffect(() => {
    loadProfile(id).catch(() => {});
  }, [id, loadProfile]);
  const u = Object.hasOwn(wt.users, id) ? wt.users[id] : undefined;
  if (!u)
    return (
      <Restricted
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
                  프로필 수정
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
          <div className="flex gap-2">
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
          <SectionHead title="등록한 서비스" sub={`${list.length}개`} />
          {list.length ? (
            isMe ? (
              <MyServiceList key={u.id} kind="profile" items={list} />
            ) : (
              <ServiceList items={list} />
            )
          ) : (
            <EmptyState
              title="공개된 서비스가 없어요"
              desc="공개된 서비스가 생기면 이곳에 보여요."
              icon="grid"
            />
          )}
        </section>
      </div>
      <Footer />
    </>
  );
}
