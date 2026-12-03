import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../_components/AuthGate";
import { TeamNewScreen } from "../_components/TeamNewScreen";

export const metadata: Metadata = noindexMetadata("팀 만들기");

export default function TeamNewPage() {
  return (
    <AuthGate fallback={null}>
      <TeamNewScreen />
    </AuthGate>
  );
}
