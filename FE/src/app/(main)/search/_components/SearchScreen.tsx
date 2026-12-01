"use client";

import { useEffect, useState } from "react";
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
import { keywordSearch } from "@/domain/search";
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
  // 검색 로딩 스켈레톤 — 고정 지연이라 같은 조건에 같은 결과
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    const t = setTimeout(() => setLoading(false), 450);
    return () => clearTimeout(t);
  }, []);
  const pool = applyFilter(
    wt.publicServices,
    st.f,
    wt.isMobile && st.mobileOnly,
  );
  const hits = keywordSearch(pool, q);
  hits.sort((a, b) =>
    sort === "rel"
      ? b.score - a.score
      : sort === "pop"
        ? scoreOf(b.s, "all") - scoreOf(a.s, "all")
        : b.s.created.localeCompare(a.s.created),
  );
  const items = hits.map((h) => h.s);
  const popular = [...wt.publicServices]
    .filter((s) => s.use === "live")
    .sort((a, b) => scoreOf(b, "m") - scoreOf(a, "m"))
    .slice(0, 4);

  if (loading)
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
      {items.length > 0 ? (
        <>
          <ListToolbar
            st={st}
            count={items.length}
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
          <ServiceList items={items} view={st.view} heading="h2" />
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
