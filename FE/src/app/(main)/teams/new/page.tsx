import type { Metadata } from "next";
import { AuthGate } from "../../_components/AuthGate";
import { TeamNewScreen } from "../_components/TeamNewScreen";

export const metadata: Metadata = { title: "팀 만들기" };

export default function TeamNewPage() {
  return (
    <AuthGate fallback={null}>
      <TeamNewScreen />
    </AuthGate>
  );
}
