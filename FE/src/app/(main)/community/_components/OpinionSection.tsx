"use client";

import { useCallback, useEffect, useState } from "react";
import {
  communityApi,
  type OpinionData,
  type ServiceCardData,
  type PostDetail,
} from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { AuthorChip } from "@/components/community/AuthorChip";
import {
  OpinionServiceBlock,
  OpinionServicePicker,
} from "@/components/community/OpinionService";
import { ReportButton } from "@/components/modals/ReportButton";
import { Button } from "@/components/ui/Button";
import { counterClass, textareaClass } from "@/components/ui/field";
import { RowActionIcon } from "@/components/ui/RowActionIcon";
import { Note } from "@/components/ui/Note";
import { fmtRelative } from "@/domain/format";
import { noteColor, OPINION_MAX } from "@/domain/community";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

/**
 * 의견 포스트잇. 회원당 글마다 하나, 300자까지. 답글·멘션·좋아요 없이 최신순으로만 보인다.
 * 의견 받기가 꺼져 있어도 이미 남긴 의견은 계속 보이고 본인이 지울 수 있다.
 */
export function OpinionSection({
  post,
  onChanged,
}: {
  post: PostDetail;
  onChanged: () => void;
}) {
  const wt = useWt();
  const [items, setItems] = useState<OpinionData[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [text, setText] = useState(post.myOpinion?.content ?? "");
  const [attached, setAttached] = useState<ServiceCardData | null>(
    post.myOpinion?.service ?? null,
  );
  const [editing, setEditing] = useState(!post.myOpinion);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);

  const load = useCallback(
    async (after?: string) => {
      try {
        const page = await communityApi.opinions(post.id, after);
        setItems((prev) => (after ? [...prev, ...page.items] : page.items));
        setCursor(page.nextCursor);
      } catch (e) {
        wt.toast(failureText("의견을 불러오지", toApiError(e)));
      } finally {
        setLoading(false);
      }
    },
    // wt 는 매 렌더 새로 만들어진다
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [post.id],
  );
  useEffect(() => {
    let live = true;
    communityApi.opinions(post.id).then(
      (page) => {
        if (!live) return;
        setItems(page.items);
        setCursor(page.nextCursor);
        setLoading(false);
      },
      () => live && setLoading(false),
    );
    return () => {
      live = false;
    };
  }, [post.id]);

  const mine = post.myOpinion;
  const moderated = !!mine && mine.visibility !== "PUBLIC";
  const canWrite = post.opinionEnabled && !moderated;
  const save = () =>
    wt.requireLogin(async () => {
      setBusy(true);
      try {
        await communityApi.saveOpinion(post.id, text.trim(), attached?.id);
        setEditing(false);
        onChanged();
        await load();
      } catch (e) {
        wt.toast(failureText("의견을 남기지", toApiError(e)));
      } finally {
        setBusy(false);
      }
    }, "로그인한 회원만 의견을 남길 수 있어요.");
  const remove = async () => {
    if (!window.confirm("내 의견을 삭제할까요?")) return;
    try {
      await communityApi.deleteOpinion(post.id);
      setText("");
      setAttached(null);
      setEditing(true);
      onChanged();
      await load();
    } catch (e) {
      wt.toast(failureText("의견을 삭제하지", toApiError(e)));
    }
  };

  return (
    <section aria-labelledby="opinion-title" className="flex flex-col gap-3">
      <h2 id="opinion-title" className="m-0 text-[17px] font-extrabold">
        의견{" "}
        <span className="font-mono text-14 text-muted">
          {post.opinionCount}
        </span>
      </h2>
      {post.opinionBlockedByAdmin && (
        <Note tone="butter">
          {post.opinionBlockedByAdmin
            ? "운영 사정으로 이 글의 의견을 받지 않아요. 이미 남긴 의견은 계속 볼 수 있어요."
            : "의견을 받지 않아요."}
        </Note>
      )}
      {moderated && <Note tone="wine">운영 검토로 내 의견이 숨겨졌어요.</Note>}
      {canWrite && (
        <div className="rounded-md border border-border bg-card p-3">
          {mine && !editing ? (
            <div className="flex items-start justify-between gap-3">
              <div className="grid min-w-0 gap-2">
                <p className="m-0 text-14 break-words whitespace-pre-wrap">
                  <b>내 의견</b> · {mine.content}
                </p>
                {mine.service && <OpinionServiceBlock s={mine.service} />}
              </div>
              <span className="flex shrink-0 gap-0.5">
                <RowActionIcon
                  kind="edit"
                  label="수정"
                  onClick={() => setEditing(true)}
                />
                <RowActionIcon
                  kind="delete"
                  label="삭제"
                  onClick={() => void remove()}
                />
              </span>
            </div>
          ) : (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                if (text.trim()) save();
              }}
            >
              <label className="flex flex-col gap-2">
                <span className="flex items-center text-14 font-bold">
                  의견 남기기{" "}
                  <span className="ml-1 text-12 font-medium text-muted">
                    글마다 하나
                  </span>
                  <span className={counterClass}>
                    {text.length}/{OPINION_MAX}
                  </span>
                </span>
                <textarea
                  className={`${textareaClass} min-h-[84px]`}
                  value={text}
                  maxLength={OPINION_MAX}
                  onChange={(e) => setText(e.target.value)}
                  placeholder="짧게 의견을 남겨 주세요"
                />
              </label>
              <div className="mt-2">
                <OpinionServicePicker value={attached} onChange={setAttached} />
              </div>
              <div className="mt-2 flex gap-2">
                <Button type="submit" size="sm" disabled={busy || !text.trim()}>
                  {mine ? "의견 수정" : "의견 남기기"}
                </Button>
                {mine && (
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    onClick={() => {
                      setText(mine.content);
                      setAttached(mine.service ?? null);
                      setEditing(false);
                    }}
                  >
                    취소
                  </Button>
                )}
              </div>
            </form>
          )}
        </div>
      )}
      {!canWrite && mine && !moderated && (
        <div className="flex items-start justify-between gap-3 rounded-md border border-border bg-card p-3">
          <p className="m-0 text-14 break-words whitespace-pre-wrap">
            <b>내 의견</b> · {mine.content}
          </p>
          <RowActionIcon
            kind="delete"
            label="삭제"
            onClick={() => void remove()}
          />
        </div>
      )}
      {loading ? null : items.length === 0 ? (
        <p className="m-0 text-14 text-muted">아직 남긴 의견이 없어요.</p>
      ) : (
        <ul className="m-0 grid list-none grid-cols-2 gap-3 p-0 @max-[620px]/app:grid-cols-1">
          {items.map((o) => (
            <li
              key={o.id}
              className={cx(
                "flex flex-col gap-2 rounded-md border p-3.5",
                noteColor(o.id),
              )}
            >
              <p className="m-0 text-14 leading-[1.55] break-words whitespace-pre-wrap">
                {o.content}
              </p>
              {o.service && <OpinionServiceBlock s={o.service} />}
              <div className="mt-auto flex items-center gap-2 text-12 text-muted">
                <AuthorChip author={o.author} size={18} />
                {!o.mine && (
                  <ReportButton
                    className="ml-1"
                    target={{
                      targetType: "COMMUNITY_OPINION",
                      targetId: o.id,
                      label: "이 의견",
                    }}
                  />
                )}
                <time
                  dateTime={o.createdAt}
                  className="ml-auto self-end text-12 text-muted"
                >
                  {fmtRelative(o.createdAt)}
                </time>
              </div>
            </li>
          ))}
        </ul>
      )}
      {cursor && (
        <Button variant="ghost" size="sm" onClick={() => void load(cursor)}>
          의견 더 보기
        </Button>
      )}
    </section>
  );
}
