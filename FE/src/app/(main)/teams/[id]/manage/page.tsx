import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../../_components/AuthGate";
import { TeamManageScreen } from "../../_components/TeamManageScreen";

export const metadata: Metadata = noindexMetadata("팀 관리");

export default async function TeamManagePage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return (
    <AuthGate fallback={null}>
      <TeamManageScreen key={id} id={id} />
    </AuthGate>
  );
}
