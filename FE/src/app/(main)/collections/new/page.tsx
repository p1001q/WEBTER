import type { Metadata } from "next";
import { AuthGate } from "../../_components/AuthGate";
import { CollectionFormScreen } from "../_components/CollectionFormScreen";

export const metadata: Metadata = { title: "모음터 만들기" };

export default function CollectionNewPage() {
  return (
    <AuthGate fallback={null}>
      <CollectionFormScreen />
    </AuthGate>
  );
}
