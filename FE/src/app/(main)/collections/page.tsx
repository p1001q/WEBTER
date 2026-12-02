import type { Metadata } from "next";
import { CollectionsScreen } from "./_components/CollectionsScreen";

export const metadata: Metadata = { title: "모음터" };

export default function CollectionsPage() {
  return <CollectionsScreen />;
}
