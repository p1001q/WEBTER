import type { Comment } from "@/api/types";

/** 목업 댓글 추천 저장소: 댓글 id → 추천한 회원 id 목록 */
export type MockCommentReactions = Record<string, string[]>;

/** 목업 댓글에 조회자 기준의 추천 상태를 붙인다. 답글·본인 댓글·삭제된 댓글·비회원은 누를 수 없다(서버와 같은 규칙) */
export function decorateMockComments(
  comments: readonly Comment[],
  meId: string | null | undefined,
  reactions: MockCommentReactions,
): Comment[] {
  return comments.map((c) => {
    const who = reactions[c.id] ?? [];
    const mine = !!meId && !c.deleted && c.a.uid === meId;
    return {
      ...c,
      reaction: {
        count: c.deleted ? 0 : who.length,
        mine: !!meId && !c.deleted && who.includes(meId),
        canReact: !!meId && !c.deleted && !mine && !c.parent,
      },
    };
  });
}

/** 같은 회원이 다시 누르면 취소한다. 회원당 한 번만 센다 */
export function toggleMockReaction(
  reactions: MockCommentReactions,
  commentId: string,
  meId: string,
): MockCommentReactions {
  const who = reactions[commentId] ?? [];
  return {
    ...reactions,
    [commentId]: who.includes(meId)
      ? who.filter((id) => id !== meId)
      : [...who, meId],
  };
}

/** 추천순: 추천 수 내림차순, 같으면 최신 작성순(서버와 같다) */
export function byReaction(a: Comment, b: Comment): number {
  return (
    (b.reaction?.count ?? 0) - (a.reaction?.count ?? 0) ||
    b.date.localeCompare(a.date) ||
    b.id.localeCompare(a.id, undefined, { numeric: true })
  );
}
