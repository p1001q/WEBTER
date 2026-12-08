import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { oneOf } from "@/lib/query";
import { GenericPageSkeleton } from "@/components/service/PageSkeletons";
import { AuthGate } from "../_components/AuthGate";
import { MyPageScreen } from "./_components/MyPageScreen";
import { COLLECTIONS_SUBS } from "./collectionsSub";
import { MYPAGE_TABS } from "./tabs";

export const metadata: Metadata = noindexMetadata("마이페이지");

export default async function MyPage({
  searchParams,
}: {
  searchParams: Promise<{
    tab?: string | string[];
    service?: string | string[];
    sub?: string | string[];
  }>;
}) {
  const params = await searchParams;
  const tab = oneOf(params.tab, MYPAGE_TABS) ?? "services";
  const service =
    typeof params.service === "string" ? params.service : undefined;
  const sub = oneOf(params.sub, COLLECTIONS_SUBS) ?? "mine";
  return (
    <AuthGate fallback={<GenericPageSkeleton />}>
      <MyPageScreen
        tab={tab}
        reflectionService={service}
        collectionsSub={sub}
      />
    </AuthGate>
  );
}
