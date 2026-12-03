import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../_components/AuthGate";
import { TeamsScreen } from "./_components/TeamsScreen";

export const metadata: Metadata = noindexMetadata("팀페이지");

export default function TeamsPage() {
  return (
    <AuthGate fallback={null}>
      <TeamsScreen />
    </AuthGate>
  );
}
