import type { Metadata } from "next";
import { CollectionsScreen } from "./_components/CollectionsScreen";

export const metadata: Metadata = { title: "컬렉션" };

export default function CollectionsPage() {
  return <CollectionsScreen />;
}
