import type { ReactNode } from "react";
import { notFound } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { fetchPublicProfile } from "@/api/real/profileMeta";

/**
 * 응답 상태를 정하는 자리. loading.tsx 때문에 페이지가 스트리밍으로 나가므로, 페이지 안의 notFound() 는
 * 이미 200 이 전송된 뒤라 soft 404 가 된다. 스트리밍이 시작되기 전인 레이아웃에서 판단한다.
 * 없는 사용자는 404, 일시 장애는 오류(5xx)다. 제재된 프로필은 기존처럼 가려진 화면(noindex)으로 응답한다.
 */
export default async function ProfileLayout({
  children,
  params,
}: {
  children: ReactNode;
  params: Promise<{ id: string }>;
}) {
  if (realAuth) {
    const found = await fetchPublicProfile((await params).id);
    if (found.state === "missing") notFound();
    if (found.state === "error")
      throw new Error("프로필을 일시적으로 불러오지 못했어요.");
  }
  return children;
}
