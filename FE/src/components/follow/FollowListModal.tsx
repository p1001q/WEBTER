"use client";

import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { failureText, toApiError } from "@/api/errors";
import { followApi, type FollowPage, type FollowProfile } from "@/api/social";
import { Button } from "@/components/ui/Button";
import { Modal } from "@/components/ui/Modal";
import { RouteLink } from "@/components/ui/RouteLink";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { SafeImg } from "@/components/ui/SafeImg";
import { useWt } from "@/providers/context";
import { mockFollowContext } from "./mockFollowContext";

type State =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; items: FollowProfile[]; next: string | null };

/** 팔로워·팔로잉 공개 목록. 20명씩 불러오고 더 보기로 이어서 받는다 */
export function FollowListModal({
  kind,
  id,
  mode,
  onClose,
}: {
  kind: "user" | "team";
  id: string;
  mode: "followers" | "following";
  onClose: () => void;
}) {
  const wt = useWt();
  const hid = useId();
  const [state, setState] = useState<State>({ status: "loading" });
  const [more, setMore] = useState(false);
  const request = useRef(0);
  const load = (cursor?: string) => {
    const mine = ++request.current;
    const call: Promise<FollowPage> =
      mode === "followers"
        ? followApi.followers(kind, id, cursor, mockFollowContext(wt))
        : followApi.following(id, cursor, mockFollowContext(wt));
    return call.then(
      (page) => {
        if (mine !== request.current) return;
        setState((old) => ({
          status: "ready",
          items: [
            ...(cursor && old.status === "ready" ? old.items : []),
            ...page.items,
          ],
          next: page.nextCursor,
        }));
      },
      (e) => {
        if (mine !== request.current) return;
        setState({
          status: "error",
          message: failureText("목록을 불러오지", toApiError(e)),
        });
      },
    );
  };
  useEffect(() => {
    void load();
    // 열릴 때 한 번만 첫 페이지를 받는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  // 프로필 머리말은 컨테이너 쿼리 안에 있어 fixed 가 그 영역 기준이 되므로 body 에 직접 그린다
  return createPortal(
    <Modal onClose={onClose} labelledBy={hid} width={460}>
      <h3 id={hid}>{mode === "followers" ? "팔로워" : "팔로잉"}</h3>
      {state.status === "loading" ? (
        <p aria-busy="true">불러오는 중…</p>
      ) : state.status === "error" ? (
        <div role="alert">
          <p>{state.message}</p>
          <Button
            size="sm"
            variant="ghost"
            onClick={() => {
              setState({ status: "loading" });
              void load();
            }}
          >
            다시 시도
          </Button>
        </div>
      ) : state.items.length === 0 ? (
        <p>
          {mode === "followers"
            ? "아직 팔로워가 없어요."
            : "팔로우한 제작자나 팀이 없어요."}
        </p>
      ) : (
        <>
          <ul className="m-0 flex max-h-[60vh] list-none flex-col gap-1 overflow-y-auto p-0">
            {state.items.map((p) => (
              <li key={`${p.kind}:${p.id}`}>
                <Row p={p} onNavigate={onClose} />
              </li>
            ))}
          </ul>
          {state.next && (
            <div className="mt-3 text-center">
              <Button
                size="sm"
                variant="ghost"
                disabled={more}
                onClick={() => {
                  setMore(true);
                  void load(state.next ?? undefined).finally(() =>
                    setMore(false),
                  );
                }}
              >
                {more ? "불러오는 중…" : "더 보기"}
              </Button>
            </div>
          )}
        </>
      )}
    </Modal>,
    document.body,
  );
}

function Row({ p, onNavigate }: { p: FollowProfile; onNavigate: () => void }) {
  const avatar =
    p.kind === "TEAM" ? (
      <TeamAvatar team={{ name: p.name, avatarUrl: p.avatarUrl }} size={36} />
    ) : (
      <span className="inline-grid size-9 shrink-0 place-items-center overflow-hidden rounded-full bg-navy-50 text-14 font-bold text-navy">
        {p.avatarUrl ? (
          <SafeImg
            src={p.avatarUrl}
            className="size-full object-cover"
            fallback={<span>{p.name.trim()[0] ?? "?"}</span>}
          />
        ) : (
          <span>{p.name.trim()[0] ?? "?"}</span>
        )}
      </span>
    );
  const body = (
    <>
      {avatar}
      <span className="min-w-0 flex-1">
        <span className="block truncate text-14 font-semibold text-ink">
          {p.name}
          {p.kind === "TEAM" && (
            <span className="ml-1.5 text-12 font-medium text-muted">팀</span>
          )}
        </span>
        {p.handle && (
          <span className="block truncate text-12 text-muted">@{p.handle}</span>
        )}
      </span>
    </>
  );
  const cls = "flex items-center gap-3 rounded-md px-2 py-2 hover:bg-light";
  // 비공개된 프로필은 이동하지 않는다
  if (p.moderated) return <div className={cls}>{body}</div>;
  return (
    <RouteLink
      to={p.kind === "TEAM" ? "team" : "profile"}
      params={{ id: p.id }}
      className={cls}
      onClick={onNavigate}
    >
      {body}
    </RouteLink>
  );
}
