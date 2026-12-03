"use client";

import { useState } from "react";
import { communityApi, type PollData, type VoteChoice } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { VOTE_LABEL, VOTE_ORDER } from "@/domain/community";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

/**
 * 사용 의향 투표(개발자 게시판 상세에서만). 항목별 인원과 비율은 모두에게 공개하고, 누가 무엇을 골랐는지는 어디에도 보이지 않는다.
 * 회원당 하나만 고를 수 있고 종료 전에는 바꾸거나 취소할 수 있다. 자기 글에는 투표할 수 없다.
 */
export function PollSection({
  postId,
  poll,
  isAuthor,
  onChange,
}: {
  postId: string;
  poll: PollData;
  isAuthor: boolean;
  onChange: (next: PollData) => void;
}) {
  const wt = useWt();
  const [busy, setBusy] = useState(false);
  const run = async (fn: () => Promise<PollData>, what: string) => {
    setBusy(true);
    try {
      onChange(await fn());
    } catch (e) {
      wt.toast(failureText(what, toApiError(e)));
    } finally {
      setBusy(false);
    }
  };
  const vote = (c: VoteChoice) =>
    wt.requireLogin(
      () => void run(() => communityApi.vote(postId, c), "투표하지"),
      "로그인한 회원만 투표할 수 있어요.",
    );
  const counts: Record<VoteChoice, { count: number; percent: number }> = {
    YES: poll.yes,
    CONDITIONAL: poll.conditional,
    NO: poll.no,
  };
  return (
    <section
      aria-labelledby="poll-title"
      className="rounded-lg border border-border bg-card p-5"
    >
      <h2 id="poll-title" className="m-0 mb-1 text-[17px] font-extrabold">
        이 서비스를 쓸 의향이 있나요?
      </h2>
      <p className="m-0 mb-4 text-13 text-muted">
        {poll.open
          ? "종료 전에는 선택을 바꾸거나 취소할 수 있어요. 개인별 선택은 아무에게도 보이지 않아요."
          : "투표가 종료되었어요."}{" "}
        총 {poll.total}명 참여
      </p>
      <ul className="m-0 flex list-none flex-col gap-2 p-0">
        {VOTE_ORDER.map((c) => {
          const mine = poll.myChoice === c;
          return (
            <li key={c}>
              <button
                type="button"
                disabled={busy || !poll.open || isAuthor}
                aria-pressed={mine}
                onClick={() => vote(c)}
                className={cx(
                  "relative flex w-full items-center justify-between gap-3 overflow-hidden rounded-md border px-4 py-3 text-left text-14 font-semibold disabled:cursor-default",
                  mine ? "border-navy" : "border-border",
                  poll.open && !isAuthor && "hover:border-navy",
                )}
              >
                <span
                  className="absolute inset-y-0 left-0 bg-navy-50"
                  style={{ width: `${counts[c].percent}%` }}
                  aria-hidden="true"
                />
                <span className="relative">
                  {VOTE_LABEL[c]}
                  {mine && " · 내 선택"}
                </span>
                <span className="relative font-mono text-13">
                  {counts[c].count}명 · {counts[c].percent}%
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      {isAuthor && poll.open && (
        <Note className="mt-3">내 글에는 투표할 수 없어요.</Note>
      )}
      <div className="mt-3 flex flex-wrap gap-2">
        {poll.open && poll.myChoice && (
          <Button
            size="sm"
            variant="ghost"
            disabled={busy}
            onClick={() =>
              void run(() => communityApi.cancelVote(postId), "투표를 취소하지")
            }
          >
            투표 취소
          </Button>
        )}
        {isAuthor && poll.open && (
          <Button
            size="sm"
            variant="ghost"
            disabled={busy}
            onClick={() => {
              if (
                window.confirm(
                  "투표를 종료할까요? 종료한 뒤에는 다시 열 수 없어요.",
                )
              )
                void run(() => communityApi.closePoll(postId), "종료하지");
            }}
          >
            투표 종료
          </Button>
        )}
      </div>
    </section>
  );
}
