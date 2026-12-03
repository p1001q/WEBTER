"use client";

import { useCallback, useEffect, useState } from "react";
import {
  reflectionApi,
  serviceReflectionApi,
  type PublicReflectionEntry,
  type PublicReflectionPage,
  type PublicReflectionSummary,
  type ReflectionEntry,
} from "@/api/real/reflectionApi";
import { toApiError } from "@/api/errors";
import type { Service } from "@/api/types";
import { Avatar } from "@/components/ui/Avatar";
import { Button, buttonClass } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { MarkdownViewer } from "@/components/ui/MarkdownViewer";
import { RouteLink } from "@/components/ui/RouteLink";
import { markdownPlainText } from "@/domain/markdownText";
import { reflectionServices } from "@/domain/maker";
import { useWt } from "@/providers/context";
import { ReflectionModal } from "../../../mypage/_components/ReflectionsPanel";

const dateText = (iso: string) =>
  new Date(iso).toLocaleDateString("ko-KR", {
    year: "numeric",
    month: "long",
    day: "numeric",
  });

const authorUser = (a: PublicReflectionSummary["author"]) => ({
  id: a.id,
  nick: a.nickname,
  handle: a.username,
  color: "#E3E8F0",
  bio: "",
  links: [],
  avatarImg: a.avatarUrl,
});

type State =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; data: PublicReflectionPage };

/**
 * 서비스 상세의 제작 회고 탭. 공개로 쓴 회고의 목록 → 본문 순서로 읽는다.
 * 조회 수·좋아요·댓글 같은 반응은 두지 않는다. 회고를 쓸 수 있는 제작자에게만 작성 버튼·안내를 보인다.
 */
export function ServiceReflections({ s }: { s: Service }) {
  const wt = useWt();
  const me = wt.me;
  const canWriteHere =
    !!me && reflectionServices([s], me.id, wt.myTeams).length > 0;
  const [page, setPage] = useState(0);
  const [state, setState] = useState<State>({ status: "loading" });
  const [reload, setReload] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);
  useEffect(() => {
    let alive = true;
    serviceReflectionApi
      .list(s.id, page, me ? { id: me.id, canWrite: canWriteHere } : undefined)
      .then(
        (data) => {
          if (alive) setState({ status: "ready", data });
        },
        (error: unknown) => {
          if (alive)
            setState({ status: "error", message: toApiError(error).message });
        },
      );
    return () => {
      alive = false;
    };
  }, [s.id, page, reload, me, canWriteHere]);
  const refresh = useCallback(() => {
    setState({ status: "loading" });
    setReload((n) => n + 1);
  }, []);
  const write = (
    <RouteLink
      to="mypage"
      params={{ tab: "reflections", service: s.id }}
      className={buttonClass({ size: "sm" })}
    >
      회고 작성
    </RouteLink>
  );

  if (openId)
    return (
      <ReflectionDetail
        s={s}
        id={openId}
        onBack={() => setOpenId(null)}
        onChanged={() => {
          setOpenId(null);
          refresh();
        }}
      />
    );
  return (
    <section aria-label="제작 회고" className="pt-6">
      <div className="mb-4 flex items-center justify-between gap-3">
        <p className="m-0 text-13 text-muted">
          제작자가 이 서비스를 만들며 남긴 공개 회고예요.
        </p>
        {state.status === "ready" && state.data.canWrite && state.data.total > 0
          ? write
          : null}
      </div>
      {state.status === "loading" ? (
        <p role="status" className="py-10 text-muted">
          제작 회고를 불러오고 있어요…
        </p>
      ) : state.status === "error" ? (
        <div role="alert">
          <p className="mb-3 text-wine">
            제작 회고를 불러오지 못했어요. {state.message}
          </p>
          <Button variant="ghost" onClick={refresh}>
            다시 시도
          </Button>
        </div>
      ) : state.data.total === 0 ? (
        state.data.canWrite ? (
          <div className="flex flex-col items-center gap-1.5 px-5 py-14 text-center text-muted">
            <b className="text-[17px] text-ink">아직 남긴 회고가 없어요</b>
            <span>
              이 서비스를 만들며 배운 점과 다음 계획을 회고로 남겨 보세요.
            </span>
            <span className="mt-3">{write}</span>
          </div>
        ) : (
          <EmptyState
            icon="edit"
            title="공개된 제작 회고가 아직 없어요"
            desc="제작자가 회고를 공개하면 이곳에 보여요."
          />
        )
      ) : (
        <>
          <ul className="m-0 list-none divide-y divide-border p-0">
            {state.data.items.map((r) => (
              <li key={r.id}>
                <button
                  type="button"
                  className="w-full rounded-md px-3 py-5 text-left hover:bg-light"
                  onClick={() => setOpenId(r.id)}
                >
                  <h3 className="m-0 text-17 font-bold">{r.title}</h3>
                  <p className="mt-2 mb-0 line-clamp-2 text-14 whitespace-pre-line text-text-2">
                    {markdownPlainText(r.excerpt)}
                  </p>
                  <span className="mt-3 flex items-center gap-2 text-12 text-muted">
                    <Avatar user={authorUser(r.author)} size={20} />
                    {r.author.nickname} · {dateText(r.updatedAt)}
                  </span>
                </button>
              </li>
            ))}
          </ul>
          {state.data.total > state.data.size && (
            <nav
              className="mt-6 flex justify-center gap-4"
              aria-label="제작 회고 페이지"
            >
              <Button
                variant="ghost"
                size="sm"
                disabled={page === 0}
                onClick={() => setPage(page - 1)}
              >
                이전
              </Button>
              <span className="self-center text-13 text-muted">
                {page + 1} / {Math.ceil(state.data.total / state.data.size)}
              </span>
              <Button
                variant="ghost"
                size="sm"
                disabled={(page + 1) * state.data.size >= state.data.total}
                onClick={() => setPage(page + 1)}
              >
                다음
              </Button>
            </nav>
          )}
        </>
      )}
    </section>
  );
}

/** 회고 본문. 작성자와 팀 서비스의 소유자·관리자는 여기서 수정·삭제·공개 전환을 열 수 있다 */
function ReflectionDetail({
  s,
  id,
  onBack,
  onChanged,
}: {
  s: Service;
  id: string;
  onBack: () => void;
  onChanged: () => void;
}) {
  const wt = useWt();
  const me = wt.me;
  const [entry, setEntry] = useState<PublicReflectionEntry | null>(null);
  const [error, setError] = useState("");
  const [editing, setEditing] = useState<ReflectionEntry | null>(null);
  const [opening, setOpening] = useState(false);
  useEffect(() => {
    let alive = true;
    serviceReflectionApi.get(s.id, id, me ? { id: me.id } : undefined).then(
      (data) => {
        if (alive) setEntry(data);
      },
      (e: unknown) => {
        if (alive) setError(toApiError(e).message);
      },
    );
    return () => {
      alive = false;
    };
  }, [s.id, id, me]);
  const edit = async () => {
    if (!me || opening) return;
    setOpening(true);
    try {
      setEditing(await reflectionApi(me.id).get(id));
    } catch (e) {
      setError(toApiError(e).message);
    } finally {
      setOpening(false);
    }
  };
  const writable = me ? reflectionServices(wt.services, me.id, wt.myTeams) : [];
  return (
    <section aria-label="제작 회고 본문" className="pt-6">
      <Button variant="text" size="sm" onClick={onBack}>
        ← 목록으로
      </Button>
      {error ? (
        <p role="alert" className="mt-4 text-wine">
          {error}
        </p>
      ) : !entry ? (
        <p role="status" className="py-10 text-muted">
          제작 회고를 불러오고 있어요…
        </p>
      ) : (
        <article className="mt-3">
          <h3 className="m-0 text-22 font-bold">{entry.title}</h3>
          <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 text-13 text-muted">
            <span className="flex items-center gap-2">
              <Avatar user={authorUser(entry.author)} size={22} />
              <b className="text-ink">{entry.author.nickname}</b>
            </span>
            <span>
              <b className="text-ink">{entry.serviceName}</b> 회고
            </span>
            <time dateTime={entry.createdAt}>
              작성 {dateText(entry.createdAt)}
            </time>
            {entry.updatedAt !== entry.createdAt && (
              <time dateTime={entry.updatedAt}>
                수정 {dateText(entry.updatedAt)}
              </time>
            )}
          </div>
          <div className="mt-6">
            <MarkdownViewer>{entry.body}</MarkdownViewer>
          </div>
          {entry.canManage && (
            <div className="mt-8 flex justify-end">
              <Button variant="ghost" disabled={opening} onClick={edit}>
                {opening ? "불러오는 중…" : "수정·삭제·공개 설정"}
              </Button>
            </div>
          )}
        </article>
      )}
      {editing && me && (
        <ReflectionModal
          key={editing.id}
          api={reflectionApi(me.id)}
          note={editing}
          services={writable.map(({ id, name, team }) => ({
            id,
            name,
            team: !!team,
          }))}
          onClose={() => setEditing(null)}
          onDone={() => {
            setEditing(null);
            onChanged();
          }}
        />
      )}
    </section>
  );
}
