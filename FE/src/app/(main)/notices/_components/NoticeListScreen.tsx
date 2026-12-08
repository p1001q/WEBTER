"use client";

import { useState } from "react";
import { realAuth } from "@/api/auth/config";
import { noticeApi, type NoticePage } from "@/api/real/noticeApi";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { RouteLink } from "@/components/ui/RouteLink";
import { NOTICE_KIND_LABEL } from "@/domain/admin";
import { fmtDate } from "@/domain/format";
import { useLoad } from "@/lib/useLoad";
import { ListHead } from "../../_components/ListHead";

const empty: NoticePage = { items: [], page: 0, hasNext: false };

/** 운영진이 올린 공지 목록. 상단 고정 공지가 먼저 나온다. 비로그인도 볼 수 있다 */
export function NoticeListScreen() {
  const [page, setPage] = useState(0);
  const state = useLoad(
    () => (realAuth ? noticeApi.list(page) : Promise.resolve(empty)),
    String(page),
  );
  return (
    <>
      <LoadView state={state} retry={state.retry}>
        {(data) => (
          <div className="page-wrap">
            <ListHead
              title="공지사항"
              desc="웹터의 소식과 점검·업데이트 안내예요."
            />
            {data.items.length ? (
              <ul className="m-0 grid list-none gap-2 p-0">
                {data.items.map((n) => (
                  <li key={n.id}>
                    <RouteLink
                      to="noticeDetail"
                      params={{ id: String(n.id) }}
                      className="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-card px-4 py-3 hover:border-border-strong"
                    >
                      {n.pinned && (
                        <span className="rounded-pill bg-butter-50 px-2.5 py-1 text-12 font-semibold text-butter-ink">
                          고정
                        </span>
                      )}
                      <span className="rounded-pill bg-light px-2.5 py-1 text-12 font-semibold">
                        {NOTICE_KIND_LABEL[n.kind]}
                      </span>
                      <b className="min-w-0 flex-1 truncate">{n.title}</b>
                      <span className="font-mono text-12 text-muted">
                        {fmtDate(n.createdAt)}
                      </span>
                    </RouteLink>
                  </li>
                ))}
              </ul>
            ) : (
              <EmptyState
                nubi="maintenance"
                title="아직 공지가 없어요"
                desc="새 소식이 올라오면 이곳에 보여요."
              />
            )}
            {(page > 0 || data.hasNext) && (
              <nav
                className="flex items-center gap-3 pt-4"
                aria-label="공지 페이지"
              >
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={!page}
                  onClick={() => setPage(page - 1)}
                >
                  이전
                </Button>
                <span className="text-13 text-muted">{page + 1}페이지</span>
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={!data.hasNext}
                  onClick={() => setPage(page + 1)}
                >
                  다음
                </Button>
              </nav>
            )}
          </div>
        )}
      </LoadView>
      <Footer />
    </>
  );
}
