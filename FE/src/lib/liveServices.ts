import type { Service } from "@/api/types";

/**
 * 서버에서 받아 둔 목록(순위·검색·하입·유사 서비스)의 서비스를 전역 서비스 상태의 최신 값으로 바꿔 끼운다.
 * 목록은 받은 시점의 복사본이라, 좋아요·저장을 눌러 전역 상태가 바뀌어도 그대로면 숫자가 새로고침 전까지 안 바뀐다.
 * svc 는 서비스가 바뀔 때만 새로 만들어지는 조회 함수(`wt.svc`)여야 하며, 전역에 없으면 받은 값을 그대로 쓴다.
 */
export function liveServices(
  items: readonly Service[],
  svc: (id: string) => Service | undefined,
): Service[] {
  return items.map((item) => svc(item.id) ?? item);
}
