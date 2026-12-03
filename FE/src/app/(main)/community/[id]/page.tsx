import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { PostDetailScreen } from "../_components/PostDetailScreen";

export const metadata: Metadata = noindexMetadata("소통터");

export default async function CommunityPostPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <PostDetailScreen key={id} id={id} />;
}
