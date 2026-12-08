import type { Review, Service } from "@/api/types";
import { isMaker } from "./maker";

/** 목업 리뷰 추천 저장소: 리뷰 id → (회원 id → 추천/비추천). 서버의 review_votes 와 같은 모양이다 */
export type MockVotes = Record<string, Record<string, "up" | "down">>;

/**
 * 목업 리뷰에 현재 조회자 기준의 권한·추천 상태를 붙인다. 서버(ReviewService)와 같은 규칙을 쓴다.
 * - 본인 리뷰는 수정·삭제, 제작자는 본인이 아닌 리뷰에 답변
 * - 추천은 로그인한 회원이 본문이 있는 회원 리뷰에 본인 것이 아닐 때만(제작자도 가능)
 */
export function decorateMockReviews(
  reviews: readonly Review[],
  services: readonly Service[],
  meId: string | null | undefined,
  teamIds: ReadonlySet<string>,
  votes: MockVotes,
): Review[] {
  const byId = new Map(services.map((s) => [s.id, s]));
  return reviews.map((r) => {
    const s = byId.get(r.sid);
    const maker = !!s && isMaker(s, meId, teamIds);
    const mine = !!meId && r.a.kind !== "guest" && r.a.uid === meId;
    const written = r.text.trim() !== "";
    const member =
      r.a.kind === "member" || r.a.kind === "anon" || r.a.kind === "maker";
    const cast = Object.entries(votes[r.id] ?? {});
    return {
      ...r,
      permissions: {
        mine,
        canEdit: !maker && mine,
        canDelete: mine,
        canReply: maker && !mine,
        canVote: !!meId && written && member && !mine,
      },
      votes: {
        up: cast.filter(([, v]) => v === "up").length,
        down: cast.filter(([, v]) => v === "down").length,
        mine: meId ? (votes[r.id]?.[meId] ?? null) : null,
      },
    };
  });
}

/** 같은 선택을 다시 누르면 취소, 다른 선택이면 바꾼다 */
export function toggleMockVote(
  votes: MockVotes,
  reviewId: string,
  meId: string,
  vote: "up" | "down",
): MockVotes {
  const current = { ...votes[reviewId] };
  if (current[meId] === vote) delete current[meId];
  else current[meId] = vote;
  return { ...votes, [reviewId]: current };
}

/** 추천순: 추천 수 내림차순, 같으면 작성 시각·id 내림차순(서버 RECOMMENDED 와 같다) */
export function byRecommendation(a: Review, b: Review): number {
  return (
    (b.votes?.up ?? 0) - (a.votes?.up ?? 0) ||
    b.date.localeCompare(a.date) ||
    b.id.localeCompare(a.id, undefined, { numeric: true })
  );
}
