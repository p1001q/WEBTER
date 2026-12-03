import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../_components/AuthGate";
import { CollectionFormScreen } from "../_components/CollectionFormScreen";

export const metadata: Metadata = noindexMetadata("컬렉션 만들기");

export default function CollectionNewPage() {
  return (
    <AuthGate fallback={null}>
      <CollectionFormScreen />
    </AuthGate>
  );
}
