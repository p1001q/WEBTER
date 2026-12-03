import type { Metadata } from "next";
import { RandomScreen } from "./_components/RandomScreen";

export const metadata: Metadata = { title: "랜덤 발견" };

export default function RandomPage() {
  return <RandomScreen />;
}
