import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../_components/AuthGate";
import { MyCollectionsScreen } from "../_components/MyCollectionsScreen";

export const metadata: Metadata = noindexMetadata("내 컬렉션");

export default function MyCollectionsPage() {
  return (
    <AuthGate fallback={null}>
      <MyCollectionsScreen />
    </AuthGate>
  );
}
