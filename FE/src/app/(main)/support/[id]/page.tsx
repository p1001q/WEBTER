import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AuthGate } from "../../_components/AuthGate";
import { InquiryDetailScreen } from "../_components/InquiryDetailScreen";

export const metadata: Metadata = noindexMetadata("문의 내역");

export default async function SupportDetailPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return (
    <AuthGate fallback={null}>
      <InquiryDetailScreen key={id} id={id} />
    </AuthGate>
  );
}
