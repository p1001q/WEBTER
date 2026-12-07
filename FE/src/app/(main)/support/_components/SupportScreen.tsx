"use client";

import { useState } from "react";
import { inquiryApi, type InquirySummary } from "@/api/community";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { INQUIRY_KIND_LABEL, INQUIRY_STATUS_LABEL } from "@/domain/community";
import { fmtDate } from "@/domain/format";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { InquiryForm } from "./InquiryForm";

export function InquiryRow({ q }: { q: InquirySummary }) {
  return (
    <li>
      <RouteLink
        to="supportDetail"
        params={{ id: q.id }}
        className="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-card px-4 py-3 hover:border-border-strong"
      >
        <span className="rounded-pill bg-light px-2.5 py-1 text-12 font-semibold">
          {INQUIRY_KIND_LABEL[q.kind]}
        </span>
        <b className="min-w-0 flex-1 truncate">{q.title}</b>
        <span
          className={`rounded-pill px-2.5 py-1 text-12 font-semibold ${q.status === "ANSWERED" ? "bg-navy-50 text-navy" : "bg-butter-50 text-butter-ink"}`}
        >
          {INQUIRY_STATUS_LABEL[q.status]}
        </span>
        <span className="font-mono text-12 text-muted">
          {fmtDate(q.createdAt)}
        </span>
      </RouteLink>
    </li>
  );
}

/** 비공개 운영 문의. 내가 낸 문의 목록과 새 문의 작성. 문의와 답변은 나와 운영진만 볼 수 있다 */
export function SupportScreen() {
  const wt = useWt();
  const state = useLoad(() => inquiryApi.list(), wt.me?.id ?? "");
  const [writing, setWriting] = useState(false);
  return (
    <>
      <LoadView state={state} retry={state.retry}>
        {(items) => (
          <div className="page-wrap">
            <ListHead
              title="1:1 문의"
              desc="계정·서비스 등록·오류 등을 운영진에게 비공개로 물어요. 이메일 문의는 받지 않아요."
              action={
                !writing && (
                  <Button
                    className="ml-auto"
                    size="sm"
                    onClick={() => setWriting(true)}
                  >
                    새 문의
                  </Button>
                )
              }
            />
            <Note className="mb-4">
              답변 전에는 문의를 고치거나 취소할 수 있어요. 답변을 받은 뒤 더
              물어볼 내용은 새 문의로 남겨 주세요. 제재에 대한 이의 제기는{" "}
              <RouteLink to="sanction" className="font-semibold underline">
                제재·이의 제기
              </RouteLink>
              에서 할 수 있어요.
            </Note>
            {writing && (
              <div className="mb-6 rounded-lg border border-border bg-card p-5">
                <InquiryForm
                  onCancel={() => setWriting(false)}
                  onSaved={(saved) => wt.go("supportDetail", { id: saved.id })}
                />
              </div>
            )}
            {items.length ? (
              <ul className="m-0 flex list-none flex-col gap-2 p-0">
                {items.map((q) => (
                  <InquiryRow key={q.id} q={q} />
                ))}
              </ul>
            ) : (
              !writing && (
                <EmptyState
                  nubi="restricted"
                  title="낸 문의가 없어요"
                  desc="궁금한 점이 있으면 새 문의로 남겨 주세요."
                  action="새 문의"
                  onAction={() => setWriting(true)}
                />
              )
            )}
          </div>
        )}
      </LoadView>
      <Footer />
    </>
  );
}
