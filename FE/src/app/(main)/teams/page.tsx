import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../_components/AuthGate";
import { TeamsScreen } from "./_components/TeamsScreen";

export const metadata: Metadata = noindexMetadata("내 팀");

export default function TeamsPage() {
  return (
    <AuthGate fallback={null}>
      <TeamsScreen />
    </AuthGate>
  );
}
