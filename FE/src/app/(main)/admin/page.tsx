import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { AdminScreen } from "./_components/AdminScreen";

export const metadata: Metadata = noindexMetadata("운영진 페이지");

export default function AdminPage() {
  return <AdminScreen />;
}
