"use client";

import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { useEffect, useMemo, useRef, useState } from "react";
import { realAuth } from "@/api/auth/config";
import type { CategoryId, Service } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { Chip } from "@/components/ui/Chip";
import { Footer } from "@/components/layout/Footer";
import { ServiceList } from "@/components/service/ServiceList";
import { ServiceListSkeleton } from "@/components/service/ServiceListSkeleton";
import { EmptyState } from "@/components/ui/EmptyState";
import { Nubi } from "@/components/ui/Nubi";
import { helpClass } from "@/components/ui/field";
import { Icon } from "@/components/ui/Icon";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Tabs } from "@/components/ui/Tabs";
import { applyFilter, FILTER_DEFAULT } from "@/domain/filter";
import { useRouter } from "next/navigation";
import {
  arrangeSearchResults,
  keywordSearch,
  mappedResultNote,
  type SearchOrder,
} from "@/domain/search";
import { CAT } from "@/domain/options";
import { scoreOf } from "@/domain/score";
import { useBackRestoredState } from "@/lib/useBackRestoredState";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { ListToolbar } from "../../_components/ListToolbar";
import { SearchExamples } from "../../_components/SearchExamples";
import { useListState, type ListState } from "../../_components/useListState";
import { CollectionResults } from "./CollectionResults";
import { MemberResults } from "./MemberResults";
import { OwnerServiceBundle } from "./OwnerServiceBundle";
import { TeamResults } from "./TeamResults";
import { useServerSearch } from "./useServerSearch";
import { shownCount } from "@/api/real/serviceSearchApi";

type Sort = "rel" | "pop" | "new";

/** 검색 화면. 검색어(`q`)와 정확히 일치하는 태그(`tag`)는 주소의 쿼리에서 받는다 */
export function SearchScreen({ q, tag }: { q: string; tag?: string | null }) {
  const st = useListState(null, {
    shared: false,
    base: { ...FILTER_DEFAULT, tag: tag ?? null },
  });
  const [sort, setSort] = useBackRestoredState<Sort>("search-sort", "rel", [
    "rel",
    "pop",
    "new",
  ]);
  return (
    <>
      <div className="page-wrap pt-6">
        {!q && !tag && (
          <div className="animate-unfold">
            <p className={`${helpClass} mb-2.5`}>
              서비스 이름이나 하고 싶은 일로 찾아보세요.
            </p>
            <SearchExamples align="start" />
          </div>
        )}
        {(q || tag) && (
          // 검색어가 바뀌면 처음부터 다시 검색한다
          <SearchResults
            key={q}
            q={q}
            tag={tag ?? null}
            st={st}
            sort={sort}
            setSort={setSort}
          />
        )}
      </div>
      <Footer />
    </>
  );
}

function SearchResults({
  q,
  tag,
  ...props
}: {
  q: string;
  tag: string | null;
  st: ListState;
  sort: Sort;
  setSort: (s: Sort) => void;
}) {
  const [tab, setTab] = useBackRestoredState<
    "services" | "members" | "teams" | "collections"
  >("search-tab", "services", ["services", "members", "teams", "collections"]);
  const router = useRouter();
  // 검색어 없이 태그만 고른 화면은 서비스만 보여 준다(회원·팀·컬렉션은 검색어가 필요하다)
  const tabs = !!q;
  return (
    <>
      <ListHead
        title={q ? <>“{q}” 검색 결과</> : <>#{tag} 태그의 서비스</>}
        variant="result"
      />
      {tag && (
        <div
          className="mb-4 flex flex-wrap items-center gap-1.5"
          role="group"
          aria-label="태그 필터"
        >
          <span className="mr-1 text-13 font-semibold text-muted">태그</span>
          <Chip
            size="sm"
            on
            aria-label={`#${tag} 태그 필터 해제`}
            onClick={() =>
              router.replace(
                q ? `/search?q=${encodeURIComponent(q)}` : "/search",
              )
            }
          >
            #{tag}
            <Icon name="close" size={12} />
          </Chip>
        </div>
      )}
      {tabs && (
        <div className="mb-5">
          <Tabs
            value={tab}
            onChange={setTab}
            items={[
              ["services", "서비스"],
              ["members", "회원"],
              ["teams", "팀"],
              ["collections", "컬렉션"],
            ]}
          />
        </div>
      )}
      <div hidden={tabs && tab !== "services"}>
        <ServiceResults q={q} {...props} />
      </div>
      {tab === "members" && <MemberResults q={q} />}
      {tab === "teams" && <TeamResults q={q} />}
      {tab === "collections" && <CollectionResults q={q} />}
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
  const empty =
    search.status === "ready" && r !== undefined && shownCount(r) === 0;
  // 검색어 하나당 결과가 없다는 사실을 한 번만 알린다(검색어·결과 원문은 보내지 않는다)
  const reported = useRef<string | null>(null);
  useEffect(() => {
    if (empty && reported.current !== q) {
      reported.current = q;
      trackAnalyticsEvent("search_no_results", { list_type: "search" });
    }
  }, [empty, q]);
  return (
    <>
      {q && <OwnerServiceBundle q={q} />}
      <ResultsFrame
        q={q}
        st={st}
        sort={sort}
        setSort={setSort}
        status={search.status}
        onRetry={search.retry}
        direct={r?.direct ?? []}
        mapped={r?.mapped ?? []}
        count={r ? shownCount(r) : null}
        mappedCats={r?.mappedCats ?? []}
        more={
          search.hasMore
            ? { state: search.more, onMore: search.loadMore }
            : undefined
        }
      />
    </>
  );
}

function MockResults({ q, st, sort, setSort }: ResultProps) {
  const wt = useWt();
  const [order, setOrder] = useState<SearchOrder | null>(null);
  useEffect(() => {
    // 목업: 화면의 서비스에서 이름·태그·소개를 찾는다(표현 연결은 서버 검색에만 있다)
    const t = setTimeout(() => {
      const hits = q
        ? keywordSearch(wt.publicServices, q).sort((a, b) => b.score - a.score)
        : wt.publicServices.map((s) => ({ s, score: 0 }));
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
      count={order ? direct.length + mapped.length : null}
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
  /** 툴바에 보일 결과 수. 아직 알 수 없으면 null */
  count: number | null;
  mappedCats: CategoryId[];
  more?: { state?: "loading" | "failed"; onMore: () => void };
}) {
  const empty = direct.length + mapped.length === 0;
  return (
    <>
      {/* 툴바는 검색 중에도 같은 자리에 두어 정렬·필터를 바꿀 때 포커스를 잃지 않게 한다 */}
      {(status !== "ready" || !empty || !!more) && (
        <ListToolbar
          st={st}
          count={count ?? 0}
          showCount={count !== null && status === "ready"}
          right={
            <SegmentedControl
              label="정렬"
              value={sort}
              onChange={(next) => {
                if (next !== sort)
                  trackAnalyticsEvent("sort_changed", { list_type: "search" });
                setSort(next);
              }}
              options={[
                ["rel", "관련도"],
                ["pop", "인기"],
                ["new", "최신"],
              ]}
            />
          }
        />
      )}
      {status === "failed" ? (
        <div className="py-10 text-center" role="alert">
          <Nubi variant="error" />
          <p className="mb-4 text-text-2">
            서비스 검색 결과를 불러오지 못했어요.
          </p>
          <Button variant="ghost" onClick={onRetry}>
            다시 시도
          </Button>
        </div>
      ) : status === "loading" ? (
        <div className="pt-1" aria-busy="true">
          <div className={`${helpClass} mb-4 flex items-center gap-1.5`}>
            <Icon name="search" size={14} />
            검색하고 있어요…
          </div>
          <ServiceListSkeleton view={st.view} />
        </div>
      ) : (
        <>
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
          {/* 받은 항목을 화면에서 모두 걸렀더라도 다음 페이지가 있으면 더 보기를 보여 준다 */}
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
          {empty && !more && (
            <EmptyState
              nubi
              title="검색 결과가 없어요"
              desc="다른 단어로 검색해 보세요."
              icon="search"
            />
          )}
        </>
      )}
    </>
  );
}
