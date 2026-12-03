import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../_components/AuthGate";
import { ManageScreen } from "./_components/ManageScreen";

export const metadata: Metadata = noindexMetadata("내 서비스 관리");

export default function ManagePage() {
  return (
    <AuthGate fallback={<ManageScreen />}>
      <ManageScreen />
    </AuthGate>
  );
}
