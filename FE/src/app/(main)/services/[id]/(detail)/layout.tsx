import type { ReactNode } from "react";
import { notFound } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { fetchPublicService } from "@/api/real/serviceMeta";

/**
 * 응답 상태를 정하는 자리. 이 경로는 loading.tsx 때문에 페이지가 스트리밍으로 나가서, 페이지 안에서 notFound() 를 부르면
 * 이미 200 이 전송된 뒤라 soft 404 가 된다. 스트리밍이 시작되기 전인 레이아웃에서 판단한다.
 * 없음·비공개·제재·삭제는 404, 일시 장애는 오류(5xx)다. 같은 요청 안의 조회는 페이지·메타데이터와 공유한다.
 */
export default async function ServiceLayout({
  children,
  params,
}: {
  children: ReactNode;
  params: Promise<{ id: string }>;
}) {
  if (realAuth) {
    const found = await fetchPublicService((await params).id);
    if (found.state === "missing") notFound();
    if (found.state === "error")
      throw new Error("서비스 정보를 일시적으로 불러오지 못했어요.");
  }
  return children;
}
