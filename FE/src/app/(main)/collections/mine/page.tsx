import type { Metadata } from "next";
import { AuthGate } from "../../_components/AuthGate";
import { MyCollectionsScreen } from "../_components/MyCollectionsScreen";

export const metadata: Metadata = { title: "내 모음터" };

export default function MyCollectionsPage() {
  return (
    <AuthGate fallback={null}>
      <MyCollectionsScreen />
    </AuthGate>
  );
}
