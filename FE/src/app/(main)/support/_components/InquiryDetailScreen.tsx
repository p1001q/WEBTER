"use client";

import { useEffect, useState } from "react";
import { inquiryApi, type InquiryDetail } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { INQUIRY_KIND_LABEL, INQUIRY_STATUS_LABEL } from "@/domain/community";
import { fmtDate } from "@/domain/format";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { InquiryForm } from "./InquiryForm";

/** 인증된 요청으로 받은 비공개 첨부를 임시 주소로 띄운다. 화면을 떠나면 주소를 거둔다 */
function PrivateImage({
  inquiryId,
  attachmentId,
  index,
}: {
  inquiryId: string;
  attachmentId: string;
  index: number;
}) {
  const [src, setSrc] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let url: string | null = null;
    let live = true;
    inquiryApi.attachmentUrl(inquiryId, attachmentId).then(
      (u) => {
        if (live) {
          url = u;
          setSrc(u);
        } else URL.revokeObjectURL(u);
      },
      () => live && setFailed(true),
    );
    return () => {
      live = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [inquiryId, attachmentId]);
  return (
    <div className="grid size-[120px] place-items-center overflow-hidden rounded-md border border-border bg-light text-12 text-muted">
      {src ? (
        // eslint-disable-next-line @next/next/no-img-element
        <img
          src={src}
          alt={`첨부 이미지 ${index + 1}`}
          className="size-full object-cover"
        />
      ) : failed ? (
        "불러오지 못했어요"
      ) : (
        "불러오는 중"
      )}
    </div>
  );
}

/** 문의 한 건. 답변 전에는 수정·취소할 수 있고 답변 뒤에는 읽기만 된다 */
export function InquiryDetailScreen({ id }: { id: string }) {
  const wt = useWt();
  const state = useLoad(
    () => inquiryApi.detail(id),
    `${id}:${wt.me?.id ?? ""}`,
  );
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="문의를 찾을 수 없어요"
        notFoundDesc="삭제되었거나 볼 수 없는 문의예요."
      >
        {(q) => <Body q={q} reload={state.reload} />}
      </LoadView>
      <Footer />
    </>
  );
}

function Body({ q, reload }: { q: InquiryDetail; reload: () => void }) {
  const wt = useWt();
  const [editing, setEditing] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const answered = q.status === "ANSWERED";
  return (
    <div className="page-wrap">
      <div className="mx-auto flex max-w-[760px] flex-col gap-5 py-8">
        <RouteLink
          to={q.appeal ? "sanction" : "support"}
          className="w-fit text-13 text-muted hover:text-ink"
        >
          ← {q.appeal ? "제재·이의 제기" : "1:1 문의"}
        </RouteLink>
        {editing ? (
          <div className="rounded-lg border border-border bg-card p-5">
            <InquiryForm
              initial={q}
              onCancel={() => setEditing(false)}
              onSaved={() => {
                setEditing(false);
                reload();
              }}
            />
          </div>
        ) : (
          <article className="flex flex-col gap-3 rounded-lg border border-border bg-card p-5">
            <div className="flex flex-wrap items-center gap-2 text-12">
              <span className="rounded-pill bg-light px-2.5 py-1 font-semibold">
                {INQUIRY_KIND_LABEL[q.kind]}
              </span>
              <span
                className={`rounded-pill px-2.5 py-1 font-semibold ${answered ? "bg-navy-50 text-navy" : "bg-butter-50 text-butter-ink"}`}
              >
                {INQUIRY_STATUS_LABEL[q.status]}
              </span>
              <span className="font-mono text-muted">
                {fmtDate(q.createdAt)}
              </span>
            </div>
            <h1 className="m-0 text-[22px] font-extrabold break-words">
              {q.title}
            </h1>
            <p className="m-0 text-15 leading-[1.7] break-words whitespace-pre-wrap">
              {q.body}
            </p>
            {q.attachments.length > 0 && (
              <div className="flex flex-wrap gap-3">
                {q.attachments.map((a, i) => (
                  <PrivateImage
                    key={a.id}
                    inquiryId={q.id}
                    attachmentId={a.id}
                    index={i}
                  />
                ))}
              </div>
            )}
            {!answered && (
              <div className="flex gap-2 pt-1">
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => setEditing(true)}
                >
                  수정
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => setConfirm(true)}
                >
                  취소하기
                </Button>
              </div>
            )}
          </article>
        )}
        {answered && q.answer && (
          <section
            aria-label="운영진 답변"
            className="rounded-lg border border-navy bg-navy-25 p-5"
          >
            <h2 className="m-0 mb-1 text-[17px] font-extrabold">운영진 답변</h2>
            <p className="m-0 text-14 leading-[1.65] break-words whitespace-pre-wrap">
              {q.answer}
            </p>
            {q.answeredAt && (
              <p className="m-0 mt-2 text-12 text-muted">
                {fmtDate(q.answeredAt)}
              </p>
            )}
          </section>
        )}
        {answered && (
          <Note>
            답변이 끝난 문의는 고칠 수 없어요. 더 물어볼 내용은 새 문의로 남겨
            주세요.
          </Note>
        )}
      </div>
      {confirm && (
        <ConfirmDeleteModal
          title="문의를 취소할까요?"
          body="취소한 문의와 첨부는 되돌릴 수 없어요."
          confirm="취소하기"
          onClose={() => setConfirm(false)}
          onConfirm={async () => {
            try {
              await inquiryApi.cancel(q.id);
              wt.toast("문의를 취소했어요.");
              wt.go(q.appeal ? "sanction" : "support");
              return true;
            } catch (e) {
              wt.toast(failureText("취소하지", toApiError(e)));
              return false;
            }
          }}
        />
      )}
    </div>
  );
}
