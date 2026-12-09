"use client";

import { useEffect, useRef, useState } from "react";
import { realAuth } from "@/api/auth/config";
import type { CategoryId, Service } from "@/api/types";
import { Footer } from "@/components/layout/Footer";
import { Restricted } from "@/components/layout/Restricted";
import { SectionHead } from "@/components/layout/SectionHead";
import { GradeBadge } from "@/components/review/GradeBadge";
import { CommentSection } from "@/components/comment/CommentSection";
import { ReviewSection } from "@/components/review/ReviewSection";
import { Gallery } from "@/components/service/Gallery";
import { ServiceList } from "@/components/service/ServiceList";
import { StatusBadge } from "@/components/service/StatusBadge";
import { ReportButton } from "@/components/modals/ReportButton";
import { ServiceNewsToggle } from "@/components/service/ServiceNewsToggle";
import { RedeployRequest } from "@/components/redeploy/RedeployRequest";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { Tabs } from "@/components/ui/Tabs";
import { boxClass } from "@/components/ui/box";
import { helpClass } from "@/components/ui/field";
import { fmtNum } from "@/domain/format";
import { CAT } from "@/domain/options";
import { cx } from "@/lib/cx";
import { useSimilarServices } from "@/lib/useDiscovery";
import { ServiceCollections } from "./ServiceCollections";
import { ServiceReflections } from "./ServiceReflections";
import { MakerCardBody } from "@/components/service/MakerLink";
import { stickyAsideClass } from "../../../_components/formStyles";
import { FloatAside } from "../../_components/FloatAside";
import { isMaker } from "@/domain/maker";
import { useBackRestoredState } from "@/lib/useBackRestoredState";
import { useWt } from "@/providers/context";
import { NextRandom } from "./NextRandom";
import { ServiceOverview } from "./ServiceOverview";
import { ServiceVersions } from "./ServiceVersions";
import { ServiceIntroduction } from "./ServiceIntroduction";

type Tab = "reviews" | "comments" | "reflections";

const banner = "mb-6 flex items-center gap-2.5 rounded-md px-4 py-3 text-14";
const statCell =
  "flex flex-col items-center gap-1 border-border bg-shell px-2 py-4 text-center";
const statValue =
  "text-18 font-extrabold tabular-nums @max-[560px]/app:text-16";
const statKey = "text-12";

/** 서비스 상세. 없는 서비스·비공개 서비스는 안내 화면을 본문으로 보여 준다(HTTP 200) */
export function ServiceDetailScreen({
  id,
  tab: tabParam,
  random,
  initialService,
}: {
  id: string;
  tab?: Tab;
  /** 서버가 로그인 없이 받은 공개 서비스. 앱 상태에 아직 없을 때(목록 밖 서비스 등)만 쓴다 */
  initialService?: Service;
  /** 랜덤 발견으로 들어온 경우의 조건 */
  random?: { cat?: CategoryId; mobileOnly: boolean };
}) {
  const wt = useWt();
  const s = wt.svc(id) ?? initialService;
  const [tab, setTab] = useBackRestoredState<Tab>(
    "detail-tab",
    tabParam ?? "reviews",
    ["reviews", "comments", "reflections"],
  );
  // 탭이 오른쪽으로 가면 본문도 오른쪽에서, 왼쪽으로 가면 왼쪽에서 들어온다
  const [slide, setSlide] = useState<"r" | "l">("r");
  const changeTab = (next: Tab) => {
    const order: Tab[] = ["reviews", "comments", "reflections"];
    setSlide(order.indexOf(next) >= order.indexOf(tab) ? "r" : "l");
    setTab(next);
  };
  const similar = useSimilarServices(s);
  const counted = useRef<string>(undefined);
  useEffect(() => {
    if (realAuth && !wt.sessionReady) return;
    // 랜덤 발견으로 들어온 방문은 조회로 세지 않는다
    if (!random && s && s.pub === "public" && counted.current !== s.id) {
      counted.current = s.id;
      wt.countView(s);
    }
    // 서비스가 바뀔 때 한 번만 조회수를 센다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [s?.id, wt.sessionReady, wt.me?.id]);
  if (!s)
    return (
      <Restricted
        variant="notFound"
        title="서비스를 찾을 수 없어요"
        desc="삭제되었거나 주소가 잘못되었어요."
      />
    );
  const isOwner = isMaker(s, wt.me?.id, wt.myTeamIds);
  if (s.pub !== "public" && !isOwner) return <Restricted />;
  if (s.pub !== "public" && isOwner)
    return (
      <Restricted
        title="비공개 상태의 서비스예요"
        desc="비공개 서비스의 상태와 사유는 내 서비스 관리에서 확인할 수 있어요."
      />
    );
  const firstCategory = s.cats[0];
  const agg = wt.agg(s);
  const commentCount = wt.comments.filter(
    (c) => c.sid === s.id && !c.deleted,
  ).length;
  const down = s.use === "stop";
  /** [값, 이름, 아이콘] 조회수·이용하기 클릭 · 평가 요약 · 추천·저장 순서 */
  const stats = {
    views: [fmtNum(s.views), "조회 수", "eye", undefined],
    clicks: [fmtNum(s.clicks), "이용하기 클릭 수", "click", undefined],
    recommendations: [fmtNum(agg.up), "좋아요", "heart", "text-like"],
    saves: [fmtNum(s.saves), "저장", "bookmark", "text-save"],
  } as const;
  const cells = [
    stats.views,
    stats.clicks,
    "review",
    stats.recommendations,
    stats.saves,
  ] as const;
  return (
    <>
      <div className="page-wrap">
        <nav
          className="flex flex-wrap items-center gap-1.5 py-6 text-13 text-muted @max-[560px]/app:py-4"
          aria-label="현재 위치"
        >
          <RouteLink to="home" className="hover:text-ink">
            홈
          </RouteLink>
          <Icon name="chevRight" size={13} />
          {firstCategory && (
            <>
              <RouteLink
                to="latest"
                params={{ cat: firstCategory }}
                className="hover:text-ink"
              >
                {CAT[firstCategory].label}
              </RouteLink>
              <Icon name="chevRight" size={13} />
            </>
          )}
          <span className="font-semibold text-ink">{s.name}</span>
        </nav>
        {random && (
          <NextRandom
            currentId={s.id}
            cat={random.cat}
            mobileOnly={random.mobileOnly}
          />
        )}
        {down && (
          <div
            className={`${banner} border border-border bg-light text-ink`}
            role="status"
            data-component="unavailable-banner"
          >
            <StatusBadge kind="stop" />
            <span>
              <b>지금은 이용할 수 없어요.</b> {s.stopReason}
            </span>
            <span className="ml-auto">
              <RedeployRequest sid={s.id} maker={isOwner} />
            </span>
          </div>
        )}
        {isOwner && (
          <div
            className={`${banner} bg-navy-50 text-navy`}
            data-component="owner-banner"
          >
            <Icon name="info" size={16} />
            {s.team
              ? "내가 속한 팀의 서비스예요. 팀 구성원은 역할과 상관없이 이 서비스에 평가와 저장을 할 수 없고,"
              : "내가 제작자인 서비스예요. 본인 서비스에는 평가와 저장을 할 수 없고,"}{" "}
            리뷰는 “제작자” 표시로 남겨지며 평가 집계에서 빠져요.
            <RouteLink
              to="edit"
              params={{ id: s.id }}
              className="ml-auto font-bold text-navy underline underline-offset-[3px]"
            >
              수정하기
            </RouteLink>
          </div>
        )}
        <ServiceOverview s={s} isOwner={isOwner} />
        <Gallery s={s} />
        <div
          className="mt-6 grid grid-cols-5 border-y border-border @max-[860px]/app:grid-cols-6"
          data-nosnippet=""
          data-component="detail-stats"
        >
          {cells.map((c, i) => (
            <div
              key={typeof c === "string" ? c : c[1]}
              className={cx(
                statCell,
                i > 0 && "border-l",
                // 좁은 화면: 윗줄 3칸(2씩), 아랫줄 2칸(3씩)으로 빈 칸 없이 채운다
                i < 3
                  ? "@max-[860px]/app:col-span-2"
                  : "@max-[860px]/app:col-span-3",
                i === 3 && "@max-[860px]/app:border-l-0",
                i >= 3 && "@max-[860px]/app:border-t",
              )}
            >
              {typeof c === "string" ? (
                <GradeBadge
                  grade={agg.grade}
                  size="lg"
                  className="my-1 h-auto! py-1.5 text-[22px]! font-extrabold! @max-[560px]/app:text-[18px]!"
                />
              ) : (
                <>
                  <span className={statValue}>{c[0]}</span>
                  <span
                    className={cx(
                      statKey,
                      "inline-flex items-center gap-1",
                      c[3] ?? "text-muted",
                    )}
                  >
                    <Icon name={c[2]} size={13} />
                    {c[1]}
                  </span>
                </>
              )}
            </div>
          ))}
        </div>
        <div className="mt-6 grid grid-cols-[minmax(0,1fr)_var(--spacing-detail-cta)] items-start gap-12 @max-[860px]/app:grid-cols-1 @max-[860px]/app:gap-6">
          <div className="min-w-0">
            <ServiceIntroduction
              key={s.id}
              description={s.desc}
              tags={s.tags}
            />
            <Tabs
              value={tab}
              onChange={changeTab}
              items={[
                ["reviews", "리뷰", realAuth ? undefined : agg.total],
                ["comments", "댓글", realAuth ? undefined : commentCount],
                ["reflections", "제작 일지"],
              ]}
            />
            <div
              key={tab}
              // 비어 있을 때도 리뷰 탭(약 360px) 기준 높이를 둬 탭을 오가도 아래 버전 기록이 흔들리지 않게 한다
              className={`min-h-[360px] ${slide === "r" ? "animate-slide-in-r" : "animate-slide-in-l"}`}
            >
              {tab === "reviews" ? (
                <ReviewSection s={s} />
              ) : tab === "comments" ? (
                <CommentSection s={s} />
              ) : (
                <ServiceReflections s={s} />
              )}
            </div>
            <ServiceVersions s={s} />
            <ServiceCollections serviceId={s.id} />
          </div>
          <aside className="self-stretch">
            <FloatAside className={stickyAsideClass}>
              <div
                className={`${boxClass} flex flex-col gap-3 p-6`}
                data-component="maker-card"
              >
                <div className={helpClass}>제작자</div>
                <MakerCardBody s={s} />
              </div>
              {!isOwner && <ServiceNewsToggle sid={s.id} />}
              {!isOwner && (
                <ReportButton
                  className="self-start"
                  target={{
                    targetType: "SERVICE",
                    targetId: s.id,
                    label: s.name,
                  }}
                >
                  이 서비스 신고
                </ReportButton>
              )}
            </FloatAside>
          </aside>
        </div>
        {similar.length > 0 && (
          <section className="mt-14 @max-[560px]/app:mt-10">
            <SectionHead
              title="비슷한 서비스"
              sub="공통 태그와 서비스 용도가 비슷한 서비스"
            />
            <ServiceList items={similar} />
          </section>
        )}
      </div>
      <Footer />
    </>
  );
}
