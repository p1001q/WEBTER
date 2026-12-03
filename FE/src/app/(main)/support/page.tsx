import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../_components/AuthGate";
import { SupportScreen } from "./_components/SupportScreen";

export const metadata: Metadata = noindexMetadata("1:1 문의");

export default function SupportPage() {
  return (
    <AuthGate fallback={null}>
      <SupportScreen />
    </AuthGate>
  );
}
