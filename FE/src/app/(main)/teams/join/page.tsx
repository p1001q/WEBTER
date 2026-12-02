import type { Metadata } from "next";
import { AuthGate } from "../../_components/AuthGate";
import { TeamJoinScreen } from "../_components/TeamJoinScreen";

export const metadata: Metadata = { title: "가입 코드로 팀 가입" };

export default function TeamJoinPage() {
  return (
    <AuthGate fallback={null}>
      <TeamJoinScreen />
    </AuthGate>
  );
}
