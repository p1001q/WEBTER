import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { firstParam } from "@/lib/query";
import { isBoard } from "@/domain/community";
import { CommunityListScreen } from "./_components/CommunityListScreen";

export const metadata: Metadata = noindexMetadata("소통터");

export default async function CommunityPage({
  searchParams,
}: {
  searchParams: Promise<{ board?: string | string[] }>;
}) {
  const raw = firstParam((await searchParams).board);
  const board = isBoard(raw) ? raw : "USER";
  return <CommunityListScreen key={board} board={board} />;
}
