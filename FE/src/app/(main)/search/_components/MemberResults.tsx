"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import {
  searchMembers,
  type MemberSearchPage,
} from "@/api/real/memberSearchApi";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { Nubi } from "@/components/ui/Nubi";
import { RouteLink } from "@/components/ui/RouteLink";
import { memberKeywordSearch } from "@/domain/memberSearch";
import { useWt } from "@/providers/context";
import { useReportEmpty, useSearchingInfo } from "./searchEmpty";

export function MemberResults({ q }: { q: string }) {
  const [page, setPage] = useState(0);
  const [attempt, setAttempt] = useState(0);
  return (
    <MemberPage
      key={`${q}|${page}|${attempt}`}
      q={q}
      page={page}
      onPage={setPage}
      retry={() => setAttempt((n) => n + 1)}
    />
  );
}

export function MemberPage({
  q,
  page,
  onPage,
  retry,
}: {
  q: string;
  page: number;
  onPage: (page: number) => void;
  retry: () => void;
}) {
  const wt = useWt();
  const [result, setResult] = useState<MemberSearchPage | null>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    if (!realAuth) return;
    let alive = true;
    searchMembers(q, page).then(
      (data) => {
        if (alive) setResult(data);
      },
      () => {
        if (alive) setFailed(true);
      },
    );
    return () => {
      alive = false;
    };
  }, [q, page]);

  const mock = realAuth ? [] : memberKeywordSearch(Object.values(wt.users), q);
  const data = realAuth
    ? result
    : {
        items: mock.slice(page * 20, (page + 1) * 20),
        page,
        size: 20,
        total: mock.length,
      };

  const empty = !!data && !data.total && page === 0;
  const searching = useSearchingInfo(!data && !failed);
  useReportEmpty(
    failed
      ? null
      : !data
        ? searching
        : empty
          ? {
              title: "어라...?",
              desc: "검색된 회원이 없네요.\n아이디나 닉네임으로 다시 검색해 보세요. @는 생략해도 돼요.",
            }
          : null,
  );
  if (failed)
    return (
      <div className="py-10 text-center" role="alert">
        <Nubi variant="error" />
        <p className="mb-4 text-text-2">회원 검색 결과를 불러오지 못했어요.</p>
        <Button variant="ghost" onClick={retry}>
          다시 시도
        </Button>
      </div>
    );
  if (!data || empty) return null;
  return (
    <div className="max-w-[760px] pt-5" aria-label="회원 검색 결과">
      <p className="mb-3 text-13 text-muted" role="status">
        회원 {data.total}명
      </p>
      <ul className="m-0 list-none divide-y divide-border p-0">
        {data.items.map((user) => (
          <li key={user.id}>
            <RouteLink
              to="profile"
              params={{ id: user.id }}
              className="flex items-center gap-4 rounded-md px-3 py-5 transition-colors hover:bg-light focus-visible:outline-2 focus-visible:outline-navy"
            >
              <Avatar user={user} size={48} />
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
                  <span className="break-all text-16 font-bold">
                    {user.nick}
                  </span>
                  <span className="break-all font-mono text-13 text-muted">
                    @{user.handle}
                  </span>
                </div>
                {user.bio && (
                  <p className="mt-1 line-clamp-2 text-14 break-words text-text-2">
                    {user.bio}
                  </p>
                )}
              </div>
            </RouteLink>
          </li>
        ))}
      </ul>
      {(page > 0 || data.total > data.size) && (
        <nav
          className="mt-6 flex items-center justify-center gap-4"
          aria-label="회원 검색 페이지"
        >
          <Button
            variant="ghost"
            size="sm"
            disabled={page === 0}
            onClick={() => onPage(page - 1)}
          >
            이전
          </Button>
          <span className="text-13 text-muted">
            {page + 1} / {Math.ceil(data.total / data.size)}
          </span>
          <Button
            variant="ghost"
            size="sm"
            disabled={(page + 1) * data.size >= data.total}
            onClick={() => onPage(page + 1)}
          >
            다음
          </Button>
        </nav>
      )}
    </div>
  );
}
