import type { Metadata } from "next";
import { realAuth } from "@/api/auth/config";
import { collectionMetadata } from "@/api/real/entityMeta";
import { CollectionDetailScreen } from "../_components/CollectionDetailScreen";

export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return { title: "모음터" };
  const { id } = await params;
  return (await collectionMetadata(id)) ?? { title: "모음터" };
}

export default async function CollectionPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <CollectionDetailScreen key={id} id={id} />;
}
