import type { Metadata } from "next";
import { AuthGate } from "../_components/AuthGate";
import { SanctionScreen } from "./_components/SanctionScreen";

export const metadata: Metadata = { title: "제재·이의 제기" };

export default function SanctionPage() {
  return (
    <AuthGate fallback={null}>
      <SanctionScreen />
    </AuthGate>
  );
}
