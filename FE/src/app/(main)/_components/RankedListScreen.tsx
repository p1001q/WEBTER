"use client";

import { useState, type ReactNode } from "react";
import { realAuth } from "@/api/auth/config";
import { shownCount } from "@/api/real/serviceSearchApi";
import type { CategoryId, Service } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { Footer } from "@/components/layout/Footer";
import { NoServices } from "@/components/service/NoServices";
import { ServiceList } from "@/components/service/ServiceList";
import { ServiceListSkeleton } from "@/components/service/ServiceListSkeleton";
import { EmptyState } from "@/components/ui/EmptyState";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { FILTER_DEFAULT, applyFilter } from "@/domain/filter";
import { Icon } from "@/components/ui/Icon";
import { POLICY } from "@/domain/policy";
import { scoreOf } from "@/domain/score";
import { cx } from "@/lib/cx";
import { inListTransition } from "@/lib/listTransition";
import { useWt } from "@/providers/context";
import { ListHead } from "./ListHead";
import { ListToolbar } from "./ListToolbar";
import { TagFilter, TagFilterLoading } from "./TagFilter";
import { useListState } from "./useListState";
import { useServerSearch } from "../search/_components/useServerSearch";

type Period = "d" | "w" | "m" | "all";
type Kind = "trending" | "popular" | "latest";

/** 화면마다 고정된 제목·설명. 로딩 중에도 자리 표시 없이 그대로 보여 준다 */
const COPY: Record<
  Kind,
  { title: string; desc: string; reversedDesc: string }
> = {
  trending: {
    title: "급상승",
    desc: `최근 ${POLICY.trendingDays}일 동안 반응(이용하기·좋아요·저장)이 많이 늘어난 순서예요.`,
    reversedDesc: `최근 ${POLICY.trendingDays}일 동안 반응(이용하기·좋아요·저장)이 많이 늘어나지 않은 순서예요.`,
  },
  popular: {
    title: "인기",
    desc: "선택한 기간 동안 받은 반응(이용하기·좋아요·저장)이 많은 순서예요.",
    reversedDesc:
      "선택한 기간 동안 받은 반응(이용하기·좋아요·저장)이 적은 순서예요.",
  },
  latest: {
    title: "최신",
    desc: "최근에 등록된 순서예요.",
    reversedDesc: "과거에 등록된 순서예요.",
  },
};

/** 제목 앞에 정렬 방향 화살표가 붙은 제목. 누르면 순서가 뒤집히고 화살표가 위·아래로 바뀐다 */
function FlipTitle({
  title,
  reversed,
  onToggle,
}: {
  title: string;
  reversed: boolean;
  onToggle?: () => void;
}) {
  return (
    <button
      type="button"
      className="inline-flex items-center gap-2 border-0 bg-transparent p-0 text-inherit [font:inherit] [letter-spacing:inherit] hover:opacity-80 disabled:cursor-default disabled:hover:opacity-100"
      aria-label={`${title} 정렬 방향 바꾸기`}
      aria-pressed={reversed}
      disabled={!onToggle}
      onClick={onToggle}
    >
      <Icon
        name="chevDown"
        size={22}
        stroke={2.4}
        className={cx(
          "transition-transform duration-300",
          !reversed && "rotate-180",
        )}
      />
      {title}
    </button>
  );
}

function PeriodControl({
  value,
  onChange,
}: {
  value: Period;
  onChange: (p: Period) => void;
}) {
  return (
    // 제목 줄의 기준선 정렬에 끼지 않게 가운데에 둬서, 기간 토글이 있는 인기 탭도 다른 탭과 헤더 높이가 같다
    <div className="ml-auto flex items-center gap-2 self-center">
      <SegmentedControl
        className="@max-[560px]/app:[&_button]:min-h-11"
        label="인기 기간"
        value={value}
        onChange={onChange}
        options={[
          ["d", "일간"],
          ["w", "주간"],
          ["m", "월간"],
          ["all", "전체"],
        ]}
      />
    </div>
  );
}

/**
 * 화면을 옮기는 동안(loading) 보여 주는 목록 화면. 제목·설명·기간·필터·보기 버튼은 실제로 그리고
 * 서비스 목록 자리만 스켈레톤으로 둔다.
 */
export function RankedListLoading({ kind }: { kind: Kind }) {
  const st = useListState(null);
  return (
    <>
      {/* 제목과 필터 줄만 밝은 아이보리 면에 둔다(인기 태그와 목록은 본문색) */}
      <div className="bg-shell">
        <div className="page-wrap">
          <ListHead
            title={<FlipTitle title={COPY[kind].title} reversed={false} />}
            desc={COPY[kind].desc}
            titleAction={
              kind === "popular" ? (
                <PeriodControl
                  value={POLICY.popularDefault}
                  onChange={() => {}}
                />
              ) : undefined
            }
          />
          <ListToolbar
            st={st}
            count={0}
            showCount={false}
            sidebarCategories
            flush
          />
        </div>
      </div>
      <div className="page-wrap pt-6">
        <TagFilterLoading />
        <div role="status" aria-label="서비스 목록을 불러오는 중">
          <ServiceListSkeleton view={st.view} />
        </div>
      </div>
    </>
  );
}

/** 급상승·인기·최신이 같이 쓰는 목록 화면. `cat`·`period` 는 주소의 쿼리에서 받는다 */
export function RankedListScreen({
  kind,
  cat,
  period: periodParam,
}: {
  kind: Kind;
  cat?: string;
  period?: Period;
}) {
  const wt = useWt();
  const st = useListState(cat ?? null);
  const [chosen, setChosen] = useState<Period>(
    periodParam ?? POLICY.popularDefault,
  );
  // 정렬 방향: 기본은 내림차순(많은·최근 순), 제목을 누르면 반대로 뒤집는다
  const [reversed, setReversed] = useState(false);
  const { title, desc: baseDesc, reversedDesc } = COPY[kind];
  const desc = reversed ? reversedDesc : baseDesc;
  // 관심 카테고리는 우선 정렬에만 사용한다. 탐색 용도 선택은 항상 전체 또는 한 개다.
  const interests = wt.me?.interests ?? [];
  const preferInterests =
    kind !== "latest" && st.f.cats.length === 0 && interests.length > 0;
  // 실제 서버 연결에서는 조건·정렬·방향·관심 카테고리 우선을 서버가 처리하고 「더 보기」로 이어서 받는다.
  // 일부만 받은 목록을 화면에서 정렬하면 전체 순위가 아니므로 화면은 서버가 준 순서를 그대로 쓴다.
  const server = useServerSearch(
    {
      q: "",
      filter: st.f,
      mobileOnly: wt.isMobile && st.mobileOnly,
      sort: kind === "trending" ? "trend" : kind === "popular" ? "pop" : "new",
      period: kind === "popular" ? chosen : undefined,
      reverse: reversed,
      prefer: preferInterests ? interests : undefined,
    },
    realAuth,
  );
  let items: Service[],
    right: ReactNode = null,
    ranked = true;
  if (realAuth) {
    items = server.results?.direct ?? [];
    if (kind === "popular")
      right = (
        <PeriodControl
          value={chosen}
          onChange={(p) => inListTransition(() => setChosen(p))}
        />
      );
    if (kind === "latest") ranked = false;
  } else {
    const list = applyFilter(
      wt.publicServices,
      st.f,
      wt.isMobile && st.mobileOnly,
    );
    if (kind === "trending") {
      items = [...list].sort((a, b) => scoreOf(b, "d3") - scoreOf(a, "d3"));
    } else if (kind === "popular") {
      items = [...list].sort((a, b) => scoreOf(b, chosen) - scoreOf(a, chosen));
      right = (
        <PeriodControl
          value={chosen}
          onChange={(p) => inListTransition(() => setChosen(p))}
        />
      );
    } else {
      items = [...list].sort((a, b) => b.created.localeCompare(a.created));
      ranked = false;
    }
    if (preferInterests) {
      items.sort(
        (a, b) =>
          Number(b.cats.some((c) => interests.includes(c))) -
          Number(a.cats.some((c) => interests.includes(c))),
      );
    }
    if (reversed) items.reverse();
  }
  if (reversed) ranked = false;
  const serverTotal = server.results ? shownCount(server.results) : null;
  return (
    <>
      {/* 제목과 필터 줄만 밝은 아이보리 면에 둔다(인기 태그와 목록은 본문색) */}
      <div className="bg-shell">
        <div className="page-wrap">
          <ListHead
            title={
              <FlipTitle
                title={title}
                reversed={reversed}
                onToggle={() => inListTransition(() => setReversed((v) => !v))}
              />
            }
            desc={desc}
            titleAction={right ?? undefined}
          />
          <ListToolbar
            st={st}
            count={realAuth ? (serverTotal ?? items.length) : items.length}
            showCount={!realAuth || server.status === "ready"}
            sidebarCategories
            flush
          />
        </div>
      </div>
      <div className="page-wrap pt-6">
        <TagFilter
          cats={st.f.cats as CategoryId[]}
          selected={st.f.tag}
          onSelect={(tag) => st.setF((prev) => ({ ...prev, tag }))}
        />
        {realAuth && server.status === "loading" ? (
          <div role="status" aria-label="서비스 목록을 불러오는 중">
            <ServiceListSkeleton view={st.view} />
          </div>
        ) : realAuth && server.status === "failed" ? (
          <EmptyState
            title="서비스 목록을 불러오지 못했어요"
            desc="잠시 뒤 다시 시도해 주세요."
            action="다시 시도"
            onAction={server.retry}
            icon="filter"
          />
        ) : items.length ? (
          <>
            <ServiceList
              items={items}
              view={st.view}
              rankStart={ranked ? 1 : undefined}
              heading="h2"
            />
            {realAuth && server.hasMore && (
              <div className="flex justify-center py-6">
                <Button
                  variant="ghost"
                  disabled={server.more === "loading"}
                  onClick={server.loadMore}
                >
                  {server.more === "loading"
                    ? "불러오는 중…"
                    : server.more === "failed"
                      ? "다시 시도"
                      : "서비스 더 보기"}
                </Button>
              </div>
            )}
          </>
        ) : !realAuth && wt.publicServices.length === 0 ? (
          <NoServices />
        ) : (
          <EmptyState
            title="조건에 맞는 서비스가 없어요"
            desc="필터를 줄이거나 초기화해 보세요."
            action="필터 초기화"
            onAction={() => st.setF({ ...FILTER_DEFAULT })}
            icon="filter"
          />
        )}
      </div>
      <Footer />
    </>
  );
}
