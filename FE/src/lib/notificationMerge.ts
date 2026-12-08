import type { Notification } from "@/api/types";

/** 최신순(작성 시각, 같으면 id 큰 순). 시각이 없는 항목은 앞쪽 순서를 그대로 둔다 */
function newer(a: Notification, b: Notification): number {
  const x = a.createdAt ?? "";
  const y = b.createdAt ?? "";
  if (x !== y) return x < y ? 1 : -1;
  return a.id === b.id ? 0 : a.id < b.id ? 1 : -1;
}

/** 같은 알림은 한 건만 두고(뒤에 온 값이 우선), 최신순으로 정렬한다 */
export function unionNotifications(
  prev: Notification[],
  incoming: Notification[],
): Notification[] {
  const byId = new Map<string, Notification>();
  for (const n of prev) byId.set(n.id, n);
  for (const n of incoming) byId.set(n.id, n);
  return [...byId.values()].sort(newer);
}

/**
 * 주기 새로고침으로 받은 최신 페이지(head)를 반영한다. 이미 받아 둔 더 오래된 알림(추가로 불러온 쪽)은 지우지 않는다.
 * 최신 페이지가 끝이 아니면 마지막 항목보다 오래된 이전 항목을 그대로 이어 붙인다.
 */
export function mergeLatestPage(
  prev: Notification[],
  head: Notification[],
  headHasMore: boolean,
): Notification[] {
  if (!headHasMore || head.length === 0) return head;
  const boundary = head[head.length - 1];
  const ids = new Set(head.map((n) => n.id));
  const tail = prev.filter((n) => !ids.has(n.id) && newer(boundary, n) <= 0);
  return [...head, ...tail];
}
