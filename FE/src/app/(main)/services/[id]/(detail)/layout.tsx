import type { ReactNode } from "react";
import { realAuth } from "@/api/auth/config";
import { fetchPublicService } from "@/api/real/serviceMeta";

/**
 * 일시 장애(5xx)를 스트리밍 시작 전에 오류로 응답하는 자리. loading.tsx 때문에 페이지 안에서 던지면 이미 200 이 전송된다.
 * 서버는 비로그인으로만 조회하므로 "공개로 안 보임"(missing)을 없음으로 단정하지 않는다. 제작자·팀원·운영진은
 * 비공개·숨김 상세를 볼 수 있으므로 404 를 만들지 않고 그대로 렌더링해 브라우저가 세션으로 조회·표시한다.
 * 이때 페이지는 noindex 이고 제목·OG·JSON-LD 에 비공개 정보를 싣지 않는다(generateMetadata 가 기본값을 낸다).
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
    if (found.state === "error")
      throw new Error("서비스 정보를 일시적으로 불러오지 못했어요.");
  }
  return children;
}
