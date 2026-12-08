"use client";

import { teamApi } from "@/api/teams";
import { Button } from "@/components/ui/Button";
import { Nubi } from "@/components/ui/Nubi";
import { RouteLink } from "@/components/ui/RouteLink";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { useReportEmpty, useSearchingInfo } from "./searchEmpty";
import { usePagedList } from "@/lib/usePagedList";

/** 팀 검색 결과: 이름·공개 아이디로 찾는다(제재된 팀은 서버가 제외한다) */
export function TeamResults({ q }: { q: string }) {
  const list = usePagedList((page) => teamApi.search(q, page), q);
  const empty = list.status === "ready" && !list.items.length;
  const searching = useSearchingInfo(list.status === "loading");
  useReportEmpty(
    list.status === "loading"
      ? searching
      : empty
        ? {
            title: "어라...?",
            desc: "검색된 팀이 없네요.\n팀 이름이나 공개 아이디로 검색해 보세요.",
          }
        : null,
  );
  if (list.status === "loading" || empty) return null;
  if (list.status === "error")
    return (
      <div role="alert" className="py-10 text-center">
        <Nubi variant="error" />
        <p className="mb-3 text-text-2">팀 검색 결과를 불러오지 못했어요.</p>
        <Button variant="ghost" onClick={list.retry}>
          다시 시도
        </Button>
      </div>
    );
  return (
    <>
      <ul className="m-0 grid list-none grid-cols-2 gap-2 p-0 @max-[860px]/app:grid-cols-1">
        {list.items.map((t) => (
          <li key={t.id}>
            <RouteLink
              to="team"
              params={{ id: t.id }}
              className="flex items-center gap-3 rounded-lg border border-border bg-card px-4 py-3 hover:border-border-strong"
            >
              <TeamAvatar team={t} size={44} />
              <span className="min-w-0">
                <b className="block truncate">{t.name}</b>
                <span className="font-mono text-12 text-muted">
                  @{t.publicId} · 구성원 {t.memberCount}명
                </span>
              </span>
            </RouteLink>
          </li>
        ))}
      </ul>
      {list.hasMore && (
        <div className="mt-6 text-center">
          <Button
            variant="ghost"
            disabled={list.more === "loading"}
            onClick={list.loadMore}
          >
            {list.more === "loading" ? "불러오는 중…" : "더 보기"}
          </Button>
        </div>
      )}
    </>
  );
}
