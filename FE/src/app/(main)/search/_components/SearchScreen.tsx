"use client";

import { useEffect, useMemo, useState } from "react";
import { realAuth } from "@/api/auth/config";
import type { CategoryId, Service } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { Footer } from "@/components/layout/Footer";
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
import { useServerSearch } from "./useServerSearch";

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

type ResultProps = {
  q: string;
  st: ListState;
  sort: Sort;
  setSort: (s: Sort) => void;
};

/** 실제 서버에서는 서버 검색 결과를, 목업에서는 화면의 서비스를 찾는다 */
function ServiceResults(props: ResultProps) {
  return realAuth ? <ServerResults {...props} /> : <MockResults {...props} />;
}

function ServerResults({ q, st, sort, setSort }: ResultProps) {
  const wt = useWt();
  const mobileOnly = wt.isMobile && st.mobileOnly;
  const query = useMemo(
    () => ({ q, filter: st.f, mobileOnly, sort }),
    [q, st.f, mobileOnly, sort],
  );
  const search = useServerSearch(query);
  const r = search.results;
  const direct = r ? r.services.slice(0, r.directTotal) : [];
  const mapped = r ? r.services.slice(r.directTotal) : [];
  return (
    <ResultsFrame
      q={q}
      st={st}
      sort={sort}
      setSort={setSort}
      status={search.status}
      onRetry={search.retry}
      direct={direct}
      mapped={mapped}
      count={r?.total ?? 0}
      mappedCats={r?.mappedCats ?? []}
      more={
        search.hasMore
          ? { state: search.more, onMore: search.loadMore }
          : undefined
      }
    />
  );
}

function MockResults({ q, st, sort, setSort }: ResultProps) {
  const wt = useWt();
  const [order, setOrder] = useState<SearchOrder | null>(null);
  useEffect(() => {
    // 목업: 화면의 서비스에서 이름·태그·소개를 찾는다(표현 연결은 서버 검색에만 있다)
    const t = setTimeout(() => {
      const hits = keywordSearch(wt.publicServices, q).sort(
        (a, b) => b.score - a.score,
      );
      setOrder({ ids: hits.map((h) => h.s.id), directCount: hits.length });
    }, 450);
    return () => clearTimeout(t);
    // 검색어마다 새로 만들어지는 화면이다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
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
  return (
    <ResultsFrame
      q={q}
      st={st}
      sort={sort}
      setSort={setSort}
      status={order ? "ready" : "loading"}
      onRetry={() => {}}
      direct={direct}
      mapped={mapped}
      count={direct.length + mapped.length}
      mappedCats={[]}
    />
  );
}

function ResultsFrame({
  q,
  st,
  sort,
  setSort,
  status,
  onRetry,
  direct,
  mapped,
  count,
  mappedCats,
  more,
}: ResultProps & {
  status: "loading" | "failed" | "ready";
  onRetry: () => void;
  direct: Service[];
  mapped: Service[];
  count: number;
  mappedCats: CategoryId[];
  more?: { state?: "loading" | "failed"; onMore: () => void };
}) {
  if (status === "failed")
    return (
      <div className="py-10 text-center" role="alert">
        <p className="mb-4 text-text-2">
          서비스 검색 결과를 불러오지 못했어요.
        </p>
        <Button variant="ghost" onClick={onRetry}>
          다시 시도
        </Button>
      </div>
    );
  if (status === "loading")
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
      {direct.length + mapped.length > 0 ? (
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
          {more && (
            <div className="mt-8 text-center" data-component="search-more">
              {more.state === "failed" && (
                <p className="mb-3 text-text-2" role="alert">
                  결과를 더 불러오지 못했어요.
                </p>
              )}
              <Button
                variant="ghost"
                disabled={more.state === "loading"}
                onClick={more.onMore}
              >
                {more.state === "loading"
                  ? "불러오는 중…"
                  : more.state === "failed"
                    ? "다시 시도"
                    : "더 보기"}
              </Button>
            </div>
          )}
        </>
      ) : (
        <EmptyState
          title="검색 결과가 없어요"
          desc="다른 단어로 검색해 보세요."
          icon="search"
        />
      )}
    </>
  );
}
