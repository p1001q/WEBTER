import { postJson } from "../auth/http";

/**
 * 컬렉션에서 포함 서비스 상세로 이동한 것을 기록한다(컬렉션 인기 점수의 이동 항목).
 * 화면 이동을 방해하지 않도록 결과를 기다리지 않고 실패도 무시한다.
 */
export function recordCollectionServiceClick(
  collectionId: string,
  serviceId: string,
) {
  postJson(
    `/api/collections/${encodeURIComponent(collectionId)}/service-clicks`,
    {
      serviceId: Number(serviceId),
    },
  ).catch(() => {});
}
