"use client";

import { useState, type FormEvent } from "react";
import { toApiError } from "@/api/errors";
import { adminApi, type OpinionRow, type PostRow } from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import {
  fieldClass,
  labelClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { VISIBILITY_LABEL } from "@/domain/admin";
import { BOARD_LABEL, SUGGESTION_STATUS_LABEL } from "@/domain/community";
import type { Board, SuggestionStatus } from "@/api/community";
import type { ReportRef } from "@/domain/report";
import { AdminDetail } from "./AdminDetail";
import { FilterBar, Pill, ReasonForm } from "./AdminParts";
import { AdminQuery, AdminTable, dateTime, PageControls } from "./AdminShared";
import type { SectionProps } from "./sections";

const boardOptions = (Object.keys(BOARD_LABEL) as Board[]).map((value) => ({
  value,
  label: BOARD_LABEL[value],
}));
const visibilityOptions = (["PUBLIC", "TEMP_HIDDEN", "HIDDEN"] as const).map(
  (value) => ({
    value,
    label: VISIBILITY_LABEL[value],
  }),
);

function useAction() {
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const run = async (
    task: () => Promise<unknown>,
    done: string,
    after: () => void,
  ) => {
    setError("");
    try {
      await task();
      setNotice(done);
      after();
    } catch (e) {
      setNotice("");
      setError(toApiError(e).message);
    }
  };
  return { error, notice, run };
}

/** 소통터 전체 의견 강제 중지 스위치와 출시 알림 발송 결과, 게시글 목록 */
export function CommunitySection({ preset, go }: SectionProps) {
  const [tab, setTab] = useState<"posts" | "launches">("posts");
  const [filters, setFilters] = useState<Record<string, string>>(
    preset.board ? { board: preset.board } : {},
  );
  const [page, setPage] = useState(0);
  const [postId, setPostId] = useState<number>();
  const [revision, setRevision] = useState(0);
  const [reportTarget, setReportTarget] = useState<ReportRef>();
  const act = useAction();

  if (reportTarget)
    return (
      <AdminDetail
        key={`${reportTarget.targetType}:${reportTarget.targetId}`}
        target={reportTarget}
        revision={revision}
        onClose={() => setReportTarget(undefined)}
        onSuccess={() => setRevision((v) => v + 1)}
        onSanction={(memberId) => go("members", { memberId })}
      />
    );
  if (postId !== undefined)
    return (
      <PostPanel
        key={`${postId}:${revision}`}
        id={postId}
        onClose={() => setPostId(undefined)}
        refresh={() => setRevision((v) => v + 1)}
        openReport={setReportTarget}
      />
    );
  return (
    <div className="grid gap-4">
      <AdminQuery
        key={`settings:${revision}`}
        load={() => adminApi.communitySettings()}
      >
        {({ opinionsDisabled }) => (
          <div className={`${boxClass} flex flex-wrap items-center gap-3 p-4`}>
            <div className="min-w-0 flex-1">
              <b>소통터 전체 의견 받기</b>
              <p className="m-0 text-13 text-muted">
                {opinionsDisabled
                  ? "지금 소통터 전체에서 새 의견을 받지 않아요. 기존 의견은 그대로 보여요. 게시글 작성자의 설정보다 우선해요."
                  : "운영 사유가 있을 때만 전체 의견 받기를 중지해요."}
              </p>
              {act.error && (
                <p className="m-0 text-wine" role="alert">
                  {act.error}
                </p>
              )}
              {act.notice && (
                <p className="m-0 text-navy" role="status">
                  {act.notice}
                </p>
              )}
            </div>
            <Pill tone={opinionsDisabled ? "danger" : "ok"}>
              {opinionsDisabled ? "중지됨" : "받는 중"}
            </Pill>
            <Button
              variant={opinionsDisabled ? "primary" : "danger"}
              size="sm"
              onClick={() => {
                if (
                  window.confirm(
                    opinionsDisabled
                      ? "소통터 전체 의견 받기를 다시 열까요?"
                      : "소통터 전체의 새 의견 작성을 중지할까요?",
                  )
                )
                  act.run(
                    () => adminApi.setGlobalOpinions(!opinionsDisabled),
                    "전체 의견 설정을 바꾸고 이력에 기록했어요.",
                    () => setRevision((v) => v + 1),
                  );
              }}
            >
              {opinionsDisabled ? "전체 의견 다시 열기" : "전체 의견 중지"}
            </Button>
          </div>
        )}
      </AdminQuery>
      <div
        className="flex flex-wrap gap-2"
        role="group"
        aria-label="소통터 보기"
      >
        {(
          [
            ["posts", "게시글·건의"],
            ["launches", "출시 알림 발송 결과"],
          ] as const
        ).map(([value, label]) => (
          <Button
            key={value}
            size="sm"
            variant={tab === value ? "primary" : "ghost"}
            aria-pressed={tab === value}
            onClick={() => {
              setTab(value);
              setPage(0);
            }}
          >
            {label}
          </Button>
        ))}
      </div>
      {tab === "launches" ? (
        <AdminQuery key={`launch:${page}`} load={() => adminApi.launches(page)}>
          {({ items, hasNext }) => (
            <>
              <p className="m-0 text-13 text-muted">
                출시 알림은 게시글 작성자가 직접 한 번 보내요. 운영진은 발송
                여부와 결과만 확인하고 대신 보낼 수 없어요.
              </p>
              {items.length ? (
                <AdminTable
                  headings={[
                    "게시글",
                    "발송 시각",
                    "수신 인원",
                    "신청자",
                    "보낸 사람",
                    "메시지",
                  ]}
                >
                  {items.map((l) => (
                    <tr key={l.postId}>
                      <td>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => setPostId(l.postId)}
                        >
                          {l.postTitle}
                        </Button>
                      </td>
                      <td>{dateTime(l.sentAt)}</td>
                      <td>{l.recipientCount}</td>
                      <td>{l.subscribers}</td>
                      <td>{l.sentByNickname ?? "—"}</td>
                      <td className="whitespace-pre-wrap [overflow-wrap:anywhere]">
                        {l.message ?? "—"}
                      </td>
                    </tr>
                  ))}
                </AdminTable>
              ) : (
                <p>발송된 출시 알림이 없어요.</p>
              )}
              <PageControls page={page} hasNext={hasNext} change={setPage} />
            </>
          )}
        </AdminQuery>
      ) : (
        <>
          <FilterBar
            initial={filters}
            fields={[
              {
                name: "board",
                label: "게시판",
                type: "select",
                options: boardOptions,
              },
              {
                name: "visibility",
                label: "공개 상태",
                type: "select",
                options: visibilityOptions,
              },
              {
                name: "q",
                label: "검색",
                type: "text",
                placeholder: "제목·작성자",
              },
            ]}
            onApply={(v) => {
              setFilters(v);
              setPage(0);
            }}
          />
          <AdminQuery
            key={`${JSON.stringify(filters)}:${page}`}
            load={() => adminApi.posts(page, filters)}
          >
            {({ items, hasNext }) => (
              <>
                {items.length ? (
                  <AdminTable
                    headings={[
                      "게시글",
                      "게시판",
                      "작성자",
                      "공개 상태",
                      "의견",
                      "신고(미처리)",
                      "작성일",
                    ]}
                  >
                    {items.map((p: PostRow) => (
                      <tr key={p.id}>
                        <td>
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => setPostId(p.id)}
                          >
                            {p.title}
                          </Button>
                          {p.suggestionStatus && (
                            <div className="text-12 text-muted">
                              {SUGGESTION_STATUS_LABEL[p.suggestionStatus]}
                              {p.answered && " · 공식 답변 있음"}
                            </div>
                          )}
                        </td>
                        <td>{BOARD_LABEL[p.board]}</td>
                        <td>{p.authorNickname ?? "탈퇴한 회원"}</td>
                        <td>
                          <Pill
                            tone={p.visibility === "PUBLIC" ? "ok" : "danger"}
                          >
                            {VISIBILITY_LABEL[p.visibility]}
                          </Pill>
                        </td>
                        <td>
                          {p.opinionCount}
                          {p.opinionForceDisabled && (
                            <Pill tone="danger">운영 중지</Pill>
                          )}
                        </td>
                        <td>{p.openReports}</td>
                        <td>{dateTime(p.createdAt)}</td>
                      </tr>
                    ))}
                  </AdminTable>
                ) : (
                  <p>조건에 맞는 게시글이 없어요.</p>
                )}
                <PageControls page={page} hasNext={hasNext} change={setPage} />
              </>
            )}
          </AdminQuery>
        </>
      )}
    </div>
  );
}

function PostPanel({
  id,
  onClose,
  refresh,
  openReport,
}: {
  id: number;
  onClose: () => void;
  refresh: () => void;
  openReport: (t: ReportRef) => void;
}) {
  const [page, setPage] = useState(0);
  const [pending, setPending] = useState<{
    opinion: OpinionRow;
    kind: "hide" | "delete";
  } | null>(null);
  const act = useAction();
  return (
    <section className="grid gap-4" aria-label="게시글 관리">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="m-0 text-20 font-bold">게시글 관리</h2>
        <div className="flex gap-2">
          <Button
            variant="ghost"
            size="sm"
            onClick={() =>
              openReport({ targetType: "COMMUNITY_POST", targetId: String(id) })
            }
          >
            게시글 신고·조치 보기
          </Button>
          <Button variant="ghost" size="sm" onClick={onClose}>
            목록으로
          </Button>
        </div>
      </div>
      {act.error && (
        <p className="m-0 text-wine" role="alert">
          {act.error}
        </p>
      )}
      {act.notice && (
        <p className="m-0 text-navy" role="status">
          {act.notice}
        </p>
      )}
      <AdminQuery
        load={() =>
          Promise.all([adminApi.post(id), adminApi.insights(id)]).then(
            ([row, insights]) => ({ row, insights }),
          )
        }
      >
        {({ row, insights }) => (
          <div className={`${boxClass} grid gap-3 p-4 text-14`}>
            <div>
              <b>{row.title}</b>
              <div className="text-13 text-muted">
                {BOARD_LABEL[row.board]} · {row.authorNickname ?? "탈퇴한 회원"}{" "}
                · {VISIBILITY_LABEL[row.visibility]} · 의견 {row.opinionCount}개
                · 미처리 신고 {row.openReports}건
              </div>
            </div>
            {insights.board === "DEVELOPER" && (
              <>
                <div>
                  <b>사용 의향 투표 집계</b>
                  <span className="text-muted">
                    {" "}
                    (조회만 가능해요. 득표 수는 고칠 수 없어요)
                  </span>
                  <p className="m-0">
                    그렇다 {insights.votes.yes} · 조건부{" "}
                    {insights.votes.conditional} · 아니다 {insights.votes.no} ·
                    합계 {insights.votes.total} ·{" "}
                    {insights.pollClosed ? "투표 종료" : "투표 진행 중"}
                  </p>
                </div>
                <div>
                  <b>출시 알림</b>
                  <p className="m-0">
                    신청자 {insights.subscribers}명 ·{" "}
                    {insights.launch
                      ? `발송함(${dateTime(insights.launch.sentAt)}, 수신 ${insights.launch.recipientCount}명)`
                      : "아직 발송하지 않았어요"}
                  </p>
                  <p className="m-0 text-13 text-muted">
                    운영진은 출시 알림을 대신 보낼 수 없어요.
                  </p>
                </div>
              </>
            )}
            {row.board === "SUGGESTION" && (
              <SuggestionControls post={row} refresh={refresh} />
            )}
            <div className="flex flex-wrap items-center gap-2">
              <Pill tone={row.opinionForceDisabled ? "danger" : "ok"}>
                {row.opinionForceDisabled
                  ? "이 글의 의견 받기를 운영진이 중지함"
                  : "의견 받기 가능(작성자 설정에 따름)"}
              </Pill>
              <Button
                size="sm"
                variant={row.opinionForceDisabled ? "primary" : "danger"}
                onClick={() =>
                  act.run(
                    () =>
                      adminApi.setPostOpinions(id, !row.opinionForceDisabled),
                    "이 글의 의견 설정을 바꾸고 이력에 기록했어요.",
                    refresh,
                  )
                }
              >
                {row.opinionForceDisabled
                  ? "의견 받기 다시 열기"
                  : "이 글 의견 중지"}
              </Button>
            </div>
          </div>
        )}
      </AdminQuery>
      <h3 className="m-0 text-16 font-bold">의견</h3>
      {pending && (
        <ReasonForm
          label={
            pending.kind === "hide"
              ? "의견 숨김 사유(작성자에게 알려요)"
              : "의견 삭제 사유(작성자에게 알려요, 되돌릴 수 없어요)"
          }
          submitLabel={pending.kind === "hide" ? "숨기기" : "삭제"}
          danger
          onSubmit={async (reason) => {
            if (pending.kind === "hide")
              await adminApi.hideOpinion(pending.opinion.id, true, reason);
            else await adminApi.deleteOpinion(pending.opinion.id, reason);
            setPending(null);
            act.run(async () => {}, "처리하고 이력에 기록했어요.", refresh);
          }}
          onCancel={() => setPending(null)}
        />
      )}
      <AdminQuery
        key={`op:${page}:${act.notice}`}
        load={() => adminApi.opinions(id, page)}
      >
        {({ items, hasNext }) => (
          <>
            {items.length ? (
              <AdminTable
                headings={["의견", "작성자", "상태", "작성일", "조치"]}
              >
                {items.map((o) => (
                  <tr key={o.id}>
                    <td className="whitespace-pre-wrap [overflow-wrap:anywhere]">
                      {o.content}
                    </td>
                    <td>{o.authorNickname ?? "탈퇴한 회원"}</td>
                    <td>
                      <Pill tone={o.visibility === "PUBLIC" ? "ok" : "danger"}>
                        {VISIBILITY_LABEL[o.visibility]}
                      </Pill>
                      {o.hiddenReason && (
                        <div className="text-12 text-muted">
                          {o.hiddenReason}
                        </div>
                      )}
                    </td>
                    <td>{dateTime(o.createdAt)}</td>
                    <td className="whitespace-nowrap">
                      {o.visibility === "PUBLIC" ? (
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() =>
                            setPending({ opinion: o, kind: "hide" })
                          }
                        >
                          숨김
                        </Button>
                      ) : (
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() =>
                            act.run(
                              () =>
                                adminApi.hideOpinion(
                                  o.id,
                                  false,
                                  "운영 검토 후 복구",
                                ),
                              "의견을 복구하고 이력에 기록했어요.",
                              refresh,
                            )
                          }
                        >
                          복구
                        </Button>
                      )}{" "}
                      <Button
                        size="sm"
                        variant="danger"
                        onClick={() =>
                          setPending({ opinion: o, kind: "delete" })
                        }
                      >
                        삭제
                      </Button>
                    </td>
                  </tr>
                ))}
              </AdminTable>
            ) : (
              <p>의견이 없어요.</p>
            )}
            <PageControls page={page} hasNext={hasNext} change={setPage} />
          </>
        )}
      </AdminQuery>
    </section>
  );
}

function SuggestionControls({
  post,
  refresh,
}: {
  post: PostRow;
  refresh: () => void;
}) {
  const [status, setStatus] = useState<SuggestionStatus>(
    post.suggestionStatus ?? "RECEIVED",
  );
  const [answer, setAnswer] = useState("");
  const act = useAction();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!answer.trim()) return;
    act.run(
      () => adminApi.answerSuggestion(post.id, answer.trim()),
      "공식 답변을 남기고 이력에 기록했어요.",
      refresh,
    );
  };
  return (
    <div className="grid gap-3">
      <b>공개 건의 처리</b>
      <div className="flex flex-wrap items-end gap-2">
        <label className={fieldClass}>
          <span className={labelClass}>처리 상태</span>
          <select
            className={selectClass}
            value={status}
            onChange={(e) => setStatus(e.target.value as SuggestionStatus)}
          >
            {(Object.keys(SUGGESTION_STATUS_LABEL) as SuggestionStatus[]).map(
              (s) => (
                <option key={s} value={s}>
                  {SUGGESTION_STATUS_LABEL[s]}
                </option>
              ),
            )}
          </select>
        </label>
        <Button
          size="sm"
          disabled={status === post.suggestionStatus}
          onClick={() =>
            act.run(
              () => adminApi.setSuggestionStatus(post.id, status),
              "상태를 바꾸고 건의자에게 알렸어요.",
              refresh,
            )
          }
        >
          상태 변경
        </Button>
      </div>
      <form className="grid gap-2" onSubmit={submit}>
        <label className={fieldClass}>
          <span className={labelClass}>
            공식 답변(의견 받기가 꺼져 있어도 남길 수 있어요)
          </span>
          <textarea
            className={textareaClass}
            value={answer}
            maxLength={2000}
            onChange={(e) => setAnswer(e.target.value)}
          />
        </label>
        <div>
          <Button type="submit" size="sm" disabled={!answer.trim()}>
            공식 답변 남기기
          </Button>
        </div>
      </form>
      {act.error && (
        <p className="m-0 text-wine" role="alert">
          {act.error}
        </p>
      )}
      {act.notice && (
        <p className="m-0 text-navy" role="status">
          {act.notice}
        </p>
      )}
    </div>
  );
}
