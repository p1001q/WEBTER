"use client";

import { Fragment } from "react";
import type { Service } from "@/api/types";
import { Footer } from "@/components/layout/Footer";
import { NubiHost } from "@/components/nubi/NubiHost";
import { SectionHead } from "@/components/layout/SectionHead";
import { NoServices } from "@/components/service/NoServices";
import type { IconName } from "@/components/ui/Icon";
import { EmptyState } from "@/components/ui/EmptyState";
import { ServiceList } from "@/components/service/ServiceList";
import { HomeCollections } from "./HomeCollections";
import { HomeHero } from "./HomeHero";
import { DISPLAY, POLICY } from "@/domain/policy";
import { scoreOf } from "@/domain/score";
import type { RouteName } from "@/lib/routes";
import { ServiceListSkeleton } from "@/components/service/ServiceListSkeleton";
import { useHomeRankings } from "@/lib/useHomeRankings";
import { useWt } from "@/providers/context";

interface Section {
  title: string;
  icon: IconName;
  iconClass: string;
  sub: string;
  to: RouteName;
  items: Service[];
  rank?: boolean;
}

/** 홈: 소개, 급상승, 관심 카테고리 안내, 인기·최신 미리보기 */
export function HomeScreen() {
  const wt = useWt();
  // 사이드바에서 고른 용도(공유 필터)로 홈의 카드 탐색과 아래 목록을 모두 거른다
  const cats = wt.listFilter.cats;
  // 실제 서버 연결에서는 홈의 목록을 서버가 정렬한 상위 서비스로 채우고, 목업은 화면의 서비스 목록으로 계산한다
  const server = useHomeRankings(cats);
  const allLive = wt.publicServices.filter((s) => s.use === "live");
  const live = server
    ? (server.data?.latest ?? [])
    : allLive.filter(
        (s) => !cats.length || s.cats.some((c) => cats.includes(c)),
      );
  const interests = wt.me?.interests ?? [];
  const prio = (list: Service[]) =>
    interests.length
      ? [...list].sort(
          (a, b) =>
            (b.cats.some((c) => interests.includes(c)) ? 1 : 0) -
            (a.cats.some((c) => interests.includes(c)) ? 1 : 0),
        )
      : list;
  const n = DISPLAY.homeCount;
  const sections: Record<(typeof DISPLAY.homeSections)[number], Section> = {
    trending: {
      title: "지금 뜨는 서비스",
      icon: "chevronsUp",
      iconClass: "text-[#e5283a]",
      sub: `최근 ${POLICY.trendingDays}일 동안 반응이 빠르게 늘고 있어요`,
      to: "trending",
      items: server
        ? (server.data?.trending ?? []).slice(0, n)
        : prio(
            [...live].sort((a, b) => scoreOf(b, "d3") - scoreOf(a, "d3")),
          ).slice(0, n),
      rank: true,
    },
    popular: {
      title: "이번 달 인기 서비스",
      icon: "trophy",
      iconClass: "text-[#e0a000]",
      sub: "이번 달 가장 많은 반응을 받았어요",
      to: "popular",
      items: server
        ? (server.data?.popular ?? []).slice(0, n)
        : prio(
            [...live].sort((a, b) => scoreOf(b, "m") - scoreOf(a, "m")),
          ).slice(0, n),
      rank: true,
    },
    latest: {
      title: "새로 등록된 서비스",
      icon: "spark",
      iconClass: "text-[#2fa3e6]",
      sub: "방금 올라온 서비스",
      to: "latest",
      items: server
        ? live.slice(0, n)
        : [...live]
            .sort((a, b) => b.created.localeCompare(a.created))
            .slice(0, n),
    },
  };
  return (
    <>
      <div className="page-wrap">
        <section className="pt-10 pb-0 text-left">
          <h1 className="m-0 text-[36px] leading-[1.2] font-extrabold text-navy tracking-[-0.035em] text-balance @max-[560px]/app:text-[27px]">
            오늘은 어떤 <span className="text-gold">웹</span>을 만나볼까요?
          </h1>
          <p className="mt-2.5 text-[18px] text-pretty text-muted @max-[560px]/app:text-16">
            찾던 웹도, 몰랐던 웹도 이곳에서! 설치 없이 버튼 하나로 만나봐요
          </p>
        </section>
        {live.length > 0 && <HomeHero seeds={server?.data} />}
        {server?.status === "loading" && (
          // 카드 탐색 영역이 데이터가 온 뒤에 나타나며 아래 목록을 밀어내지 않도록 같은 높이를 미리 비워 둔다
          <div
            aria-hidden="true"
            className="h-[680px] @max-[560px]/app:h-[600px]"
          />
        )}
        {server?.status === "loading" ? (
          <section
            className="mt-10"
            role="status"
            aria-label="서비스 목록을 불러오는 중"
          >
            <ServiceListSkeleton view="card" />
          </section>
        ) : server?.status === "failed" ? (
          <section className="mt-10">
            <EmptyState
              title="서비스 목록을 불러오지 못했어요"
              desc="잠시 뒤 다시 불러와 주세요."
            />
          </section>
        ) : (
            server
              ? cats.length > 0 && live.length === 0
              : allLive.length > 0 && live.length === 0
          ) ? (
          <section className="mt-10">
            <EmptyState
              title="이 용도의 서비스가 아직 없어요"
              desc="다른 용도를 고르거나 전체를 눌러 보세요."
              action="전체 보기"
              onAction={() =>
                wt.setListFilter((prev) => ({ ...prev, cats: [] }))
              }
            />
          </section>
        ) : live.length === 0 ? (
          <section className="mt-10">
            <NoServices />
          </section>
        ) : (
          DISPLAY.homeSections.map((k) => {
            const sec = sections[k];
            return (
              <Fragment key={k}>
                <section className="mt-12">
                  <SectionHead
                    title={sec.title}
                    icon={sec.icon}
                    iconClass={sec.iconClass}
                    sub={sec.sub}
                    onMore={() => wt.go(sec.to)}
                  />
                  <ServiceList
                    cols={3}
                    items={sec.items}
                    rankStart={sec.rank ? 1 : undefined}
                  />
                </section>
              </Fragment>
            );
          })
        )}
        <HomeCollections />
      </div>
      <Footer />
      <NubiHost />
    </>
  );
}
