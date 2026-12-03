import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { RandomScreen } from "./_components/RandomScreen";

export const metadata: Metadata = noindexMetadata("랜덤 발견");

export default function RandomPage() {
  return <RandomScreen />;
}
