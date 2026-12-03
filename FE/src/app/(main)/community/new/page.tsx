import type { Metadata } from "next";
import { isBoard } from "@/domain/community";
import { firstParam } from "@/lib/query";
import { AuthGate } from "../../_components/AuthGate";
import { PostFormScreen } from "../_components/PostFormScreen";

export const metadata: Metadata = { title: "소통터 글 올리기" };

export default async function CommunityNewPage({
  searchParams,
}: {
  searchParams: Promise<{ board?: string | string[] }>;
}) {
  const raw = firstParam((await searchParams).board);
  return (
    <AuthGate fallback={null}>
      <PostFormScreen initialBoard={isBoard(raw) ? raw : "USER"} />
    </AuthGate>
  );
}
