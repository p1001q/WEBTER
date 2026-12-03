"use client";

import { useId, useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { followApi, type FollowSummary } from "@/api/social";
import { Button } from "@/components/ui/Button";
import { useLoad } from "@/lib/useLoad";
import { fmtNum } from "@/domain/format";
import { useWt } from "@/providers/context";
import { FollowListModal } from "./FollowListModal";

/**
 * 제작자 프로필·팀 프로필의 팔로우 영역: 팔로워(·팔로잉) 인원, 목록 열기, 팔로우 버튼.
 * 본인과 소속 팀에는 버튼을 보이지 않는다(서버도 같은 규칙으로 거절한다). 팔로우는 승인 없이 바로 적용된다.
 */
export function FollowSection({
  kind,
  id,
}: {
  kind: "user" | "team";
  id: string;
}) {
  const wt = useWt();
  const state = useLoad(
    () => followApi.summary(kind, id),
    `${kind}|${id}|${wt.me?.id ?? ""}`,
  );
  const [override, setOverride] = useState<{
    key: string;
    value: FollowSummary;
  }>();
  const [busy, setBusy] = useState(false);
  const [list, setList] = useState<"followers" | "following" | null>(null);
  const hid = useId();
  const key = `${kind}|${id}|${wt.me?.id ?? ""}`;
  const summary =
    override?.key === key
      ? override.value
      : state.status === "ready"
        ? state.data
        : null;
  if (!summary) return null;
  const own = kind === "user" ? wt.me?.id === id : wt.myTeamIds.has(id);
  const toggle = () =>
    wt.requireLogin(() => {
      if (busy) return;
      setBusy(true);
      const run = summary.viewerFollowing
        ? followApi.unfollow(kind, id)
        : followApi.follow(kind, id);
      run
        .then(
          (next) => setOverride({ key, value: next }),
          (e) =>
            wt.toast(
              failureText(
                summary.viewerFollowing ? "팔로우를 해제하지" : "팔로우하지",
                toApiError(e),
              ),
            ),
        )
        .finally(() => setBusy(false));
    }, "팔로우하려면 로그인이 필요해요.");
  const count =
    "inline-flex items-baseline gap-1 text-14 text-muted hover:text-ink";
  return (
    <div
      className="flex flex-wrap items-center gap-x-5 gap-y-2"
      data-component="follow-section"
      aria-labelledby={hid}
    >
      <span id={hid} className="sr-only">
        팔로우
      </span>
      <button
        type="button"
        className={count}
        onClick={() => setList("followers")}
      >
        팔로워
        <b className="font-extrabold text-ink">
          {fmtNum(summary.followerCount)}
        </b>
      </button>
      {summary.followingCount !== null && (
        <button
          type="button"
          className={count}
          onClick={() => setList("following")}
        >
          팔로잉
          <b className="font-extrabold text-ink">
            {fmtNum(summary.followingCount)}
          </b>
        </button>
      )}
      {!own && (
        <Button
          size="sm"
          variant={summary.viewerFollowing ? "ghost" : "primary"}
          disabled={busy}
          aria-pressed={summary.viewerFollowing}
          onClick={toggle}
        >
          {summary.viewerFollowing ? "팔로잉" : "팔로우"}
        </Button>
      )}
      {list && (
        <FollowListModal
          kind={kind}
          id={id}
          mode={list}
          onClose={() => setList(null)}
        />
      )}
    </div>
  );
}
