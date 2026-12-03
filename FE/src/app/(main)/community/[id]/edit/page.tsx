import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../../_components/AuthGate";
import { PostFormScreen } from "../../_components/PostFormScreen";

export const metadata: Metadata = noindexMetadata("소통터 글 수정");

export default async function CommunityEditPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return (
    <AuthGate fallback={null}>
      <PostFormScreen key={id} editId={id} initialBoard="USER" />
    </AuthGate>
  );
}
