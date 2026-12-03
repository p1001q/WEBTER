"use client";

import { realAuth } from "@/api/auth/config";
import { ApiError } from "@/api/errors";
import { noticeApi } from "@/api/real/noticeApi";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { RouteLink } from "@/components/ui/RouteLink";
import { NOTICE_KIND_LABEL } from "@/domain/admin";
import { fmtDate } from "@/domain/format";
import { useLoad } from "@/lib/useLoad";

/** 공지 상세. 본문은 일반 텍스트로만 보여 준다(HTML·마크다운을 해석하지 않는다) */
export function NoticeDetailScreen({ id }: { id: string }) {
  const state = useLoad(
    () =>
      realAuth
        ? noticeApi.detail(id)
        : Promise.reject(new ApiError("notFound")),
    id,
  );
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="공지를 찾을 수 없어요"
        notFoundDesc="삭제되었거나 없는 공지예요."
      >
        {(n) => (
          <article className="page-wrap grid gap-4 py-8">
            <RouteLink
              to="notices"
              className="text-13 font-semibold text-muted hover:underline"
            >
              ← 공지 목록
            </RouteLink>
            <div className="flex flex-wrap items-center gap-2">
              <span className="rounded-pill bg-light px-2.5 py-1 text-12 font-semibold">
                {NOTICE_KIND_LABEL[n.kind]}
              </span>
              <h1 className="m-0 text-24 font-extrabold [overflow-wrap:anywhere]">
                {n.title}
              </h1>
            </div>
            <span className="font-mono text-12 text-muted">
              {fmtDate(n.createdAt)}
            </span>
            <p className="m-0 text-15 leading-[1.7] whitespace-pre-wrap [overflow-wrap:anywhere]">
              {n.body}
            </p>
          </article>
        )}
      </LoadView>
      <Footer />
    </>
  );
}
