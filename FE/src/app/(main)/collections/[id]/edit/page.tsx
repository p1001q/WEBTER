import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../../_components/AuthGate";
import { CollectionFormScreen } from "../../_components/CollectionFormScreen";

export const metadata: Metadata = noindexMetadata("모음터 수정");

export default async function CollectionEditPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return (
    <AuthGate fallback={null}>
      <CollectionFormScreen key={id} id={id} />
    </AuthGate>
  );
}
