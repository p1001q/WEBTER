"use client";

import { Fragment } from "react";
import type { Service } from "@/api/types";
import { Footer } from "@/components/layout/Footer";
import { MainNav } from "@/components/layout/MainNav";
import { SectionHead } from "@/components/layout/SectionHead";
import { NoServices } from "@/components/service/NoServices";
import { ServiceList } from "@/components/service/ServiceList";
import { Icon } from "@/components/ui/Icon";
import { HomeCollections } from "./HomeCollections";
import { RouteLink } from "@/components/ui/RouteLink";
import { CAT } from "@/domain/options";
import { DISPLAY, POLICY } from "@/domain/policy";
import { scoreOf } from "@/domain/score";
import type { RouteName } from "@/lib/routes";
import { useWt } from "@/providers/context";

interface Section {
  title: string;
  sub: string;
  to: RouteName;
  items: Service[];
  rank?: boolean;
}

/** 홈: 소개, 트렌딩, 관심 카테고리 안내, 인기·최신 미리보기 */
export function HomeScreen() {
  const wt = useWt();
  const live = wt.publicServices.filter((s) => s.use === "live");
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
      sub: `최근 ${POLICY.trendingDays}일 동안 반응이 빠르게 늘고 있어요`,
      to: "trending",
      items: prio(
        [...live].sort((a, b) => scoreOf(b, "d3") - scoreOf(a, "d3")),
      ).slice(0, n),
      rank: true,
    },
    popular: {
      title: "이번 달 인기 서비스",
      sub: "이번 달 가장 많은 반응을 받았어요",
      to: "popular",
      items: prio(
        [...live].sort((a, b) => scoreOf(b, "m") - scoreOf(a, "m")),
      ).slice(0, n),
      rank: true,
    },
    latest: {
      title: "새로 등록된 서비스",
      sub: "방금 올라온 서비스",
      to: "latest",
      items: [...live]
        .sort((a, b) => b.created.localeCompare(a.created))
        .slice(0, n),
    },
  };
  return (
    <>
      <MainNav />
      <div className="page-wrap">
        <section className="pt-8 pb-0 text-left">
          <h1 className="m-0 text-[32px] leading-[1.2] font-extrabold tracking-[-0.035em] text-balance @max-[560px]/app:text-[25px]">
            오늘은 어떤 웹을 만나볼까요?
          </h1>
          <p className="mt-2 text-16 text-pretty text-muted @max-[560px]/app:text-15">
            찾던 웹도, 몰랐던 웹도 이곳에서! 설치 없이 버튼 하나로 만나봐요
          </p>
          <RouteLink
            to="random"
            className="mt-4 inline-flex h-ctl-sm items-center gap-1.5 rounded-pill border border-border bg-card px-3.5 text-13 font-semibold text-ink hover:border-border-strong"
          >
            <Icon name="spark" size={14} />
            랜덤 발견
          </RouteLink>
        </section>
        {live.length === 0 ? (
          <section className="mt-10">
            <NoServices />
          </section>
        ) : (
          DISPLAY.homeSections.map((k) => {
            const sec = sections[k];
            return (
              <Fragment key={k}>
                <section className="mt-8">
                  <SectionHead
                    title={sec.title}
                    sub={sec.sub}
                    onMore={() => wt.go(sec.to)}
                  />
                  <ServiceList
                    cols={3}
                    items={sec.items}
                    rankStart={sec.rank ? 1 : undefined}
                  />
                </section>
                {k === "trending" && interests.length > 0 && (
                  <div className="mt-5 flex flex-wrap items-center gap-2 text-13 text-text-3">
                    <Icon name="spark" size={14} />
                    관심 카테고리:{" "}
                    <b className="font-bold text-ink">
                      {interests.map((c) => CAT[c].label).join(", ")}
                    </b>{" "}
                    — 트렌딩·인기에서 먼저 보여 드려요
                    <RouteLink
                      to="mypage"
                      params={{ tab: "settings" }}
                      className="font-bold text-navy underline underline-offset-[3px]"
                    >
                      변경
                    </RouteLink>
                  </div>
                )}
              </Fragment>
            );
          })
        )}
        <HomeCollections />
      </div>
      <Footer />
    </>
  );
}
