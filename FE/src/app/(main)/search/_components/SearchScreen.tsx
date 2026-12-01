"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { searchServices } from "@/api/real/serviceSearchApi";
import type { CategoryId } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { Footer } from "@/components/layout/Footer";
import { SectionHead } from "@/components/layout/SectionHead";
import { ServiceList } from "@/components/service/ServiceList";
import { ServiceListSkeleton } from "@/components/service/ServiceListSkeleton";
import { EmptyState } from "@/components/ui/EmptyState";
import { helpClass } from "@/components/ui/field";
import { Icon } from "@/components/ui/Icon";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Tabs } from "@/components/ui/Tabs";
import { applyFilter } from "@/domain/filter";
import {
  arrangeSearchResults,
  keywordSearch,
  mappedResultNote,
  type SearchOrder,
} from "@/domain/search";
import { CAT } from "@/domain/options";
import { scoreOf } from "@/domain/score";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { ListToolbar } from "../../_components/ListToolbar";
import { SearchExamples } from "../../_components/SearchExamples";
import { useListState, type ListState } from "../../_components/useListState";
import { MemberResults } from "./MemberResults";

type Sort = "rel" | "pop" | "new";

/** 검색 화면. 검색어(`q`)는 주소의 쿼리에서 받는다 */
export function SearchScreen({ q }: { q: string }) {
  const st = useListState(null, { shared: false });
  const [sort, setSort] = useState<Sort>("rel");
  return (
    <>
      <div className="page-wrap pt-6">
        {!q && (
          <div className="animate-unfold">
            <p className={`${helpClass} mb-2.5`}>
              서비스 이름이나 하고 싶은 일로 찾아보세요.
            </p>
            <SearchExamples align="start" />
          </div>
        )}
        {q && (
          // 검색어가 바뀌면 처음부터 다시 검색한다
          <SearchResults key={q} q={q} st={st} sort={sort} setSort={setSort} />
        )}
      </div>
      <Footer />
    </>
  );
}

function SearchResults({
  q,
  ...props
}: {
  q: string;
  st: ListState;
  sort: Sort;
  setSort: (s: Sort) => void;
}) {
  const [tab, setTab] = useState<"services" | "members">("services");
  return (
    <>
      <ListHead title={<>“{q}” 검색 결과</>} variant="result" />
      <div className="mb-5">
        <Tabs
          value={tab}
          onChange={setTab}
          items={[
            ["services", "서비스"],
            ["members", "회원"],
          ]}
        />
      </div>
      <div hidden={tab !== "services"}>
        <ServiceResults q={q} {...props} />
      </div>
      {tab === "members" && <MemberResults q={q} />}
    </>
  );
}

function ServiceResults({
  q,
  st,
  sort,
  setSort,
}: {
  q: string;
  st: ListState;
  sort: Sort;
  setSort: (s: Sort) => void;
}) {
  const wt = useWt();
  const [attempt, setAttempt] = useState(0);
  const [order, setOrder] = useState<SearchOrder | null>(null);
  const [mappedCats, setMappedCats] = useState<CategoryId[]>([]);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let alive = true;
    if (!realAuth) {
      // 목업: 화면의 서비스에서 이름·태그·소개를 찾는다(표현 연결은 서버 검색에만 있다)
      const t = setTimeout(() => {
        const hits = keywordSearch(wt.publicServices, q).sort(
          (a, b) => b.score - a.score,
        );
        if (!alive) return;
        setOrder({ ids: hits.map((h) => h.s.id), directCount: hits.length });
      }, 450);
      return () => {
        alive = false;
        clearTimeout(t);
      };
    }
    searchServices(q).then(
      (r) => {
        if (!alive) return;
        setOrder(r);
        setMappedCats(r.mappedCats);
      },
      () => {
        if (alive) setFailed(true);
      },
    );
    return () => {
      alive = false;
    };
    // 검색어마다 새로 만들어지는 화면이다. 다시 시도하면 attempt 가 바뀌어 한 번 더 찾는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [attempt]);
  const pool = applyFilter(
    wt.publicServices,
    st.f,
    wt.isMobile && st.mobileOnly,
  );
  const { direct, mapped } = order
    ? arrangeSearchResults(
        order,
        pool,
        sort === "rel"
          ? undefined
          : sort === "pop"
            ? (a, b) => scoreOf(b, "all") - scoreOf(a, "all")
            : (a, b) => b.created.localeCompare(a.created),
      )
    : { direct: [], mapped: [] };
  const count = direct.length + mapped.length;
  const popular = [...wt.publicServices]
    .filter((s) => s.use === "live")
    .sort((a, b) => scoreOf(b, "m") - scoreOf(a, "m"))
    .slice(0, 4);

  if (failed)
    return (
      <div className="py-10 text-center" role="alert">
        <p className="mb-4 text-text-2">
          서비스 검색 결과를 불러오지 못했어요.
        </p>
        <Button
          variant="ghost"
          onClick={() => {
            setFailed(false);
            setAttempt((n) => n + 1);
          }}
        >
          다시 시도
        </Button>
      </div>
    );
  if (!order)
    return (
      <div className="pt-7" aria-busy="true">
        <div className={`${helpClass} mb-4 flex items-center gap-1.5`}>
          <Icon name="search" size={14} />
          검색하고 있어요…
        </div>
        <ServiceListSkeleton view={st.view} />
      </div>
    );
  return (
    <>
      {count > 0 ? (
        <>
          <ListToolbar
            st={st}
            count={count}
            right={
              <SegmentedControl
                label="정렬"
                value={sort}
                onChange={setSort}
                options={[
                  ["rel", "관련도"],
                  ["pop", "인기"],
                  ["new", "최신"],
                ]}
              />
            }
          />
          {direct.length > 0 && (
            <ServiceList items={direct} view={st.view} heading="h2" />
          )}
          {mapped.length > 0 && (
            <>
              <p
                className={`${helpClass} flex items-center gap-1.5 ${direct.length > 0 ? "mt-8" : ""} mb-4`}
                data-component="mapped-note"
              >
                <Icon name="info" size={14} />
                {mappedResultNote(
                  q,
                  mappedCats.map((c) => CAT[c].label),
                )}
              </p>
              <ServiceList items={mapped} view={st.view} heading="h2" />
            </>
          )}
        </>
      ) : (
        <>
          <EmptyState
            title="검색 결과가 없어요"
            desc={
              popular.length
                ? "다른 단어로 검색하거나, 아래 인기 서비스를 둘러보세요."
                : "다른 단어로 검색해 보세요."
            }
            icon="search"
          />
          {popular.length > 0 && (
            <section className="mt-4">
              <SectionHead title="이번 달 인기 서비스" />
              <ServiceList items={popular} />
            </section>
          )}
        </>
      )}
    </>
  );
}
