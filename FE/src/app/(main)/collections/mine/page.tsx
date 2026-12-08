import { noindexMetadata } from "@/lib/seo";
export const metadata = noindexMetadata("내 컬렉션");
import { redirect } from "next/navigation";

/** 컬렉션 관리는 마이페이지 저장한 컬렉션의 "내 컬렉션" 탭으로 옮겼다. 옛 주소는 새 위치로 보낸다. */
export default function MyCollectionsPage() {
  redirect("/mypage?tab=collections&sub=mine");
}
