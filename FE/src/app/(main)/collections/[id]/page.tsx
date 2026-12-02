import type { Metadata } from "next";
import { CollectionDetailScreen } from "../_components/CollectionDetailScreen";

export const metadata: Metadata = { title: "모음터" };

export default async function CollectionPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <CollectionDetailScreen key={id} id={id} />;
}
