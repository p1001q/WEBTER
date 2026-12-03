"use client";

import { useEffect, useState, type FormEvent } from "react";
import { toApiError } from "@/api/errors";
import { adminApi } from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { fieldClass, labelClass, textareaClass } from "@/components/ui/field";
import { INQUIRY_KIND_LABEL, INQUIRY_STATUS_LABEL } from "@/domain/community";
import type { InquiryStatus } from "@/api/community";
import { FilterBar, Pill } from "./AdminParts";
import { AdminQuery, AdminTable, dateTime, PageControls } from "./AdminShared";
import type { SectionProps } from "./sections";

/** 첨부 한 장. 비공개 첨부라 인증된 요청으로 받아 임시 주소로만 보여 준다(공개 이미지 주소 없음) */
function Attachment({
  inquiryId,
  attachmentId,
}: {
  inquiryId: string;
  attachmentId: string;
}) {
  const [url, setUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let alive = true;
    let created: string | null = null;
    adminApi.inquiryAttachment(inquiryId, attachmentId).then(
      (value) => {
        if (alive) {
          created = value;
          setUrl(value);
        } else URL.revokeObjectURL(value);
      },
      () => alive && setFailed(true),
    );
    return () => {
      alive = false;
      if (created) URL.revokeObjectURL(created);
    };
  }, [inquiryId, attachmentId]);
  if (failed)
    return (
      <span className="text-13 text-muted">첨부를 불러오지 못했어요.</span>
    );
  if (!url)
    return <span className="text-13 text-muted">첨부를 불러오는 중…</span>;
  return (
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={url}
      alt="문의 첨부 이미지"
      className="max-h-[320px] max-w-full rounded-md border border-border"
    />
  );
}

/** 비공개 문의·제재 이의 제기 처리. 문의 내용과 첨부는 이 화면(운영진 권한)에서만 열려요 */
export function InquiriesSection({ go }: SectionProps) {
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);
  const [id, setId] = useState("");
  const [revision, setRevision] = useState(0);
  if (id)
    return (
      <InquiryPanel
        key={`${id}:${revision}`}
        id={id}
        onClose={() => setId("")}
        refresh={() => setRevision((v) => v + 1)}
        go={go}
      />
    );
  return (
    <div className="grid gap-4">
      <p className="m-0 text-13 text-muted">
        미답변 문의가 먼저 나와요. 공개 건의의 상태·공식 답변은 &lsquo;소통터
        관리&rsquo;의 To.웹터 게시판에서 다뤄요.
      </p>
      <FilterBar
        fields={[
          {
            name: "status",
            label: "처리 상태",
            type: "select",
            options: (Object.keys(INQUIRY_STATUS_LABEL) as InquiryStatus[]).map(
              (value) => ({
                value,
                label: INQUIRY_STATUS_LABEL[value],
              }),
            ),
          },
        ]}
        onApply={(v) => {
          setStatus(v.status ?? "");
          setPage(0);
        }}
      />
      <AdminQuery
        key={`${status}:${page}:${revision}`}
        load={() => adminApi.inquiries(status || undefined, page)}
      >
        {(items) => (
          <>
            {items.length ? (
              <AdminTable
                headings={["문의", "유형", "처리 상태", "작성자", "작성일"]}
              >
                {items.map((q) => (
                  <tr key={q.id}>
                    <td>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => setId(q.id)}
                      >
                        {q.title}
                      </Button>
                      {q.appeal && <Pill tone="warn">이의 제기</Pill>}
                    </td>
                    <td>{INQUIRY_KIND_LABEL[q.kind]}</td>
                    <td>
                      <Pill tone={q.status === "ANSWERED" ? "ok" : "warn"}>
                        {INQUIRY_STATUS_LABEL[q.status]}
                      </Pill>
                    </td>
                    <td>
                      {q.requester
                        ? `${q.requester.nickname} (@${q.requester.username})`
                        : "—"}
                    </td>
                    <td>{dateTime(q.createdAt)}</td>
                  </tr>
                ))}
              </AdminTable>
            ) : (
              <p>조건에 맞는 문의가 없어요.</p>
            )}
            <PageControls
              page={page}
              hasNext={items.length >= 20}
              change={setPage}
            />
          </>
        )}
      </AdminQuery>
    </div>
  );
}

function InquiryPanel({
  id,
  onClose,
  refresh,
  go,
}: {
  id: string;
  onClose: () => void;
  refresh: () => void;
  go: SectionProps["go"];
}) {
  const [answer, setAnswer] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const run = async (task: () => Promise<unknown>) => {
    setBusy(true);
    setError("");
    try {
      await task();
      refresh();
    } catch (e) {
      setError(toApiError(e).message);
      setBusy(false);
    }
  };
  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!answer.trim() || busy) return;
    run(() => adminApi.answerInquiry(id, answer.trim()));
  };
  return (
    <section className="grid gap-4" aria-label="문의 상세">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="m-0 text-20 font-bold">문의 상세</h2>
        <Button variant="ghost" size="sm" onClick={onClose}>
          목록으로
        </Button>
      </div>
      <AdminQuery load={() => adminApi.inquiry(id)}>
        {(q) => (
          <>
            <div className={`${boxClass} grid gap-2 p-4 text-14`}>
              <div className="flex flex-wrap items-center gap-2">
                <h3 className="m-0 text-18 font-bold">{q.title}</h3>
                <Pill>{INQUIRY_KIND_LABEL[q.kind]}</Pill>
                <Pill tone={q.status === "ANSWERED" ? "ok" : "warn"}>
                  {INQUIRY_STATUS_LABEL[q.status]}
                </Pill>
                {q.appeal && (
                  <Pill tone="warn">
                    이의 제기(접수 당시 {q.appealAccountStatus ?? "—"})
                  </Pill>
                )}
              </div>
              {q.requester && (
                <div className="flex flex-wrap items-center gap-2">
                  <span>
                    작성자 {q.requester.nickname} (@{q.requester.username})
                  </span>
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() => go("members", { memberId: q.requester!.id })}
                  >
                    회원 보기
                  </Button>
                </div>
              )}
              <span className="text-13 text-muted">
                접수 {dateTime(q.createdAt)}
              </span>
              <p className="m-0 whitespace-pre-wrap [overflow-wrap:anywhere]">
                {q.body}
              </p>
              {q.attachments.length > 0 && (
                <div className="grid gap-2">
                  {q.attachments.map((a) => (
                    <Attachment
                      key={a.id}
                      inquiryId={q.id}
                      attachmentId={a.id}
                    />
                  ))}
                </div>
              )}
              {q.answer && (
                <div className="rounded-md bg-light p-3">
                  <b>내부 답변</b>{" "}
                  {q.answeredAt && (
                    <span className="text-13 text-muted">
                      {dateTime(q.answeredAt)}
                    </span>
                  )}
                  <p className="m-0 whitespace-pre-wrap [overflow-wrap:anywhere]">
                    {q.answer}
                  </p>
                </div>
              )}
            </div>
            {error && (
              <p className="m-0 text-wine" role="alert">
                {error}
              </p>
            )}
            {q.status === "RECEIVED" && (
              <div>
                <Button
                  variant="ghost"
                  disabled={busy}
                  onClick={() => run(() => adminApi.startInquiry(id))}
                >
                  처리 시작
                </Button>
              </div>
            )}
            {q.status !== "ANSWERED" && (
              <form className={`${boxClass} grid gap-3 p-4`} onSubmit={submit}>
                <label className={fieldClass}>
                  <span className={labelClass}>
                    내부 답변 (한 번만 남길 수 있고, 작성자에게 알림으로
                    전달돼요)
                  </span>
                  <textarea
                    className={textareaClass}
                    value={answer}
                    maxLength={2000}
                    required
                    onChange={(e) => setAnswer(e.target.value)}
                  />
                </label>
                <div>
                  <Button type="submit" disabled={!answer.trim() || busy}>
                    {busy ? "처리 중…" : "답변 등록"}
                  </Button>
                </div>
              </form>
            )}
          </>
        )}
      </AdminQuery>
    </section>
  );
}
