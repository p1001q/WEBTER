import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { oneOf } from "@/lib/query";
import { GenericPageSkeleton } from "@/components/service/PageSkeletons";
import { AuthGate } from "../_components/AuthGate";
import { MyPageScreen } from "./_components/MyPageScreen";
import { MYPAGE_TABS } from "./tabs";

export const metadata: Metadata = noindexMetadata("마이페이지");

export default async function MyPage({
  searchParams,
}: {
  searchParams: Promise<{ tab?: string | string[] }>;
}) {
  const tab = oneOf((await searchParams).tab, MYPAGE_TABS) ?? "services";
  return (
    <AuthGate fallback={<GenericPageSkeleton />}>
      <MyPageScreen tab={tab} />
    </AuthGate>
  );
}
